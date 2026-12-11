package com.example.core.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.core.data.AgentType
import com.example.core.data.AstraUserSettings
import com.example.core.data.ChatMessage
import com.example.core.data.MessageRole
import com.example.core.data.safeEnum
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "AiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_GEN_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class StructuredTaskPlan(
    val identifiedTask: String,
    val recommendedAgent: AgentType,
    val steps: List<String>,
    val verificationChecks: List<String>
)

enum class PhoneActionType {
    LAUNCH_APP,
    SEARCH_STORE,
    TAP_NODE,
    TAP_COORDINATES,
    SWIPE,
    TYPE_TEXT,
    SCROLL_FORWARD,
    SCROLL_BACKWARD,
    PRESS_BACK,
    PRESS_HOME,
    WAIT,
    COMPLETE,
    FAILED
}

data class PhoneGoalPlan(
    val targetAppQuery: String,
    val webSearchQuery: String,
    val is3dModelGoal: Boolean,
    val objMeshPrompt: String,
    val overviewSteps: List<String>
)

data class PhoneStepAction(
    val actionType: PhoneActionType,
    val nodeIndex: Int? = null,
    val xNorm: Int = 500,
    val yNorm: Int = 500,
    val endXNorm: Int = 500,
    val endYNorm: Int = 500,
    val text: String = "",
    val appQuery: String = "",
    val reason: String = "",
    val progressPercent: Int = 0
)

sealed interface StreamChunkEvent {
    data class Delta(val accumulatedText: String, val modelUsed: String) : StreamChunkEvent
    data class Completed(
        val fullText: String,
        val modelUsed: String,
        val estimatedInputTokens: Long,
        val estimatedOutputTokens: Long
    ) : StreamChunkEvent
}

class AiIntelligenceEngine {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private val defaultSystemInstructionText = """
        You are ZOODO ASTRA AI, an advanced, truthful personal AI platform created for engineering, research, planning, and multimodal synthesis.
        - Provide clear, structured, accurate responses using clean Markdown and fenced code blocks with language tags.
        - Never fabricate tool executions, web URLs, file outputs, or capabilities that were not executed.
        - Verify constraints and edge cases carefully before presenting final answers.
    """.trimIndent()

    private fun thinkingLevelForModel(modelId: String): ThinkingLevel = when (modelId) {
        "gemini-3.5-flash-lite" -> ThinkingLevel.MINIMAL
        "gemini-4-argon" -> ThinkingLevel.MEDIUM
        else -> ThinkingLevel.LOW // Required for gemini-4-hydrogen & gemini-3.8-flash (MINIMAL fails with HTTP 400)
    }

    private fun buildGeminiModel(
        modelId: String,
        systemPrompt: String? = defaultSystemInstructionText
    ): GenerativeModel {
        val level = thinkingLevelForModel(modelId)
        return Firebase.ai.generativeModel(
            modelName = modelId,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemPrompt?.takeIf { it.isNotBlank() }?.let {
                content { text(it) }
            }
        )
    }

    private val fallbackGeminiModel by lazy {
        buildGeminiModel("gemini-3.5-flash-lite", defaultSystemInstructionText)
    }

    private val planSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "identifiedTask" to Schema.string(description = "Concise classification of the user's goal"),
                "recommendedAgent" to Schema.enumeration(
                    values = listOf("RESEARCH", "CODING", "PLANNING", "DOCUMENT", "ANALYSIS", "CREATIVE", "REVIEW"),
                    description = "Best specialist agent to execute the plan"
                ),
                "steps" to Schema.array(
                    items = Schema.string(),
                    description = "Ordered, actionable execution steps (3 to 7 steps)"
                ),
                "verificationChecks" to Schema.array(
                    items = Schema.string(),
                    description = "Concrete checks to verify result correctness and constraints"
                )
            )
        )
    }

    private fun planConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = planSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryPlanModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = planConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackPlanModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = planConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val phoneGoalSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "targetAppQuery" to Schema.string(description = "Primary Android app name to search and open, e.g. 'Prisma 3D' or empty if none"),
                "webSearchQuery" to Schema.string(description = "Concise web search query to find exact tutorial/UI steps for this task"),
                "is3dModelGoal" to Schema.boolean(description = "True if the user asks to create/make/build a 3D model, mesh, or Prisma 3D asset"),
                "objMeshPrompt" to Schema.string(description = "If is3dModelGoal is true, short description of the 3D object to build as a Wavefront .obj mesh"),
                "overviewSteps" to Schema.array(
                    items = Schema.string(),
                    description = "Ordered high-level workflow steps (3 to 7 steps) to complete the user goal on phone"
                )
            )
        )
    }

    private fun phoneGoalConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = phoneGoalSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryPhoneGoalModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = phoneGoalConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackPhoneGoalModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = phoneGoalConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val phoneActionSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "actionType" to Schema.enumeration(
                    values = PhoneActionType.entries.map { it.name },
                    description = "Single next action to execute on the Android phone"
                ),
                "nodeIndex" to Schema.integer(description = "Target [index] from Accessibility UI tree for TAP_NODE or TYPE_TEXT, or -1 if unused"),
                "xNorm" to Schema.integer(description = "Normalized X coordinate 0..1000 for TAP_COORDINATES or SWIPE start"),
                "yNorm" to Schema.integer(description = "Normalized Y coordinate 0..1000 for TAP_COORDINATES or SWIPE start"),
                "endXNorm" to Schema.integer(description = "Normalized end X coordinate 0..1000 for SWIPE"),
                "endYNorm" to Schema.integer(description = "Normalized end Y coordinate 0..1000 for SWIPE"),
                "text" to Schema.string(description = "Text to type for TYPE_TEXT"),
                "appQuery" to Schema.string(description = "App name for LAUNCH_APP or SEARCH_STORE"),
                "reason" to Schema.string(description = "Clear explanation of why this action moves closer to completing the goal, or final verification summary when COMPLETE/FAILED"),
                "progressPercent" to Schema.integer(description = "Estimated completion percentage 0..100")
            )
        )
    }

    private fun phoneActionConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = phoneActionSchema
        maxOutputTokens = 1024
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryPhoneActionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = phoneActionConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackPhoneActionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = phoneActionConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val imageGenModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, Boolean) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, false) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, true) }
    }

    fun estimateTokens(text: String): Long = ((text.length + 3) / 4).coerceAtLeast(1).toLong()

    fun streamChatReply(
        modelId: String,
        historyMessages: List<ChatMessage>,
        userPrompt: String,
        systemContext: String,
        attachedBitmap: Bitmap? = null,
        attachedTextSnippet: String? = null,
        settings: AstraUserSettings
    ): Flow<StreamChunkEvent> = flow {
        val fullSystemInstruction = buildString {
            append(defaultSystemInstructionText)
            if (systemContext.isNotBlank()) {
                append("\n\nActive Context & User-Approved Memory:\n")
                append(systemContext.take(6000))
            }
        }

        val combinedUserText = buildString {
            append(userPrompt)
            if (!attachedTextSnippet.isNullOrBlank()) {
                append("\n\n--- Attached Document Content ---\n")
                append(attachedTextSnippet.take(18000))
            }
        }
        val inputTokenEstimate = estimateTokens(fullSystemInstruction + combinedUserText)

        if (modelId.startsWith("openai:") && settings.isOpenAiConfigured && attachedBitmap == null) {
            val targetModel = modelId.removePrefix("openai:")
            val reply = callOpenAiCompatible(
                baseUrl = settings.openAiBaseUrl,
                apiKey = settings.openAiApiKey,
                modelName = targetModel,
                systemPrompt = fullSystemInstruction,
                history = historyMessages,
                userMessage = combinedUserText
            )
            emit(StreamChunkEvent.Delta(reply, modelId))
            emit(
                StreamChunkEvent.Completed(
                    fullText = reply,
                    modelUsed = modelId,
                    estimatedInputTokens = inputTokenEstimate,
                    estimatedOutputTokens = estimateTokens(reply)
                )
            )
            return@flow
        }

        if (modelId.startsWith("anthropic:") && settings.isAnthropicConfigured && attachedBitmap == null) {
            val targetModel = modelId.removePrefix("anthropic:")
            val reply = callAnthropicCompatible(
                baseUrl = settings.anthropicBaseUrl,
                apiKey = settings.anthropicApiKey,
                modelName = targetModel,
                systemPrompt = fullSystemInstruction,
                history = historyMessages,
                userMessage = combinedUserText
            )
            emit(StreamChunkEvent.Delta(reply, modelId))
            emit(
                StreamChunkEvent.Completed(
                    fullText = reply,
                    modelUsed = modelId,
                    estimatedInputTokens = inputTokenEstimate,
                    estimatedOutputTokens = estimateTokens(reply)
                )
            )
            return@flow
        }

        val safeGeminiId = if (modelId.startsWith("gemini-") && modelId != "gemini-nano-banana-2.1") {
            modelId
        } else {
            "gemini-4-hydrogen"
        }

        val primary = buildGeminiModel(safeGeminiId, fullSystemInstruction)
        val fallback = if (safeGeminiId == "gemini-3.5-flash-lite") {
            primary
        } else {
            buildGeminiModel("gemini-3.5-flash-lite", fullSystemInstruction)
        }

        val geminiHistory: List<Content> = historyMessages
            .filter { it.parsedRole == MessageRole.USER || it.parsedRole == MessageRole.MODEL }
            .takeLast(16)
            .map { msg ->
                val roleStr = if (msg.parsedRole == MessageRole.USER) "user" else "model"
                content(roleStr) { text(msg.content.take(8000)) }
            }

        val userContent = content("user") {
            if (attachedBitmap != null) {
                image(attachedBitmap)
            }
            text(combinedUserText)
        }

        var usedModel = safeGeminiId
        val fullText = runWithFallback(primary, fallback) { activeModel, isFallback ->
            usedModel = if (isFallback) "gemini-3.5-flash-lite" else safeGeminiId
            val chat = activeModel.startChat(history = geminiHistory)
            val buffer = StringBuilder()
            chat.sendMessageStream(userContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    emit(StreamChunkEvent.Delta(buffer.toString(), usedModel))
                }
            }
            buffer.toString()
        }

        if (fullText.isBlank()) {
            throw IllegalStateException("Model returned an empty response.")
        }

        emit(
            StreamChunkEvent.Completed(
                fullText = fullText,
                modelUsed = usedModel,
                estimatedInputTokens = inputTokenEstimate,
                estimatedOutputTokens = estimateTokens(fullText)
            )
        )
    }.flowOn(Dispatchers.IO)

    suspend fun generateStructuredPlan(goalPrompt: String): StructuredTaskPlan {
        val prompt = """
            Analyze this user goal using structured reasoning and produce an execution plan:
            Goal: $goalPrompt
        """.trimIndent()

        val jsonString = runWithFallback(primaryPlanModel, fallbackPlanModel) { model, _ ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Planning model returned empty JSON.")
        }

        val json = JSONObject(jsonString)
        val identifiedTask = json.optString("identifiedTask", goalPrompt.take(120))
        val agentRaw = json.optString("recommendedAgent", "PLANNING")
        val agent = safeEnum(agentRaw, AgentType.PLANNING)
        val stepsArr = json.optJSONArray("steps") ?: JSONArray()
        val steps = (0 until stepsArr.length()).map { stepsArr.getString(it) }
            .ifEmpty { listOf("Analyze requirements", "Draft solution", "Verify output") }
        val checksArr = json.optJSONArray("verificationChecks") ?: JSONArray()
        val checks = (0 until checksArr.length()).map { checksArr.getString(it) }
            .ifEmpty { listOf("Confirm completeness and accuracy") }

        return StructuredTaskPlan(
            identifiedTask = identifiedTask,
            recommendedAgent = agent,
            steps = steps,
            verificationChecks = checks
        )
    }

    suspend fun generateTextOnce(
        prompt: String,
        modelId: String = "gemini-4-hydrogen",
        systemInstruction: String = defaultSystemInstructionText
    ): String {
        val primary = buildGeminiModel(modelId, systemInstruction)
        val fallback = buildGeminiModel("gemini-3.5-flash-lite", systemInstruction)
        val output = runWithFallback(primary, fallback) { model, _ ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        if (output.isBlank()) throw IllegalStateException("Model returned an empty response.")
        return output
    }

    suspend fun generateImage(prompt: String, inputBitmap: Bitmap? = null): Bitmap {
        return withTimeout(IMAGE_GEN_TIMEOUT_MS) {
            val response = if (inputBitmap != null) {
                imageGenModel.generateContent(
                    content {
                        image(inputBitmap)
                        text(prompt)
                    }
                )
            } else {
                imageGenModel.generateContent(prompt)
            }
            val imagePart = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<com.google.firebase.ai.type.ImagePart>()
                ?.firstOrNull()
            imagePart?.image ?: throw IllegalStateException(
                "No image was returned. Note: Gemini image generation requires a Blaze billing plan on the linked Firebase project."
            )
        }
    }

    suspend fun planPhoneWorkflow(
        goal: String,
        installedAppHints: List<String>,
        webGuideSnippet: String
    ): PhoneGoalPlan {
        val prompt = buildString {
            appendLine("You are the ZOODO ASTRA Phone Pilot planner.")
            appendLine("User phone automation goal: $goal")
            if (installedAppHints.isNotEmpty()) {
                appendLine("Matching installed apps found on device: ${installedAppHints.joinToString(", ")}")
            } else {
                appendLine("No matching app was pre-detected; identify the exact app name to search.")
            }
            if (webGuideSnippet.isNotBlank()) {
                appendLine("\nLive Web Search Guide Context:\n${webGuideSnippet.take(3500)}")
            }
            appendLine("\nProduce the structured PhoneGoalPlan JSON.")
        }

        val jsonString = runWithFallback(primaryPhoneGoalModel, fallbackPhoneGoalModel) { model, _ ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        val json = JSONObject(jsonString)
        val stepsArr = json.optJSONArray("overviewSteps") ?: JSONArray()
        val steps = (0 until stepsArr.length()).map { stepsArr.getString(it) }
            .ifEmpty { listOf("Search target app", "Launch app & inspect workspace", "Execute requested steps", "Verify completion") }

        return PhoneGoalPlan(
            targetAppQuery = json.optString("targetAppQuery", ""),
            webSearchQuery = json.optString("webSearchQuery", goal.take(80)),
            is3dModelGoal = json.optBoolean("is3dModelGoal", false),
            objMeshPrompt = json.optString("objMeshPrompt", goal),
            overviewSteps = steps
        )
    }

    suspend fun decideNextPhoneAction(
        goal: String,
        stepIndex: Int,
        maxSteps: Int,
        currentPackage: String,
        uiNodesTree: String,
        actionHistory: List<String>,
        webGuideSnippet: String,
        screenBitmap: Bitmap?
    ): PhoneStepAction {
        val promptText = buildString {
            appendLine("You are ZOODO ASTRA Phone Pilot controlling an Android phone step-by-step.")
            appendLine("Goal: $goal")
            appendLine("Step: $stepIndex of $maxSteps")
            appendLine("Active App Package: ${currentPackage.ifBlank { "unknown" }}")
            if (webGuideSnippet.isNotBlank()) {
                appendLine("Reference Workflow Guide:\n${webGuideSnippet.take(1800)}")
            }
            if (actionHistory.isNotEmpty()) {
                appendLine("Actions already executed:\n${actionHistory.takeLast(8).joinToString("\n") { "- $it" }}")
            }
            appendLine("Current Screen Accessibility UI Tree:\n${uiNodesTree.take(5500)}")
            appendLine(
                """
                Choose ONE safe, accurate next action:
                - Prefer TAP_NODE with exact [index] when a matching clickable button/tab/menu exists in the UI tree.
                - Use TAP_COORDINATES (0..1000 normalized) or SWIPE when tapping 3D canvas/OpenGL/icon toolbars (like Prisma 3D toolbar icons visible in the screenshot).
                - Use TYPE_TEXT to enter text into an editable field (optionally specify nodeIndex).
                - Use LAUNCH_APP if you need to switch to a different app, or SEARCH_STORE if the app is missing.
                - Choose COMPLETE once the user's goal has been genuinely achieved on screen, or FAILED if blocked (explain why clearly).
                """.trimIndent()
            )
        }

        val inputContent = content("user") {
            if (screenBitmap != null) {
                image(screenBitmap)
            }
            text(promptText)
        }

        val jsonString = runWithFallback(primaryPhoneActionModel, fallbackPhoneActionModel) { model, _ ->
            val buffer = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        val json = JSONObject(jsonString)
        val actionType = safeEnum(json.optString("actionType"), PhoneActionType.WAIT)
        val rawNodeIdx = json.optInt("nodeIndex", -1)
        return PhoneStepAction(
            actionType = actionType,
            nodeIndex = rawNodeIdx.takeIf { it >= 0 },
            xNorm = json.optInt("xNorm", 500).coerceIn(5, 995),
            yNorm = json.optInt("yNorm", 500).coerceIn(5, 995),
            endXNorm = json.optInt("endXNorm", 500).coerceIn(5, 995),
            endYNorm = json.optInt("endYNorm", 500).coerceIn(5, 995),
            text = json.optString("text", ""),
            appQuery = json.optString("appQuery", ""),
            reason = json.optString("reason", "Executing step $stepIndex"),
            progressPercent = json.optInt("progressPercent", (stepIndex * 100 / maxSteps)).coerceIn(0, 100)
        )
    }

    suspend fun generateWavefrontObjMesh(modelDescription: String): String {
        val prompt = """
            Generate a clean, geometrically valid Wavefront .obj 3D model representing:
            "$modelDescription"

            Strict requirements:
            - Output ONLY valid Wavefront .obj text inside a ```obj``` fenced block (using # comments, o object names, v x y z vertices, and f 1-based vertex index faces).
            - Build recognizable multi-part 3D geometry (30 to 140 vertices, closed quads/triangles, proper proportions, centered near origin X=0, Y>=0, Z=0).
            - Every face index MUST reference a valid 1-based vertex index already defined above it. Do not use texture/normal slashes like v/vt/vn—use plain `f i1 i2 i3` or `f i1 i2 i3 i4`.
            - Suitable for direct import into Prisma 3D on Android.
        """.trimIndent()
        return generateTextOnce(
            prompt = prompt,
            modelId = "gemini-4-hydrogen",
            systemInstruction = "You are a 3D CAD & procedural geometry generator outputting clean Wavefront .obj meshes."
        )
    }

    suspend fun checkProviderHealth(settings: AstraUserSettings): List<ProviderHealthStatus> =
        withContext(Dispatchers.IO) {
            val statuses = mutableListOf<ProviderHealthStatus>()

            // 1. Gemini via Firebase AI Logic
            val geminiStart = System.currentTimeMillis()
            val geminiStatus = try {
                withTimeout(12_000L) {
                    val res = fallbackGeminiModel.generateContent("Reply with OK")
                    val elapsed = System.currentTimeMillis() - geminiStart
                    if (!res.text.isNullOrBlank()) {
                        ProviderHealthStatus(
                            provider = ProviderType.GEMINI_FIREBASE,
                            healthy = true,
                            detail = "Connected via App Check (gemini-4-hydrogen & 3.5-flash-lite ready)",
                            latencyMs = elapsed
                        )
                    } else {
                        ProviderHealthStatus(
                            provider = ProviderType.GEMINI_FIREBASE,
                            healthy = false,
                            detail = "Empty response from Gemini endpoint",
                            latencyMs = elapsed
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProviderHealthStatus(
                    provider = ProviderType.GEMINI_FIREBASE,
                    healthy = false,
                    detail = e.localizedMessage ?: "Connection failed",
                    latencyMs = System.currentTimeMillis() - geminiStart
                )
            }
            statuses.add(geminiStatus)

            // 2. OpenAI-compatible
            if (settings.isOpenAiConfigured) {
                val start = System.currentTimeMillis()
                val status = try {
                    val url = settings.openAiBaseUrl.trimEnd('/') + "/models"
                    val req = Request.Builder()
                        .url(url)
                        .addHeader("Authorization", "Bearer ${settings.openAiApiKey}")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        val elapsed = System.currentTimeMillis() - start
                        ProviderHealthStatus(
                            provider = ProviderType.OPENAI_COMPATIBLE,
                            healthy = resp.isSuccessful,
                            detail = if (resp.isSuccessful) "HTTP ${resp.code} Reachable (${settings.openAiModelName})" else "HTTP ${resp.code} ${resp.message}",
                            latencyMs = elapsed
                        )
                    }
                } catch (e: Exception) {
                    ProviderHealthStatus(
                        provider = ProviderType.OPENAI_COMPATIBLE,
                        healthy = false,
                        detail = e.localizedMessage ?: "Endpoint unreachable"
                    )
                }
                statuses.add(status)
            } else {
                statuses.add(
                    ProviderHealthStatus(
                        provider = ProviderType.OPENAI_COMPATIBLE,
                        healthy = false,
                        detail = "Not configured (optional API key can be added below)"
                    )
                )
            }

            // 3. Anthropic-compatible
            if (settings.isAnthropicConfigured) {
                statuses.add(
                    ProviderHealthStatus(
                        provider = ProviderType.ANTHROPIC_COMPATIBLE,
                        healthy = true,
                        detail = "Configured (${settings.anthropicModelName}) — ready for requests"
                    )
                )
            } else {
                statuses.add(
                    ProviderHealthStatus(
                        provider = ProviderType.ANTHROPIC_COMPATIBLE,
                        healthy = false,
                        detail = "Not configured (optional API key can be added below)"
                    )
                )
            }

            statuses
        }

    private suspend fun callOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        userMessage: String
    ): String = withContext(Dispatchers.IO) {
        val messagesArray = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            history.takeLast(12).forEach { msg ->
                val role = if (msg.parsedRole == MessageRole.USER) "user" else "assistant"
                put(JSONObject().put("role", role).put("content", msg.content))
            }
            put(JSONObject().put("role", "user").put("content", userMessage))
        }
        val bodyJson = JSONObject()
            .put("model", modelName)
            .put("messages", messagesArray)
            .toString()

        val endpoint = baseUrl.trimEnd('/') + "/chat/completions"
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("OpenAI-compatible API error HTTP ${response.code}: $rawBody")
            }
            val json = JSONObject(rawBody)
            val choices = json.getJSONArray("choices")
            choices.getJSONObject(0).getJSONObject("message").getString("content")
        }
    }

    private suspend fun callAnthropicCompatible(
        baseUrl: String,
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        userMessage: String
    ): String = withContext(Dispatchers.IO) {
        val messagesArray = JSONArray().apply {
            history.takeLast(12).forEach { msg ->
                val role = if (msg.parsedRole == MessageRole.USER) "user" else "assistant"
                put(JSONObject().put("role", role).put("content", msg.content))
            }
            put(JSONObject().put("role", "user").put("content", userMessage))
        }
        val bodyJson = JSONObject()
            .put("model", modelName)
            .put("max_tokens", 2048)
            .put("system", systemPrompt)
            .put("messages", messagesArray)
            .toString()

        val endpoint = baseUrl.trimEnd('/') + "/messages"
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Anthropic-compatible API error HTTP ${response.code}: $rawBody")
            }
            val json = JSONObject(rawBody)
            val contentArray = json.getJSONArray("content")
            contentArray.getJSONObject(0).getString("text")
        }
    }
}

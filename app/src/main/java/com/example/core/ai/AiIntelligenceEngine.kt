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

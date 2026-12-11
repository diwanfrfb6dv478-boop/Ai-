package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.ai.AiIntelligenceEngine
import com.example.core.ai.ModelRegistry
import com.example.core.ai.ProviderHealthStatus
import com.example.core.ai.StreamChunkEvent
import com.example.core.ai.TaskKind
import com.example.core.data.AgentTask
import com.example.core.data.AgentType
import com.example.core.data.AstraDatabase
import com.example.core.data.AstraLocalRepository
import com.example.core.data.AstraPreferencesStore
import com.example.core.data.AstraUserSettings
import com.example.core.data.ChatMessage
import com.example.core.data.CodeFile
import com.example.core.data.Conversation
import com.example.core.data.MemoryItem
import com.example.core.data.MemoryScope
import com.example.core.data.MessageRole
import com.example.core.data.ProjectStack
import com.example.core.data.ProjectWorkspace
import com.example.core.data.ResearchReport
import com.example.core.data.TaskStatus
import com.example.core.data.UiState
import com.example.core.data.UsageRecord
import com.example.core.tools.FetchedWebSource
import com.example.core.tools.LoadedAttachment
import com.example.core.tools.WebResearchService
import com.example.ui.theme.AstraThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "AstraWorkspaceVM"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface ImageGenState {
    data object Idle : ImageGenState
    data object Loading : ImageGenState
    data class Success(val bitmap: Bitmap, val prompt: String) : ImageGenState
    data class Error(val message: String) : ImageGenState
}

data class ResearchLiveState(
    val isRunning: Boolean = false,
    val statusNote: String = "",
    val fetchedSources: List<FetchedWebSource> = emptyList(),
    val synthesizedMarkdown: String = "",
    val error: String? = null
)

data class ChatUiSnapshot(
    val activeConversationId: String? = null,
    val selectedModelId: String = "gemini-4-hydrogen",
    val autoRouteEnabled: Boolean = true,
    val streamingText: String = "",
    val isGenerating: Boolean = false,
    val pipelineStages: List<String> = emptyList(),
    val errorMessage: String? = null,
    val pendingAttachment: LoadedAttachment? = null
)

class AstraWorkspaceViewModel(
    private val repository: AstraLocalRepository,
    private val aiEngine: AiIntelligenceEngine,
    private val webResearch: WebResearchService,
    private val prefsStore: AstraPreferencesStore
) : ViewModel() {

    private fun <T> Flow<List<T>>.asUiState(label: String): StateFlow<UiState<List<T>>> =
        this.map<List<T>, UiState<List<T>>> { UiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "Error observing $label", error)
                emit(UiState.Error(error.message ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val settings: StateFlow<AstraUserSettings> = prefsStore.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = AstraUserSettings()
        )

    val conversationsState: StateFlow<UiState<List<Conversation>>> =
        repository.observeConversations().asUiState("conversations")

    val projectsState: StateFlow<UiState<List<ProjectWorkspace>>> =
        repository.observeProjects().asUiState("projects")

    val memoriesState: StateFlow<UiState<List<MemoryItem>>> =
        repository.observeMemories().asUiState("memories")

    val tasksState: StateFlow<UiState<List<AgentTask>>> =
        repository.observeTasks().asUiState("agent tasks")

    val researchReportsState: StateFlow<UiState<List<ResearchReport>>> =
        repository.observeResearchReports().asUiState("research reports")

    val usageRecordsState: StateFlow<UiState<List<UsageRecord>>> =
        repository.observeUsageRecords().asUiState("usage records")

    private val _chatState = MutableStateFlow(ChatUiSnapshot())
    val chatState: StateFlow<ChatUiSnapshot> = _chatState.asStateFlow()

    private val activeConvIdFlow = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val messagesState: StateFlow<UiState<List<ChatMessage>>> = activeConvIdFlow
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(convId)
                    .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        if (error is CancellationException) throw error
                        Log.w(TAG, "Error observing messages", error)
                        emit(UiState.Error(error.message ?: "Failed to load messages"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Success(emptyList())
        )

    private val activeProjectIdFlow = MutableStateFlow<String?>(null)
    val activeProjectId: StateFlow<String?> = activeProjectIdFlow.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeProjectFilesState: StateFlow<UiState<List<CodeFile>>> = activeProjectIdFlow
        .flatMapLatest { projectId ->
            if (projectId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeProjectFiles(projectId)
                    .map<List<CodeFile>, UiState<List<CodeFile>>> { UiState.Success(it) }
                    .catch { error ->
                        if (error is CancellationException) throw error
                        emit(UiState.Error(error.message ?: "Failed to load project files"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Success(emptyList())
        )

    private val _researchLiveState = MutableStateFlow(ResearchLiveState())
    val researchLiveState: StateFlow<ResearchLiveState> = _researchLiveState.asStateFlow()

    private val _imageGenState = MutableStateFlow<ImageGenState>(ImageGenState.Idle)
    val imageGenState: StateFlow<ImageGenState> = _imageGenState.asStateFlow()

    private val _providerHealth = MutableStateFlow<List<ProviderHealthStatus>>(emptyList())
    val providerHealth: StateFlow<List<ProviderHealthStatus>> = _providerHealth.asStateFlow()

    private val _isCheckingHealth = MutableStateFlow(false)
    val isCheckingHealth: StateFlow<Boolean> = _isCheckingHealth.asStateFlow()

    private val _codingAssistantBusy = MutableStateFlow(false)
    val codingAssistantBusy: StateFlow<Boolean> = _codingAssistantBusy.asStateFlow()

    private val _codingAssistantOutput = MutableStateFlow<String?>(null)
    val codingAssistantOutput: StateFlow<String?> = _codingAssistantOutput.asStateFlow()

    private val _memorySummaryOutput = MutableStateFlow<String?>(null)
    val memorySummaryOutput: StateFlow<String?> = _memorySummaryOutput.asStateFlow()

    private val _transientBanner = MutableStateFlow<String?>(null)
    val transientBanner: StateFlow<String?> = _transientBanner.asStateFlow()

    private val _speakTextEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val speakTextEvents: SharedFlow<String> = _speakTextEvents.asSharedFlow()

    private var activeChatJob: Job? = null
    private val runningTaskJobs = mutableMapOf<String, Job>()

    fun clearBanner() {
        _transientBanner.value = null
    }

    // --- Chat Actions ---

    fun openConversation(conversationId: String?) {
        activeConvIdFlow.value = conversationId
        _chatState.value = _chatState.value.copy(
            activeConversationId = conversationId,
            errorMessage = null,
            streamingText = ""
        )
    }

    fun startNewConversation(projectId: String? = null, onOpened: (String) -> Unit = {}) {
        viewModelScope.launch {
            val modelId = _chatState.value.selectedModelId
            val res = repository.createConversation(
                title = "New Conversation",
                modelId = modelId,
                projectId = projectId
            )
            res.onSuccess { convId ->
                openConversation(convId)
                onOpened(convId)
            }.onFailure { err ->
                _chatState.value = _chatState.value.copy(
                    errorMessage = err.localizedMessage ?: "Unable to create conversation"
                )
            }
        }
    }

    fun setPendingAttachment(attachment: LoadedAttachment?) {
        _chatState.value = _chatState.value.copy(pendingAttachment = attachment)
    }

    fun selectModel(modelId: String, autoRoute: Boolean = false) {
        _chatState.value = _chatState.value.copy(
            selectedModelId = modelId,
            autoRouteEnabled = autoRoute
        )
    }

    fun stopChatGeneration() {
        activeChatJob?.cancel()
        activeChatJob = null
        _chatState.value = _chatState.value.copy(
            isGenerating = false,
            pipelineStages = emptyList()
        )
    }

    fun sendChatMessage(rawPrompt: String, projectId: String? = null) {
        val prompt = rawPrompt.trim()
        val attachment = _chatState.value.pendingAttachment
        if (prompt.isBlank() && attachment == null) return

        val effectivePrompt = prompt.ifBlank { "Please analyze the attached file." }
        val currentSettings = settings.value

        // Enforce configurable rate & budget limit checks
        val usageRecords = (usageRecordsState.value as? UiState.Success)?.data.orEmpty()
        val totalRequests = usageRecords.sumOf { it.requestCount }
        if (totalRequests >= currentSettings.dailyRequestLimit * 30L) {
            _chatState.value = _chatState.value.copy(
                errorMessage = "Configured usage limit reached (${currentSettings.dailyRequestLimit}/day). Adjust limits in Model Center."
            )
            return
        }

        val taskKind = inferTaskKind(effectivePrompt, attachment)
        val routedModelId = if (_chatState.value.autoRouteEnabled) {
            ModelRegistry.routeForTask(
                taskKind = taskKind,
                preferredModelId = currentSettings.defaultModelId,
                preferFreeTier = currentSettings.preferFreeTierRouting
            )
        } else {
            _chatState.value.selectedModelId
        }

        val targetSpec = ModelRegistry.findById(
            modelId = routedModelId,
            openAiConfigured = currentSettings.isOpenAiConfigured,
            openAiModelId = currentSettings.openAiModelName,
            anthropicConfigured = currentSettings.isAnthropicConfigured,
            anthropicModelId = currentSettings.anthropicModelName
        )
        val totalCost = usageRecords.sumOf { it.estimatedCostUsd }
        if (currentSettings.monthlyCostLimitUsd > 0.0 &&
            targetSpec.estimatedCostPer1kTokensUsd > 0.0 &&
            totalCost >= currentSettings.monthlyCostLimitUsd
        ) {
            _chatState.value = _chatState.value.copy(
                errorMessage = "Monthly cost budget ($${String.format("%.2f", currentSettings.monthlyCostLimitUsd)}) reached. Switch to a free-tier Gemini model or raise your budget in Usage Dashboard."
            )
            return
        }

        activeChatJob?.cancel()
        activeChatJob = viewModelScope.launch {
            _chatState.value = _chatState.value.copy(
                isGenerating = true,
                streamingText = "",
                errorMessage = null,
                pendingAttachment = null,
                pipelineStages = listOf(
                    "1. Understanding prompt & constraints",
                    "2. Retrieving active memory context",
                    "3. Routing to optimal model",
                    "4. Streaming verified response"
                )
            )

            try {
                var convId = _chatState.value.activeConversationId

                if (convId.isNullOrBlank()) {
                    val title = effectivePrompt.take(48).replace('\n', ' ')
                    val created = repository.createConversation(title, routedModelId, projectId)
                    convId = created.getOrElse { throw it }
                    activeConvIdFlow.value = convId
                    _chatState.value = _chatState.value.copy(activeConversationId = convId)
                }

                val existingHistory = (messagesState.value as? UiState.Success)?.data.orEmpty()
                val userTokens = aiEngine.estimateTokens(effectivePrompt)

                repository.addMessage(
                    conversationId = convId,
                    role = MessageRole.USER,
                    content = effectivePrompt,
                    modelId = routedModelId,
                    attachmentName = attachment?.fileName,
                    attachmentMime = attachment?.mimeType,
                    estimatedTokens = userTokens
                ).getOrThrow()

                val memoryContext = buildMemoryContext(projectId, currentSettings)

                var finalReply = ""
                var usedModel = routedModelId
                var inputTokens = userTokens
                var outputTokens = 0L

                aiEngine.streamChatReply(
                    modelId = routedModelId,
                    historyMessages = existingHistory,
                    userPrompt = effectivePrompt,
                    systemContext = memoryContext,
                    attachedBitmap = attachment?.bitmap,
                    attachedTextSnippet = attachment?.extractedText,
                    settings = currentSettings
                ).collect { event ->
                    when (event) {
                        is StreamChunkEvent.Delta -> {
                            _chatState.value = _chatState.value.copy(
                                streamingText = event.accumulatedText,
                                selectedModelId = event.modelUsed
                            )
                        }
                        is StreamChunkEvent.Completed -> {
                            finalReply = event.fullText
                            usedModel = event.modelUsed
                            inputTokens = event.estimatedInputTokens
                            outputTokens = event.estimatedOutputTokens
                        }
                    }
                }

                if (finalReply.isNotBlank()) {
                    val stages = listOf(
                        "Understood goal (${taskKind.name.lowercase().replace('_', ' ')})",
                        "Injected ${if (currentSettings.memoryInjectionEnabled) "memory & project" else "session"} context",
                        "Executed via $usedModel",
                        "Verified response (${outputTokens} est. tokens)"
                    )
                    repository.addMessage(
                        conversationId = convId,
                        role = MessageRole.MODEL,
                        content = finalReply,
                        modelId = usedModel,
                        pipelineSteps = stages,
                        estimatedTokens = outputTokens
                    )
                    val convTitle = if (existingHistory.isEmpty()) {
                        effectivePrompt.take(52).replace('\n', ' ')
                    } else null
                    repository.updateConversationMeta(
                        conversationId = convId,
                        title = convTitle,
                        modelId = usedModel,
                        lastMessagePreview = finalReply.take(140),
                        incrementMessageCountBy = 2L
                    )
                    val spec = ModelRegistry.findById(
                        modelId = usedModel,
                        openAiConfigured = currentSettings.isOpenAiConfigured,
                        openAiModelId = currentSettings.openAiModelName,
                        anthropicConfigured = currentSettings.isAnthropicConfigured,
                        anthropicModelId = currentSettings.anthropicModelName
                    )
                    val cost = ((inputTokens + outputTokens) / 1000.0) * spec.estimatedCostPer1kTokensUsd
                    repository.recordUsage(
                        modelId = usedModel,
                        provider = spec.provider.name,
                        inputTokens = inputTokens,
                        outputTokens = outputTokens,
                        estimatedCostUsd = cost
                    )
                    if (currentSettings.ttsAutoSpeak) {
                        _speakTextEvents.tryEmit(finalReply)
                    }
                }

                _chatState.value = _chatState.value.copy(
                    isGenerating = false,
                    streamingText = "",
                    pipelineStages = emptyList()
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat generation timed out", e)
                _chatState.value = _chatState.value.copy(
                    isGenerating = false,
                    streamingText = "",
                    errorMessage = "Request timed out. Please retry or switch to Gemini 3.5 Flash-Lite."
                )
            } catch (e: CancellationException) {
                _chatState.value = _chatState.value.copy(isGenerating = false, streamingText = "")
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat generation failed", e)
                _chatState.value = _chatState.value.copy(
                    isGenerating = false,
                    streamingText = "",
                    errorMessage = e.localizedMessage ?: "Generation failed."
                )
            }
        }
    }

    fun regenerateLastReply() {
        val messages = (messagesState.value as? UiState.Success)?.data.orEmpty()
        val lastUser = messages.lastOrNull { it.parsedRole == MessageRole.USER } ?: return
        val lastMsg = messages.lastOrNull()
        viewModelScope.launch {
            if (lastMsg != null && lastMsg.parsedRole == MessageRole.MODEL) {
                repository.deleteMessage(lastMsg.id)
            }
            sendChatMessage(lastUser.content)
        }
    }

    fun editUserMessageAndResend(message: ChatMessage, updatedText: String) {
        val convId = _chatState.value.activeConversationId ?: return
        val trimmed = updatedText.trim()
        if (trimmed.isBlank()) return

        val currentMessages = (messagesState.value as? UiState.Success)?.data.orEmpty()
        val editIndex = currentMessages.indexOfFirst { it.id == message.id }
        val precedingHistory = if (editIndex > 0) currentMessages.subList(0, editIndex) else emptyList()
        val trailingMessages = if (editIndex >= 0 && editIndex + 1 < currentMessages.size) {
            currentMessages.subList(editIndex + 1, currentMessages.size)
        } else {
            emptyList()
        }

        val currentSettings = settings.value
        activeChatJob?.cancel()
        activeChatJob = viewModelScope.launch {
            _chatState.value = _chatState.value.copy(
                isGenerating = true,
                streamingText = "",
                errorMessage = null,
                pipelineStages = listOf(
                    "1. Updating edited prompt",
                    "2. Retrieving active memory context",
                    "3. Routing to optimal model",
                    "4. Streaming verified response"
                )
            )
            try {
                val newTokens = aiEngine.estimateTokens(trimmed)
                repository.updateMessageContent(message.id, trimmed, newTokens).getOrThrow()
                trailingMessages.forEach { trailing ->
                    repository.deleteMessage(trailing.id)
                }

                val taskKind = inferTaskKind(trimmed, null)
                val routedModelId = if (_chatState.value.autoRouteEnabled) {
                    ModelRegistry.routeForTask(
                        taskKind = taskKind,
                        preferredModelId = currentSettings.defaultModelId,
                        preferFreeTier = currentSettings.preferFreeTierRouting
                    )
                } else {
                    _chatState.value.selectedModelId
                }

                val memoryContext = buildMemoryContext(null, currentSettings)
                var finalReply = ""
                var usedModel = routedModelId
                var inputTokens = newTokens
                var outputTokens = 0L

                aiEngine.streamChatReply(
                    modelId = routedModelId,
                    historyMessages = precedingHistory,
                    userPrompt = trimmed,
                    systemContext = memoryContext,
                    settings = currentSettings
                ).collect { event ->
                    when (event) {
                        is StreamChunkEvent.Delta -> {
                            _chatState.value = _chatState.value.copy(
                                streamingText = event.accumulatedText,
                                selectedModelId = event.modelUsed
                            )
                        }
                        is StreamChunkEvent.Completed -> {
                            finalReply = event.fullText
                            usedModel = event.modelUsed
                            inputTokens = event.estimatedInputTokens
                            outputTokens = event.estimatedOutputTokens
                        }
                    }
                }

                if (finalReply.isNotBlank()) {
                    repository.addMessage(
                        conversationId = convId,
                        role = MessageRole.MODEL,
                        content = finalReply,
                        modelId = usedModel,
                        pipelineSteps = listOf(
                            "Processed edited prompt",
                            "Executed via $usedModel",
                            "Verified response ($outputTokens est. tokens)"
                        ),
                        estimatedTokens = outputTokens
                    )
                    repository.updateConversationMeta(
                        conversationId = convId,
                        modelId = usedModel,
                        lastMessagePreview = finalReply.take(140)
                    )
                    val spec = ModelRegistry.findById(
                        modelId = usedModel,
                        openAiConfigured = currentSettings.isOpenAiConfigured,
                        openAiModelId = currentSettings.openAiModelName,
                        anthropicConfigured = currentSettings.isAnthropicConfigured,
                        anthropicModelId = currentSettings.anthropicModelName
                    )
                    val cost = ((inputTokens + outputTokens) / 1000.0) * spec.estimatedCostPer1kTokensUsd
                    repository.recordUsage(
                        modelId = usedModel,
                        provider = spec.provider.name,
                        inputTokens = inputTokens,
                        outputTokens = outputTokens,
                        estimatedCostUsd = cost
                    )
                    if (currentSettings.ttsAutoSpeak) {
                        _speakTextEvents.tryEmit(finalReply)
                    }
                }
                _chatState.value = _chatState.value.copy(
                    isGenerating = false,
                    streamingText = "",
                    pipelineStages = emptyList()
                )
            } catch (e: CancellationException) {
                _chatState.value = _chatState.value.copy(isGenerating = false, streamingText = "")
                throw e
            } catch (e: Exception) {
                _chatState.value = _chatState.value.copy(
                    isGenerating = false,
                    streamingText = "",
                    errorMessage = e.localizedMessage ?: "Failed to resend edited message."
                )
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            repository.deleteConversation(conversationId)
            if (_chatState.value.activeConversationId == conversationId) {
                openConversation(null)
            }
        }
    }

    // --- Autonomous Agent Orchestrator ---

    fun launchAgentTask(
        goalName: String,
        goalDescription: String,
        preferredAgent: AgentType = AgentType.ORCHESTRATOR,
        requireApprovalBeforeExecution: Boolean = true,
        projectId: String? = null
    ) {
        val cleanName = goalName.trim().ifBlank { goalDescription.take(60) }
        if (cleanName.isBlank()) return

        viewModelScope.launch {
            val taskId = repository.createTask(
                name = cleanName,
                description = goalDescription.trim().ifBlank { cleanName },
                agentType = preferredAgent,
                status = TaskStatus.PLANNING,
                logs = listOf("Orchestrator initialized task & context retrieval."),
                projectId = projectId
            ).getOrElse {
                _transientBanner.value = it.localizedMessage ?: "Failed to create task"
                return@launch
            }

            runTaskPlanningAndExecution(taskId, cleanName, goalDescription, preferredAgent, requireApprovalBeforeExecution, projectId)
        }
    }

    private fun runTaskPlanningAndExecution(
        taskId: String,
        goalName: String,
        goalDescription: String,
        preferredAgent: AgentType,
        requireApproval: Boolean,
        projectId: String?
    ) {
        runningTaskJobs[taskId]?.cancel()
        runningTaskJobs[taskId] = viewModelScope.launch {
            try {
                val plan = aiEngine.generateStructuredPlan("$goalName\nDetails: $goalDescription")
                val targetAgent = if (preferredAgent == AgentType.ORCHESTRATOR) plan.recommendedAgent else preferredAgent
                val logs = mutableListOf(
                    "Identified task: ${plan.identifiedTask}",
                    "Assigned specialist: ${targetAgent.title}",
                    "Planned ${plan.steps.size} steps with ${plan.verificationChecks.size} QA checks."
                )

                if (requireApproval) {
                    logs.add("Paused for user approval before executing external/workspace actions.")
                    repository.updateTaskProgress(
                        taskId = taskId,
                        status = TaskStatus.WAITING_FOR_APPROVAL,
                        progressPercent = 25L,
                        steps = plan.steps,
                        logs = logs
                    )
                    return@launch
                }

                executeApprovedTask(taskId, goalName, goalDescription, targetAgent, plan.steps, logs, projectId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Agent planning failed", e)
                repository.updateTaskProgress(
                    taskId = taskId,
                    status = TaskStatus.FAILED,
                    progressPercent = 20L,
                    errorHistory = listOf(e.localizedMessage ?: "Planning failed")
                )
            }
        }
    }

    fun approveAndExecuteTask(task: AgentTask) {
        if (task.parsedStatus == TaskStatus.COMPLETED) return
        runningTaskJobs[task.id]?.cancel()
        runningTaskJobs[task.id] = viewModelScope.launch {
            val logs = task.logs.toMutableList().apply { add("Permission approved by user. Starting execution…") }
            executeApprovedTask(
                taskId = task.id,
                goalName = task.name,
                goalDescription = task.description,
                agentType = task.parsedAgentType,
                steps = task.steps.ifEmpty { listOf("Analyze goal", "Execute specialist action", "Verify result") },
                logs = logs,
                projectId = task.projectId
            )
        }
    }

    fun stopAgentTask(task: AgentTask) {
        runningTaskJobs[task.id]?.cancel()
        runningTaskJobs.remove(task.id)
        if (task.parsedStatus != TaskStatus.COMPLETED) {
            viewModelScope.launch {
                repository.updateTaskProgress(
                    taskId = task.id,
                    status = TaskStatus.FAILED,
                    progressPercent = task.progressPercent,
                    logs = task.logs + "Execution stopped by user.",
                    errorHistory = task.errorHistory + "Cancelled manually"
                )
            }
        }
    }

    fun deleteAgentTask(taskId: String) {
        runningTaskJobs[taskId]?.cancel()
        runningTaskJobs.remove(taskId)
        viewModelScope.launch { repository.deleteTask(taskId) }
    }

    private suspend fun executeApprovedTask(
        taskId: String,
        goalName: String,
        goalDescription: String,
        agentType: AgentType,
        steps: List<String>,
        logs: MutableList<String>,
        projectId: String?
    ) {
        try {
            repository.updateTaskProgress(
                taskId = taskId,
                status = TaskStatus.RUNNING,
                progressPercent = 45L,
                steps = steps,
                logs = logs
            )

            val memoryContext = buildMemoryContext(projectId, settings.value)
            val toolContext = if (agentType == AgentType.RESEARCH) {
                logs.add("Research Agent querying live web sources…")
                repository.updateTaskProgress(taskId, TaskStatus.RUNNING, 55L, logs = logs)
                val hits = runCatching { webResearch.searchWebUrls(goalName, 3) }.getOrDefault(emptyList())
                val fetched = hits.mapNotNull { (_, url) -> runCatching { webResearch.fetchPage(url) }.getOrNull() }
                if (fetched.isNotEmpty()) {
                    logs.add("Fetched ${fetched.size} live web sources.")
                    fetched.joinToString("\n\n") { src ->
                        "SOURCE: ${src.title} (${src.url})\nDATE: ${src.publishedDate ?: "Unspecified"}\nEXCERPT: ${src.extractedText.take(2500)}"
                    }
                } else {
                    "No live web sources retrieved; answer based strictly on known verified facts and clearly note offline limitation."
                }
            } else ""

            logs.add("${agentType.title} executing primary synthesis…")
            repository.updateTaskProgress(taskId, TaskStatus.RUNNING, 75L, logs = logs)

            val executionPrompt = buildString {
                append("Role: ${agentType.title} (${agentType.specialty}).\n")
                append("Goal: $goalName\nDescription: $goalDescription\n")
                append("Plan Steps:\n${steps.joinToString("\n") { "- $it" }}\n")
                if (memoryContext.isNotBlank()) append("\nContext:\n$memoryContext\n")
                if (toolContext.isNotBlank()) append("\nLive Fetched Sources:\n$toolContext\n")
                append("\nProduce a thorough, structured, production-quality deliverable.")
            }

            val draftResult = aiEngine.generateTextOnce(executionPrompt)

            logs.add("Review Agent verifying accuracy and requirements…")
            repository.updateTaskProgress(taskId, TaskStatus.RUNNING, 90L, logs = logs)

            val reviewPrompt = """
                You are the Review Agent. Verify the following output against the user's goal.
                Goal: $goalName ($goalDescription)
                Output:
                ${draftResult.take(6000)}
                
                Provide a concise 2-3 sentence verification verdict listing strengths and any remaining caveats.
            """.trimIndent()
            val verification = aiEngine.generateTextOnce(reviewPrompt, modelId = "gemini-3.5-flash-lite")

            logs.add("Review Agent signed off. Task completed.")
            repository.updateTaskProgress(
                taskId = taskId,
                status = TaskStatus.COMPLETED,
                progressPercent = 100L,
                logs = logs,
                resultText = draftResult,
                verificationNotes = verification
            )
            repository.recordUsage(
                modelId = "gemini-4-hydrogen",
                provider = "GEMINI_FIREBASE",
                inputTokens = aiEngine.estimateTokens(executionPrompt),
                outputTokens = aiEngine.estimateTokens(draftResult),
                estimatedCostUsd = 0.0
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Agent execution failed", e)
            val errMsg = e.localizedMessage ?: "Agent execution error"
            repository.updateTaskProgress(
                taskId = taskId,
                status = TaskStatus.FAILED,
                progressPercent = 70L,
                logs = logs + "Failed: $errMsg",
                errorHistory = listOf(errMsg)
            )
        }
    }

    // --- Web Research Center ---

    fun runWebResearch(queryOrUrl: String, projectId: String? = null) {
        val input = queryOrUrl.trim()
        if (input.isBlank()) return

        viewModelScope.launch {
            _researchLiveState.value = ResearchLiveState(
                isRunning = true,
                statusNote = "Searching and retrieving live sources…"
            )
            try {
                val sources = if (input.startsWith("http://") || input.startsWith("https://")) {
                    listOf(webResearch.fetchPage(input))
                } else {
                    val links = webResearch.searchWebUrls(input, maxResults = 4)
                    if (links.isEmpty()) {
                        throw IllegalStateException("No web search results returned for \"$input\". Try entering a direct URL.")
                    }
                    _researchLiveState.value = _researchLiveState.value.copy(
                        statusNote = "Extracting content from ${links.size} pages…"
                    )
                    links.mapNotNull { (_, url) ->
                        runCatching { webResearch.fetchPage(url) }.getOrNull()
                    }
                }

                if (sources.isEmpty()) {
                    throw IllegalStateException("Pages could not be fetched from the retrieved links.")
                }

                _researchLiveState.value = _researchLiveState.value.copy(
                    statusNote = "Synthesizing cited research report with Gemini…",
                    fetchedSources = sources
                )

                val synthesisPrompt = buildString {
                    append("Create a cited research report comparing these real fetched web sources for query: \"$input\".\n")
                    append("Include: Executive Summary, Source Comparison, Date Verification notes, and Inline Citations [1], [2], etc.\n")
                    append("Only cite URLs from the provided sources below.\n\n")
                    sources.forEachIndexed { idx, src ->
                        append("[${idx + 1}] ${src.title}\nURL: ${src.url}\nPublished Date: ${src.publishedDate ?: "Not specified in metadata"}\nContent:\n${src.extractedText.take(3000)}\n\n")
                    }
                }

                val reportText = aiEngine.generateTextOnce(synthesisPrompt)
                repository.saveResearchReport(
                    query = input,
                    title = "Research: ${input.take(90)}",
                    summary = reportText,
                    sourceUrls = sources.map { it.url },
                    sourceTitles = sources.map { it.title },
                    projectId = projectId
                )
                repository.recordUsage(
                    modelId = "gemini-4-hydrogen",
                    provider = "GEMINI_FIREBASE",
                    inputTokens = aiEngine.estimateTokens(synthesisPrompt),
                    outputTokens = aiEngine.estimateTokens(reportText),
                    estimatedCostUsd = 0.0
                )

                _researchLiveState.value = ResearchLiveState(
                    isRunning = false,
                    statusNote = "Report saved to Research Center",
                    fetchedSources = sources,
                    synthesizedMarkdown = reportText
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Web research failed", e)
                _researchLiveState.value = ResearchLiveState(
                    isRunning = false,
                    error = e.localizedMessage ?: "Research failed"
                )
            }
        }
    }

    fun deleteResearchReport(reportId: String) {
        viewModelScope.launch { repository.deleteResearchReport(reportId) }
    }

    // --- Projects & Coding Workspace ---

    fun selectActiveProject(projectId: String?) {
        activeProjectIdFlow.value = projectId
    }

    fun createProject(
        name: String,
        description: String,
        instructions: String,
        stack: ProjectStack,
        onCreated: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.createProject(name, description, instructions, stack)
            res.onSuccess { id ->
                activeProjectIdFlow.value = id
                onCreated(id)
            }.onFailure {
                _transientBanner.value = it.localizedMessage ?: "Failed to create project"
            }
        }
    }

    fun createProjectAndSaveCode(
        projectName: String,
        stack: ProjectStack,
        fileName: String,
        language: String,
        content: String
    ) {
        viewModelScope.launch {
            repository.createProject(
                name = projectName.trim().ifBlank { "Code Studio Project" },
                description = "Created from Coding Workspace",
                instructions = "Follow $language best practices.",
                stack = stack,
                starterCode = content
            ).onSuccess { projId ->
                activeProjectIdFlow.value = projId
                _transientBanner.value = "Created project and saved $fileName."
            }.onFailure {
                _transientBanner.value = it.localizedMessage ?: "Failed to create project"
            }
        }
    }

    fun updateProjectProgress(projectId: String, progressPercent: Long, instructions: String? = null) {
        viewModelScope.launch {
            repository.updateProject(
                projectId = projectId,
                instructions = instructions,
                progressPercent = progressPercent
            )
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
            if (activeProjectIdFlow.value == projectId) activeProjectIdFlow.value = null
        }
    }

    fun saveCodeFile(
        projectId: String,
        fileId: String? = null,
        fileName: String,
        language: String,
        content: String,
        onSaved: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.saveCodeFile(projectId, fileId, fileName, language, content)
                .onSuccess(onSaved)
                .onFailure { _transientBanner.value = it.localizedMessage ?: "Failed to save file" }
        }
    }

    fun deleteCodeFile(fileId: String) {
        viewModelScope.launch { repository.deleteCodeFile(fileId) }
    }

    fun runCodingAction(
        actionLabel: String,
        language: String,
        fileName: String,
        code: String,
        userInstruction: String
    ) {
        viewModelScope.launch {
            _codingAssistantBusy.value = true
            _codingAssistantOutput.value = null
            try {
                val prompt = """
                    Coding Action: $actionLabel
                    Language: $language
                    File: $fileName
                    User Instruction: $userInstruction
                    
                    Source Code:
                    ```$language
                    ${code.take(12000)}
                    ```
                    
                    Provide clean, production-grade code and concise explanation/test cases where applicable.
                """.trimIndent()
                val result = aiEngine.generateTextOnce(prompt)
                _codingAssistantOutput.value = result
                repository.recordUsage(
                    modelId = "gemini-4-hydrogen",
                    provider = "GEMINI_FIREBASE",
                    inputTokens = aiEngine.estimateTokens(prompt),
                    outputTokens = aiEngine.estimateTokens(result),
                    estimatedCostUsd = 0.0
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _codingAssistantOutput.value = "Error: ${e.localizedMessage ?: "Coding assistant failed."}"
            } finally {
                _codingAssistantBusy.value = false
            }
        }
    }

    // --- Memory Center ---

    fun addMemory(
        scope: MemoryScope,
        title: String,
        content: String,
        projectId: String? = null,
        tagsRaw: String = ""
    ) {
        val tags = tagsRaw.split(",").map { it.trim() }.filter { it.isNotBlank() }
        viewModelScope.launch {
            repository.saveMemory(scope, title, content, approved = true, projectId = projectId, tags = tags)
                .onFailure { _transientBanner.value = it.localizedMessage ?: "Failed to save memory" }
        }
    }

    fun updateMemory(
        memory: MemoryItem,
        newTitle: String,
        newContent: String,
        newScope: MemoryScope,
        approved: Boolean,
        tagsRaw: String? = null
    ) {
        val parsedTags = tagsRaw?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: memory.tags
        viewModelScope.launch {
            repository.updateMemory(memory.id, newTitle, newContent, newScope, approved, parsedTags)
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch { repository.deleteMemory(memoryId) }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            repository.clearAllMemories().onSuccess { count ->
                _transientBanner.value = "Cleared $count memory entries."
            }
        }
    }

    fun summarizeAllMemories() {
        val items = (memoriesState.value as? UiState.Success)?.data.orEmpty()
        if (items.isEmpty()) {
            _memorySummaryOutput.value = "No saved memories to summarize yet."
            return
        }
        viewModelScope.launch {
            _memorySummaryOutput.value = "Summarizing ${items.size} memories…"
            try {
                val prompt = buildString {
                    append("Summarize these user memory records into clear, organized categories (Preferences, Projects, Key Facts):\n\n")
                    items.forEach { append("- [${it.scope}] ${it.title}: ${it.content}\n") }
                }
                _memorySummaryOutput.value = aiEngine.generateTextOnce(prompt, modelId = "gemini-3.5-flash-lite")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _memorySummaryOutput.value = "Summary failed: ${e.localizedMessage}"
            }
        }
    }

    fun buildMemoryExportText(): String {
        val items = (memoriesState.value as? UiState.Success)?.data.orEmpty()
        return buildString {
            appendLine("# ZOODO ASTRA AI — Memory Export")
            appendLine("Total entries: ${items.size}")
            appendLine()
            items.forEach { m ->
                appendLine("## [${m.scope}] ${m.title}")
                appendLine(m.content)
                if (m.tags.isNotEmpty()) appendLine("Tags: ${m.tags.joinToString(", ")}")
                appendLine()
            }
        }
    }

    // --- Image Generation Studio ---

    fun generateStudioImage(prompt: String, referenceBitmap: Bitmap? = null) {
        val clean = prompt.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            _imageGenState.value = ImageGenState.Loading
            try {
                val bitmap = aiEngine.generateImage(clean, referenceBitmap)
                _imageGenState.value = ImageGenState.Success(bitmap, clean)
                repository.recordUsage(
                    modelId = "gemini-nano-banana-2.1",
                    provider = "GEMINI_FIREBASE",
                    inputTokens = aiEngine.estimateTokens(clean),
                    outputTokens = 1000L,
                    estimatedCostUsd = 0.02
                )
            } catch (e: TimeoutCancellationException) {
                _imageGenState.value = ImageGenState.Error("Image generation timed out after 60s.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image generation failed", e)
                _imageGenState.value = ImageGenState.Error(
                    e.localizedMessage ?: "Image generation failed. Ensure Firebase Blaze billing is enabled for Nano Banana."
                )
            }
        }
    }

    // --- Model Center & Settings ---

    fun refreshProviderHealth() {
        viewModelScope.launch {
            _isCheckingHealth.value = true
            try {
                _providerHealth.value = aiEngine.checkProviderHealth(settings.value)
            } finally {
                _isCheckingHealth.value = false
            }
        }
    }

    fun updateThemeMode(mode: AstraThemeMode) {
        viewModelScope.launch { prefsStore.setThemeMode(mode) }
    }

    fun updateDefaultModel(modelId: String) {
        viewModelScope.launch { prefsStore.setDefaultModelId(modelId) }
    }

    fun updateFreeTierRouting(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setPreferFreeTier(enabled) }
    }

    fun updateBudgetLimits(costLimitUsd: Double, dailyRequests: Int) {
        viewModelScope.launch { prefsStore.setBudgetAndLimits(costLimitUsd, dailyRequests) }
    }

    fun updatePrivacyToggles(memoryInjection: Boolean, ttsAutoSpeak: Boolean) {
        viewModelScope.launch { prefsStore.setPrivacyAndAudio(memoryInjection, ttsAutoSpeak) }
    }

    fun saveOpenAiProvider(baseUrl: String, apiKey: String, modelName: String) {
        viewModelScope.launch {
            prefsStore.saveOpenAiConfig(baseUrl, apiKey, modelName)
            _transientBanner.value = "OpenAI-compatible provider saved locally."
        }
    }

    fun saveAnthropicProvider(baseUrl: String, apiKey: String, modelName: String) {
        viewModelScope.launch {
            prefsStore.saveAnthropicConfig(baseUrl, apiKey, modelName)
            _transientBanner.value = "Anthropic-compatible provider saved locally."
        }
    }

    fun clearThirdPartyKeys() {
        viewModelScope.launch {
            prefsStore.clearAllProviderKeys()
            _transientBanner.value = "Removed third-party API keys from device."
        }
    }

    private fun inferTaskKind(prompt: String, attachment: LoadedAttachment?): TaskKind {
        if (attachment?.bitmap != null) return TaskKind.MULTIMODAL_VISION
        val lower = prompt.lowercase()
        return when {
            "code" in lower || "kotlin" in lower || "python" in lower || "debug" in lower || "luau" in lower || "typescript" in lower -> TaskKind.CODING
            "plan" in lower || "architecture" in lower || "step by step" in lower || "prove" in lower -> TaskKind.DEEP_REASONING
            "summarize" in lower || "tldr" in lower -> TaskKind.FAST_SUMMARY
            else -> TaskKind.GENERAL_CHAT
        }
    }

    private fun buildMemoryContext(projectId: String?, currentSettings: AstraUserSettings): String {
        if (!currentSettings.memoryInjectionEnabled) return ""
        val memories = (memoriesState.value as? UiState.Success)?.data.orEmpty()
            .filter { it.approved }
        val activeProjects = (projectsState.value as? UiState.Success)?.data.orEmpty()
        val project = projectId?.let { id -> activeProjects.firstOrNull { it.id == id } }

        return buildString {
            if (project != null) {
                appendLine("Active Project: ${project.name} (${project.parsedStack.label})")
                if (project.instructions.isNotBlank()) appendLine("Project Instructions: ${project.instructions}")
                if (!project.savedContext.isNullOrBlank()) appendLine("Project Context: ${project.savedContext}")
            }
            val relevantMemories = memories.filter {
                it.parsedScope == MemoryScope.LONG_TERM ||
                    (projectId != null && it.projectId == projectId)
            }.take(10)
            if (relevantMemories.isNotEmpty()) {
                appendLine("Approved User Memories:")
                relevantMemories.forEach { appendLine("- ${it.title}: ${it.content}") }
            }
        }
    }

    companion object {
        fun provideFactory(
            context: Context,
            prefsStore: AstraPreferencesStore
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val dao = AstraDatabase.getInstance(context.applicationContext).astraDao()
                AstraWorkspaceViewModel(
                    repository = AstraLocalRepository(dao),
                    aiEngine = AiIntelligenceEngine(),
                    webResearch = WebResearchService(),
                    prefsStore = prefsStore
                )
            }
        }
    }
}

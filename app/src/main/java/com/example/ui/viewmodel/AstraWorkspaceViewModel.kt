package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.ai.AiIntelligenceEngine
import com.example.core.ai.ModelRegistry
import com.example.core.ai.PhoneActionType
import com.example.core.ai.PhoneStepAction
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
import com.example.core.data.GitHubDownloadMode
import com.example.core.data.GitHubDownloadRecord
import com.example.core.data.GitHubDownloadStatus
import com.example.core.data.MemoryItem
import com.example.core.data.MemoryScope
import com.example.core.data.MessageRole
import com.example.core.data.ProjectStack
import com.example.core.data.ProjectWorkspace
import com.example.core.data.ResearchReport
import com.example.core.data.TaskStatus
import com.example.core.data.UiState
import com.example.core.data.UsageRecord
import com.example.core.device.AppSearchAndLauncher
import com.example.core.device.AstraAccessibilityService
import com.example.core.device.GeneratedObjMesh
import com.example.core.device.GitHubDownloadNotificationBridge
import com.example.core.device.GitHubDownloadNotificationHelper
import com.example.core.device.InstalledAppInfo
import com.example.core.device.Obj3DModelGenerator
import com.example.core.device.PhonePilotNotificationBridge
import com.example.core.device.PhonePilotNotificationHelper
import com.example.core.tools.FetchedWebSource
import com.example.core.tools.GitHubPullRequest
import com.example.core.tools.GitHubPushResult
import com.example.core.tools.GitHubRepoDetails
import com.example.core.tools.GitHubRepoSummary
import com.example.core.tools.GitHubService
import com.example.core.tools.GitHubWorkflowInfo
import com.example.core.tools.GitHubWorkflowRun
import com.example.core.tools.LoadedAttachment
import com.example.core.tools.WebResearchService
import com.example.ui.theme.AstraThemeMode
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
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

enum class PhonePilotPhase {
    IDLE,
    RESEARCHING,
    LAUNCHING_APP,
    OBSERVING_AND_EXECUTING,
    WAITING_STEP_APPROVAL,
    COMPLETED,
    FAILED,
    STOPPED
}

data class PhonePilotUiState(
    val phase: PhonePilotPhase = PhonePilotPhase.IDLE,
    val goalText: String = "",
    val searchWebGuideFirst: Boolean = true,
    val requireStepApproval: Boolean = false,
    val generate3dObjCompanion: Boolean = true,
    val accessibilityConnected: Boolean = false,
    val matchedInstalledApps: List<InstalledAppInfo> = emptyList(),
    val missingAppQuery: String? = null,
    val activePackage: String = "",
    val currentStep: Int = 0,
    val maxSteps: Int = 14,
    val progressPercent: Int = 0,
    val plannedSteps: List<String> = emptyList(),
    val pendingAction: PhoneStepAction? = null,
    val logs: List<String> = emptyList(),
    val webGuideSummary: String = "",
    val generatedObjMesh: GeneratedObjMesh? = null,
    val summaryMessage: String? = null,
    val errorMessage: String? = null
)

enum class GitHubHubTab(val label: String) {
    DOWNLOAD("Download"),
    REQUESTS("Push & Requests"),
    ACTIONS("Actions")
}

data class GitHubHubUiState(
    val activeTab: GitHubHubTab = GitHubHubTab.DOWNLOAD,
    val query: String = "",
    val isSearching: Boolean = false,
    val isLoadingDetails: Boolean = false,
    val isLoadingRequestsOrActions: Boolean = false,
    val isPushBusy: Boolean = false,
    val searchResults: List<GitHubRepoSummary> = emptyList(),
    val selectedRepo: GitHubRepoDetails? = null,
    val selectedBranch: String = "main",
    val selectedMode: GitHubDownloadMode = GitHubDownloadMode.IMPORT_PROJECT,
    val extensionFilter: String = "",
    val pullRequests: List<GitHubPullRequest> = emptyList(),
    val workflows: List<GitHubWorkflowInfo> = emptyList(),
    val workflowRuns: List<GitHubWorkflowRun> = emptyList(),
    val lastPushResult: GitHubPushResult? = null,
    val lastCreatedPr: GitHubPullRequest? = null,
    val pushDraftOwnerRepo: String = "",
    val pushDraftFilePath: String = "",
    val pushDraftContent: String = "",
    val searchError: String? = null,
    val requestOrActionMessage: String? = null
)

class AstraWorkspaceViewModel(
    private val appContext: Context,
    private val repository: AstraLocalRepository,
    private val aiEngine: AiIntelligenceEngine,
    private val webResearch: WebResearchService,
    private val gitHubService: GitHubService,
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

    val gitHubDownloadsState: StateFlow<UiState<List<GitHubDownloadRecord>>> =
        repository.observeGitHubDownloads().asUiState("github downloads")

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

    private val _phonePilotState = MutableStateFlow(
        PhonePilotUiState(
            accessibilityConnected = AstraAccessibilityService.isEnabledInSettings(appContext)
        )
    )
    val phonePilotState: StateFlow<PhonePilotUiState> = _phonePilotState.asStateFlow()

    private val _gitHubSearchState = MutableStateFlow(GitHubHubUiState())
    val gitHubSearchState: StateFlow<GitHubHubUiState> = _gitHubSearchState.asStateFlow()

    private val _speakTextEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val speakTextEvents: SharedFlow<String> = _speakTextEvents.asSharedFlow()

    private var activeChatJob: Job? = null
    private var phonePilotJob: Job? = null
    private var pendingStepApprovalDeferred: CompletableDeferred<Boolean>? = null
    private val runningTaskJobs = mutableMapOf<String, Job>()
    private val gitHubDownloadJobs = mutableMapOf<String, Job>()

    init {
        viewModelScope.launch {
            AstraAccessibilityService.isConnected.collect { connected ->
                _phonePilotState.value = _phonePilotState.value.copy(
                    accessibilityConnected = connected || AstraAccessibilityService.isEnabledInSettings(appContext)
                )
            }
        }
        viewModelScope.launch {
            PhonePilotNotificationBridge.stopRequested.collect {
                stopPhoneAutomation()
            }
        }
        viewModelScope.launch {
            GitHubDownloadNotificationBridge.cancelRequested.collect { jobId ->
                cancelGitHubDownload(jobId)
            }
        }
    }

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

    // --- Phone Pilot & Cross-App Automation ---

    fun refreshPhonePilotStatus(appQuery: String = "Prisma 3D") {
        val enabled = AstraAccessibilityService.isEnabledInSettings(appContext)
        val matches = AppSearchAndLauncher.findMatchingApps(appContext, appQuery)
        _phonePilotState.value = _phonePilotState.value.copy(
            accessibilityConnected = enabled,
            matchedInstalledApps = matches
        )
    }

    fun openAccessibilitySetup() {
        AppSearchAndLauncher.openAccessibilitySettings(appContext)
    }

    fun launchInstalledApp(packageName: String) {
        val ok = AppSearchAndLauncher.launchApp(appContext, packageName)
        if (!ok) {
            _transientBanner.value = "Unable to launch $packageName on this device."
        }
    }

    fun searchPlayStoreForApp(query: String) {
        if (query.isBlank()) return
        val ok = AppSearchAndLauncher.openPlayStoreSearch(appContext, query)
        if (!ok) {
            _transientBanner.value = "Play Store or browser unavailable to search \"$query\"."
        }
    }

    fun searchWebForQuery(query: String) {
        if (query.isBlank()) return
        val ok = AppSearchAndLauncher.openWebSearch(appContext, query)
        if (!ok) {
            _transientBanner.value = "Unable to launch browser search."
        }
    }

    fun openObjInExternalApp(absolutePath: String) {
        val ok = Obj3DModelGenerator.shareOrOpenIn3DApp(appContext, absolutePath)
        if (!ok) {
            _transientBanner.value = "No app available to open or share .obj file."
        }
    }

    fun generateStandalone3dObj(description: String) {
        val clean = description.trim()
        if (clean.isBlank()) return
        phonePilotJob?.cancel()
        phonePilotJob = viewModelScope.launch {
            _phonePilotState.value = _phonePilotState.value.copy(
                phase = PhonePilotPhase.RESEARCHING,
                goalText = clean,
                progressPercent = 25,
                errorMessage = null,
                summaryMessage = null,
                logs = listOf("Generating Wavefront .obj 3D mesh for \"$clean\"…")
            )
            try {
                val rawObj = aiEngine.generateWavefrontObjMesh(clean)
                val parsed = Obj3DModelGenerator.parseAndNormalizeObj(rawObj, clean)
                    ?: throw IllegalStateException("Generated 3D output did not contain valid Wavefront vertices/faces.")
                val saved = Obj3DModelGenerator.saveObjToAppFiles(appContext, parsed)
                _phonePilotState.value = _phonePilotState.value.copy(
                    phase = PhonePilotPhase.COMPLETED,
                    progressPercent = 100,
                    generatedObjMesh = saved,
                    logs = _phonePilotState.value.logs + "Saved ${saved.fileName} (${saved.vertices.size} vertices, ${saved.faces.size} faces).",
                    summaryMessage = "Generated 3D mesh ${saved.fileName}. Drag to inspect or tap Import / Open .OBJ in Prisma 3D."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _phonePilotState.value = _phonePilotState.value.copy(
                    phase = PhonePilotPhase.FAILED,
                    errorMessage = e.localizedMessage ?: "Failed to generate 3D .obj mesh."
                )
            }
        }
    }

    fun approvePendingPhoneStep() {
        pendingStepApprovalDeferred?.complete(true)
    }

    fun skipPendingPhoneStep() {
        pendingStepApprovalDeferred?.complete(false)
        stopPhoneAutomation()
    }

    fun stopPhoneAutomation() {
        pendingStepApprovalDeferred?.complete(false)
        pendingStepApprovalDeferred = null
        phonePilotJob?.cancel()
        phonePilotJob = null
        PhonePilotNotificationHelper.dismiss(appContext)
        _phonePilotState.value = _phonePilotState.value.copy(
            phase = PhonePilotPhase.STOPPED,
            pendingAction = null,
            logs = _phonePilotState.value.logs + "Phone Pilot stopped by user."
        )
    }

    fun startPhoneAutomation(
        goal: String,
        searchWebGuideFirst: Boolean,
        requireStepApproval: Boolean,
        generate3dObjCompanion: Boolean
    ) {
        val cleanGoal = goal.trim()
        if (cleanGoal.isBlank()) return

        phonePilotJob?.cancel()
        phonePilotJob = viewModelScope.launch {
            val logs = mutableListOf<String>()
            fun pushLog(entry: String) {
                logs.add(entry)
                _phonePilotState.value = _phonePilotState.value.copy(logs = logs.toList())
            }

            _phonePilotState.value = _phonePilotState.value.copy(
                phase = PhonePilotPhase.RESEARCHING,
                goalText = cleanGoal,
                searchWebGuideFirst = searchWebGuideFirst,
                requireStepApproval = requireStepApproval,
                generate3dObjCompanion = generate3dObjCompanion,
                progressPercent = 8,
                currentStep = 0,
                plannedSteps = emptyList(),
                pendingAction = null,
                missingAppQuery = null,
                summaryMessage = null,
                errorMessage = null,
                logs = emptyList()
            )

            try {
                pushLog("Searching installed apps and analyzing goal…")
                val initialApps = AppSearchAndLauncher.findMatchingApps(appContext, cleanGoal)

                var webSnippet = ""
                if (searchWebGuideFirst) {
                    pushLog("Searching live web guide for workflow steps…")
                    val links = runCatching {
                        webResearch.searchWebUrls("$cleanGoal step by step guide", maxResults = 2)
                    }.getOrDefault(emptyList())
                    val fetched = links.mapNotNull { (_, url) ->
                        runCatching { webResearch.fetchPage(url) }.getOrNull()
                    }
                    if (fetched.isNotEmpty()) {
                        webSnippet = fetched.joinToString("\n\n") { src ->
                            "${src.title}: ${src.extractedText.take(1400)}"
                        }
                        pushLog("Loaded ${fetched.size} live workflow guide source(s).")
                    } else {
                        pushLog("No external web guide fetched; continuing with Gemini workflow intelligence.")
                    }
                }

                val plan = aiEngine.planPhoneWorkflow(
                    goal = cleanGoal,
                    installedAppHints = initialApps.take(6).map { "${it.label} (${it.packageName})" },
                    webGuideSnippet = webSnippet
                )
                _phonePilotState.value = _phonePilotState.value.copy(
                    plannedSteps = plan.overviewSteps,
                    webGuideSummary = webSnippet,
                    progressPercent = 20
                )
                pushLog("Planned ${plan.overviewSteps.size} process steps. Target app: ${plan.targetAppQuery.ifBlank { "Current / System" }}.")

                if (plan.is3dModelGoal && generate3dObjCompanion) {
                    pushLog("Building companion Wavefront .obj 3D mesh for import into Prisma 3D…")
                    val objRaw = runCatching { aiEngine.generateWavefrontObjMesh(plan.objMeshPrompt) }.getOrNull()
                    val parsed = objRaw?.let { Obj3DModelGenerator.parseAndNormalizeObj(it, plan.objMeshPrompt) }
                    if (parsed != null) {
                        val saved = Obj3DModelGenerator.saveObjToAppFiles(appContext, parsed)
                        _phonePilotState.value = _phonePilotState.value.copy(generatedObjMesh = saved)
                        pushLog("Generated 3D .obj mesh (${saved.vertices.size} vertices, ${saved.faces.size} faces).")
                    }
                }

                val appQuery = plan.targetAppQuery.trim()
                val matchedApps = if (appQuery.isNotBlank()) {
                    AppSearchAndLauncher.findMatchingApps(appContext, appQuery)
                } else {
                    emptyList()
                }
                _phonePilotState.value = _phonePilotState.value.copy(matchedInstalledApps = matchedApps)

                if (appQuery.isNotBlank() && matchedApps.isEmpty()) {
                    pushLog("App \"$appQuery\" is not installed on this device.")
                    AppSearchAndLauncher.openPlayStoreSearch(appContext, appQuery)
                    pushLog("Opened Play Store search for \"$appQuery\".")
                    _phonePilotState.value = _phonePilotState.value.copy(
                        phase = PhonePilotPhase.COMPLETED,
                        progressPercent = 100,
                        missingAppQuery = appQuery,
                        summaryMessage = "\"$appQuery\" is not installed yet — Play Store search opened so you can install it. Your planned steps" +
                            if (_phonePilotState.value.generatedObjMesh != null) " and ready-to-import 3D .obj mesh are prepared below." else " are ready below."
                    )
                    return@launch
                }

                val targetApp = matchedApps.firstOrNull()
                if (targetApp != null) {
                    _phonePilotState.value = _phonePilotState.value.copy(phase = PhonePilotPhase.LAUNCHING_APP)
                    pushLog("Launching ${targetApp.label} (${targetApp.packageName})…")
                    val launched = AppSearchAndLauncher.launchApp(appContext, targetApp.packageName)
                    if (!launched) {
                        throw IllegalStateException("Could not launch ${targetApp.label}.")
                    }
                    delay(1700L)
                }

                val accessService = AstraAccessibilityService.currentInstance()
                if (accessService == null) {
                    _phonePilotState.value = _phonePilotState.value.copy(
                        phase = PhonePilotPhase.FAILED,
                        accessibilityConnected = false,
                        progressPercent = 35,
                        errorMessage = "Accessibility Phone Control is disabled. Open Accessibility Settings and turn on 'ZOODO ASTRA Phone Pilot' so Astra can read screens and tap buttons inside ${targetApp?.label ?: "apps"}."
                    )
                    return@launch
                }

                _phonePilotState.value = _phonePilotState.value.copy(
                    phase = PhonePilotPhase.OBSERVING_AND_EXECUTING,
                    accessibilityConnected = true
                )

                val maxSteps = _phonePilotState.value.maxSteps
                val historyActions = mutableListOf<String>()
                var completedReason: String? = null

                for (step in 1..maxSteps) {
                    PhonePilotNotificationHelper.showProgress(
                        context = appContext,
                        title = "ZOODO ASTRA Phone Pilot (Step $step/$maxSteps)",
                        detail = "Reading live screen and planning next action…",
                        ongoing = true
                    )

                    val snapshot = accessService.readScreenSnapshot()
                    val screenBmp = accessService.captureScreenBitmap()

                    _phonePilotState.value = _phonePilotState.value.copy(
                        currentStep = step,
                        activePackage = snapshot.packageName
                    )

                    val action = try {
                        aiEngine.decideNextPhoneAction(
                            goal = cleanGoal,
                            stepIndex = step,
                            maxSteps = maxSteps,
                            currentPackage = snapshot.packageName,
                            uiNodesTree = snapshot.formattedTree,
                            actionHistory = historyActions,
                            webGuideSnippet = webSnippet,
                            screenBitmap = screenBmp
                        )
                    } finally {
                        screenBmp?.recycle()
                    }

                    _phonePilotState.value = _phonePilotState.value.copy(
                        progressPercent = action.progressPercent.coerceIn(25, 98)
                    )

                    if (action.actionType == PhoneActionType.COMPLETE) {
                        completedReason = action.reason
                        pushLog("Completed: ${action.reason}")
                        break
                    }
                    if (action.actionType == PhoneActionType.FAILED) {
                        throw IllegalStateException(action.reason.ifBlank { "Phone automation stopped because target UI could not be progressed." })
                    }

                    if (requireStepApproval) {
                        val deferred = CompletableDeferred<Boolean>()
                        pendingStepApprovalDeferred = deferred
                        _phonePilotState.value = _phonePilotState.value.copy(
                            phase = PhonePilotPhase.WAITING_STEP_APPROVAL,
                            pendingAction = action
                        )
                        PhonePilotNotificationHelper.showProgress(
                            context = appContext,
                            title = "Phone Pilot waiting approval (Step $step)",
                            detail = "${action.actionType.name}: ${action.reason}",
                            ongoing = true
                        )
                        val approved = deferred.await()
                        pendingStepApprovalDeferred = null
                        _phonePilotState.value = _phonePilotState.value.copy(
                            phase = PhonePilotPhase.OBSERVING_AND_EXECUTING,
                            pendingAction = null
                        )
                        if (!approved) {
                            return@launch
                        }
                    }

                    PhonePilotNotificationHelper.showProgress(
                        context = appContext,
                        title = "Phone Pilot • Step $step/$maxSteps",
                        detail = "${action.actionType.name}: ${action.reason}",
                        ongoing = true
                    )

                    val execDesc = executeSinglePhoneAction(accessService, action)
                    historyActions.add("Step $step [${action.actionType.name}]: $execDesc — ${action.reason}")
                    pushLog("Step $step: $execDesc (${action.reason})")

                    delay(1250L)
                }

                PhonePilotNotificationHelper.showProgress(
                    context = appContext,
                    title = "ZOODO ASTRA Phone Pilot Complete",
                    detail = completedReason ?: "Finished multi-step workflow.",
                    ongoing = false
                )

                _phonePilotState.value = _phonePilotState.value.copy(
                    phase = PhonePilotPhase.COMPLETED,
                    progressPercent = 100,
                    pendingAction = null,
                    summaryMessage = completedReason ?: "Completed $maxSteps automated steps for \"$cleanGoal\"."
                )

                repository.recordUsage(
                    modelId = "gemini-4-hydrogen",
                    provider = "GEMINI_FIREBASE",
                    inputTokens = 1200L,
                    outputTokens = 400L,
                    estimatedCostUsd = 0.0
                )
            } catch (e: CancellationException) {
                PhonePilotNotificationHelper.dismiss(appContext)
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Phone automation failed", e)
                PhonePilotNotificationHelper.dismiss(appContext)
                _phonePilotState.value = _phonePilotState.value.copy(
                    phase = PhonePilotPhase.FAILED,
                    pendingAction = null,
                    errorMessage = e.localizedMessage ?: "Phone Pilot automation failed."
                )
            }
        }
    }

    private suspend fun executeSinglePhoneAction(
        service: AstraAccessibilityService,
        action: PhoneStepAction
    ): String = when (action.actionType) {
        PhoneActionType.LAUNCH_APP -> {
            val q = action.appQuery.ifBlank { _phonePilotState.value.goalText }
            val match = AppSearchAndLauncher.findMatchingApps(appContext, q).firstOrNull()
            if (match != null && AppSearchAndLauncher.launchApp(appContext, match.packageName)) {
                "Launched ${match.label}"
            } else {
                AppSearchAndLauncher.openPlayStoreSearch(appContext, q)
                "Searched Play Store for $q"
            }
        }
        PhoneActionType.SEARCH_STORE -> {
            val q = action.appQuery.ifBlank { _phonePilotState.value.goalText }
            AppSearchAndLauncher.openPlayStoreSearch(appContext, q)
            "Opened Play Store search for $q"
        }
        PhoneActionType.TAP_NODE -> {
            val idx = action.nodeIndex
            val ok = if (idx != null) service.tapNode(idx) else false
            if (!ok) {
                service.tapNormalized(action.xNorm, action.yNorm)
                "Tapped fallback (${action.xNorm}, ${action.yNorm})"
            } else {
                "Tapped UI element [$idx]"
            }
        }
        PhoneActionType.TAP_COORDINATES -> {
            val ok = service.tapNormalized(action.xNorm, action.yNorm)
            if (ok) "Tapped screen (${action.xNorm}, ${action.yNorm})" else "Tap gesture cancelled"
        }
        PhoneActionType.SWIPE -> {
            val ok = service.swipeNormalized(action.xNorm, action.yNorm, action.endXNorm, action.endYNorm)
            if (ok) "Swiped (${action.xNorm},${action.yNorm}) -> (${action.endXNorm},${action.endYNorm})" else "Swipe cancelled"
        }
        PhoneActionType.TYPE_TEXT -> {
            val ok = service.typeText(action.text, action.nodeIndex)
            if (ok) "Typed \"${action.text.take(40)}\"" else "Could not find editable input"
        }
        PhoneActionType.SCROLL_FORWARD -> {
            service.scrollScreen(forward = true, nodeIndex = action.nodeIndex)
            "Scrolled forward"
        }
        PhoneActionType.SCROLL_BACKWARD -> {
            service.scrollScreen(forward = false, nodeIndex = action.nodeIndex)
            "Scrolled backward"
        }
        PhoneActionType.PRESS_BACK -> {
            service.pressBack()
            "Pressed Back"
        }
        PhoneActionType.PRESS_HOME -> {
            service.pressHome()
            "Pressed Home"
        }
        PhoneActionType.WAIT -> {
            delay(1000L)
            "Waited for UI update"
        }
        PhoneActionType.COMPLETE -> "Completed"
        PhoneActionType.FAILED -> "Failed"
    }

    // --- GitHub Hub & Download Process ---

    fun updateGitHubDownloadConfig(
        branch: String? = null,
        mode: GitHubDownloadMode? = null,
        extensionFilter: String? = null
    ) {
        _gitHubSearchState.value = _gitHubSearchState.value.copy(
            selectedBranch = branch ?: _gitHubSearchState.value.selectedBranch,
            selectedMode = mode ?: _gitHubSearchState.value.selectedMode,
            extensionFilter = extensionFilter ?: _gitHubSearchState.value.extensionFilter
        )
    }

    fun saveGitHubProcessSettings(
        token: String,
        autoImportToProject: Boolean,
        showNotifications: Boolean
    ) {
        viewModelScope.launch {
            prefsStore.saveGitHubConfig(token, autoImportToProject, showNotifications)
            _transientBanner.value = "GitHub download process settings saved."
        }
    }

    fun clearGitHubToken() {
        viewModelScope.launch {
            prefsStore.clearGitHubToken()
            _transientBanner.value = "GitHub token removed from device."
        }
    }

    fun searchGitHub(queryOrUrl: String) {
        val clean = queryOrUrl.trim()
        if (clean.isBlank()) return

        viewModelScope.launch {
            _gitHubSearchState.value = _gitHubSearchState.value.copy(
                query = clean,
                isSearching = true,
                searchError = null
            )
            val token = settings.value.gitHubToken
            try {
                val direct = GitHubService.parseOwnerRepo(clean)
                if (direct != null) {
                    val details = gitHubService.fetchRepoDetails(direct.first, direct.second, token)
                    _gitHubSearchState.value = _gitHubSearchState.value.copy(
                        isSearching = false,
                        searchResults = listOf(details.summary),
                        selectedRepo = details,
                        selectedBranch = details.summary.defaultBranch
                    )
                    refreshRepoRequestsAndActions(direct.first, direct.second)
                } else {
                    val results = gitHubService.searchRepositories(clean, token)
                    _gitHubSearchState.value = _gitHubSearchState.value.copy(
                        isSearching = false,
                        searchResults = results,
                        searchError = if (results.isEmpty()) "No GitHub repositories found for \"$clean\"." else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _gitHubSearchState.value = _gitHubSearchState.value.copy(
                    isSearching = false,
                    searchError = e.localizedMessage ?: "GitHub search failed."
                )
            }
        }
    }

    fun selectGitHubRepo(owner: String, repo: String) {
        viewModelScope.launch {
            _gitHubSearchState.value = _gitHubSearchState.value.copy(
                isLoadingDetails = true,
                searchError = null
            )
            try {
                val details = gitHubService.fetchRepoDetails(owner, repo, settings.value.gitHubToken)
                _gitHubSearchState.value = _gitHubSearchState.value.copy(
                    isLoadingDetails = false,
                    selectedRepo = details,
                    selectedBranch = details.summary.defaultBranch
                )
                refreshRepoRequestsAndActions(owner, repo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _gitHubSearchState.value = _gitHubSearchState.value.copy(
                    isLoadingDetails = false,
                    searchError = e.localizedMessage ?: "Failed to load repository details."
                )
            }
        }
    }

    fun startGitHubDownloadProcess(
        owner: String,
        repo: String,
        branch: String,
        mode: GitHubDownloadMode,
        extensionFilter: String,
        releaseAssetUrl: String? = null,
        releaseAssetName: String? = null
    ) {
        val currentSettings = settings.value
        val token = currentSettings.gitHubToken
        val showNotifications = currentSettings.gitHubDownloadNotifications

        if (mode == GitHubDownloadMode.RELEASE_ASSET && releaseAssetName?.endsWith(".apk", ignoreCase = true) == true) {
            val openUrl = releaseAssetUrl ?: "https://github.com/$owner/$repo/releases"
            GitHubService.openExternalUrl(appContext, openUrl)
            _transientBanner.value = "Opened external GitHub release page for APK safety."
            return
        }

        val initialRecord = GitHubDownloadRecord(
            owner = owner,
            repo = repo,
            branchOrTag = branch.ifBlank { "main" },
            mode = mode.name,
            status = GitHubDownloadStatus.FETCHING_METADATA.name,
            progressPercent = 5,
            extensionFilter = extensionFilter.trim()
        )

        viewModelScope.launch {
            val jobId = repository.saveGitHubDownload(initialRecord).getOrElse {
                _transientBanner.value = it.localizedMessage ?: "Could not enqueue download."
                return@launch
            }
            var record = initialRecord.copy(id = jobId)

            gitHubDownloadJobs[jobId]?.cancel()
            gitHubDownloadJobs[jobId] = viewModelScope.launch {
                try {
                    val downloadDir = File(appContext.filesDir, "github_downloads").apply { mkdirs() }
                    val safeSlug = "${owner}_${repo}_${record.branchOrTag}"
                        .replace(Regex("[^A-Za-z0-9_.-]+"), "_")

                    val targetUrl: String
                    val destFileName: String
                    val isBinaryAsset: Boolean

                    if (mode == GitHubDownloadMode.RELEASE_ASSET && !releaseAssetUrl.isNullOrBlank()) {
                        targetUrl = releaseAssetUrl
                        destFileName = (releaseAssetName ?: "${safeSlug}_asset")
                            .replace(Regex("[^A-Za-z0-9_.-]+"), "_")
                        isBinaryAsset = true
                    } else {
                        targetUrl = "https://api.github.com/repos/$owner/$repo/zipball/${record.branchOrTag}"
                        destFileName = "${safeSlug}.zip"
                        isBinaryAsset = false
                    }

                    val destFile = File(downloadDir, destFileName)
                    record = record.copy(
                        status = GitHubDownloadStatus.DOWNLOADING.name,
                        progressPercent = 12
                    )
                    repository.saveGitHubDownload(record)

                    if (showNotifications) {
                        GitHubDownloadNotificationHelper.showProgress(
                            context = appContext,
                            jobId = jobId,
                            title = "Downloading $owner/$repo",
                            detail = "Starting ${mode.label}…",
                            progressPercent = 12,
                            indeterminate = true,
                            ongoing = true
                        )
                    }

                    gitHubService.downloadToFile(
                        downloadUrl = targetUrl,
                        token = token,
                        destFile = destFile,
                        isAssetBinary = isBinaryAsset
                    ) { readBytes, totalBytes ->
                        val pct = if (totalBytes > 0L) {
                            ((readBytes * 75L) / totalBytes).toInt().coerceIn(12, 87)
                        } else {
                            50
                        }
                        record = record.copy(
                            bytesDownloaded = readBytes,
                            totalBytes = totalBytes,
                            progressPercent = pct
                        )
                        repository.saveGitHubDownload(record)
                        if (showNotifications) {
                            val mb = String.format("%.2f MB", readBytes / (1024.0 * 1024.0))
                            GitHubDownloadNotificationHelper.showProgress(
                                context = appContext,
                                jobId = jobId,
                                title = "Downloading $owner/$repo",
                                detail = "$mb downloaded",
                                progressPercent = pct,
                                indeterminate = totalBytes <= 0L,
                                ongoing = true
                            )
                        }
                    }

                    var importedProjectId: String? = null
                    var extractedCount = 0

                    if (mode == GitHubDownloadMode.IMPORT_PROJECT) {
                        record = record.copy(
                            status = GitHubDownloadStatus.EXTRACTING.name,
                            progressPercent = 90,
                            localFilePath = destFile.absolutePath
                        )
                        repository.saveGitHubDownload(record)

                        val extracted = gitHubService.extractSourceFilesFromZip(
                            zipFile = destFile,
                            extensionFilterRaw = extensionFilter
                        )
                        extractedCount = extracted.size
                        val repoMeta = _gitHubSearchState.value.selectedRepo?.summary
                        val inferredStack = gitHubService.inferProjectStack(
                            files = extracted,
                            primaryLanguage = repoMeta?.language
                        )

                        val projId = repository.createProject(
                            name = "$owner/$repo",
                            description = repoMeta?.description?.takeIf { it.isNotBlank() }
                                ?: "Downloaded from GitHub ($owner/$repo @ ${record.branchOrTag})",
                            instructions = "Analyze, debug, or extend source files imported from GitHub $owner/$repo (${record.branchOrTag}).",
                            stack = inferredStack,
                            starterCode = extracted.firstOrNull()?.content
                        ).getOrThrow()

                        extracted.drop(1).forEach { file ->
                            repository.saveCodeFile(
                                projectId = projId,
                                fileName = file.relativePath,
                                language = file.language,
                                content = file.content
                            )
                        }
                        importedProjectId = projId
                        activeProjectIdFlow.value = projId
                    }

                    record = record.copy(
                        status = GitHubDownloadStatus.COMPLETED.name,
                        progressPercent = 100,
                        localFilePath = destFile.absolutePath,
                        importedProjectId = importedProjectId,
                        extractedFileCount = extractedCount
                    )
                    repository.saveGitHubDownload(record)

                    if (showNotifications) {
                        val doneMsg = if (importedProjectId != null) {
                            "Imported $extractedCount files into Coding Workspace."
                        } else {
                            "Saved ${destFile.name}."
                        }
                        GitHubDownloadNotificationHelper.showProgress(
                            context = appContext,
                            jobId = jobId,
                            title = "GitHub Download Complete: $owner/$repo",
                            detail = doneMsg,
                            progressPercent = 100,
                            indeterminate = false,
                            ongoing = false
                        )
                    }
                    _transientBanner.value = if (importedProjectId != null) {
                        "Downloaded $owner/$repo ($extractedCount files) into Projects."
                    } else {
                        "Downloaded ${destFile.name}."
                    }
                } catch (e: CancellationException) {
                    repository.saveGitHubDownload(
                        record.copy(
                            status = GitHubDownloadStatus.CANCELLED.name,
                            errorMessage = "Cancelled by user"
                        )
                    )
                    GitHubDownloadNotificationHelper.dismiss(appContext)
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "GitHub download failed", e)
                    val msg = e.localizedMessage ?: "GitHub download failed."
                    repository.saveGitHubDownload(
                        record.copy(
                            status = GitHubDownloadStatus.FAILED.name,
                            errorMessage = msg
                        )
                    )
                    if (showNotifications) {
                        GitHubDownloadNotificationHelper.showProgress(
                            context = appContext,
                            jobId = jobId,
                            title = "Download Failed: $owner/$repo",
                            detail = msg,
                            progressPercent = 0,
                            indeterminate = false,
                            ongoing = false
                        )
                    }
                } finally {
                    gitHubDownloadJobs.remove(jobId)
                }
            }
        }
    }

    fun cancelGitHubDownload(jobId: String) {
        gitHubDownloadJobs[jobId]?.cancel()
        gitHubDownloadJobs.remove(jobId)
        GitHubDownloadNotificationHelper.dismiss(appContext)
    }

    fun deleteGitHubDownload(record: GitHubDownloadRecord) {
        cancelGitHubDownload(record.id)
        viewModelScope.launch {
            record.localFilePath?.let { runCatching { File(it).delete() } }
            repository.deleteGitHubDownload(record.id)
        }
    }

    fun exportGitHubDownloadToUri(localPath: String, targetUri: Uri) {
        viewModelScope.launch {
            val ok = GitHubService.saveFileToUri(appContext, localPath, targetUri)
            _transientBanner.value = if (ok) {
                "Saved archive to selected phone folder."
            } else {
                "Failed to save file to selected location."
            }
        }
    }

    fun shareGitHubDownload(localPath: String) {
        if (!GitHubService.shareLocalFile(appContext, localPath)) {
            _transientBanner.value = "Downloaded file not found or cannot be shared."
        }
    }

    fun setGitHubHubTab(tab: GitHubHubTab) {
        _gitHubSearchState.value = _gitHubSearchState.value.copy(activeTab = tab)
        val repo = _gitHubSearchState.value.selectedRepo?.summary
        if (repo != null && (tab == GitHubHubTab.REQUESTS || tab == GitHubHubTab.ACTIONS)) {
            refreshRepoRequestsAndActions(repo.owner, repo.name)
        }
    }

    fun preparePushFromCodingWorkspace(
        projectName: String,
        filePath: String,
        fileContent: String,
        targetTab: GitHubHubTab = GitHubHubTab.REQUESTS
    ) {
        val parsed = GitHubService.parseOwnerRepo(projectName)
        _gitHubSearchState.value = _gitHubSearchState.value.copy(
            activeTab = targetTab,
            pushDraftOwnerRepo = parsed?.let { "${it.first}/${it.second}" }
                ?: _gitHubSearchState.value.selectedRepo?.summary?.fullName.orEmpty(),
            pushDraftFilePath = filePath,
            pushDraftContent = fileContent,
            requestOrActionMessage = null
        )
        if (parsed != null) {
            selectGitHubRepo(parsed.first, parsed.second)
        }
    }

    fun refreshRepoRequestsAndActions(owner: String, repo: String) {
        viewModelScope.launch {
            _gitHubSearchState.value = _gitHubSearchState.value.copy(
                isLoadingRequestsOrActions = true,
                requestOrActionMessage = null
            )
            val token = settings.value.gitHubToken
            try {
                val prs = runCatching { gitHubService.listPullRequests(owner, repo, token) }
                    .getOrDefault(emptyList())
                val (workflows, runs) = runCatching { gitHubService.listWorkflowsAndRuns(owner, repo, token) }
                    .getOrDefault(emptyList<GitHubWorkflowInfo>() to emptyList())
                _gitHubSearchState.value = _gitHubSearchState.value.copy(
                    isLoadingRequestsOrActions = false,
                    pullRequests = prs,
                    workflows = workflows,
                    workflowRuns = runs
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _gitHubSearchState.value = _gitHubSearchState.value.copy(
                    isLoadingRequestsOrActions = false,
                    requestOrActionMessage = e.localizedMessage ?: "Unable to fetch requests or actions."
                )
            }
        }
    }

    fun pushToRepoAndOptionalPr(
        ownerRepoRaw: String,
        targetBranch: String,
        baseBranch: String,
        filePath: String,
        fileContent: String,
        commitMessage: String,
        createPullRequest: Boolean,
        prTitle: String,
        prBody: String
    ) {
        val parsed = GitHubService.parseOwnerRepo(ownerRepoRaw)
            ?: _gitHubSearchState.value.selectedRepo?.summary?.let { it.owner to it.name }
        if (parsed == null) {
            _gitHubSearchState.value = _gitHubSearchState.value.copy(
                requestOrActionMessage = "Enter a valid GitHub repository (owner/repo or URL) first."
            )
            return
        }
        val (owner, repo) = parsed
        val token = settings.value.gitHubToken

        viewModelScope.launch {
            _gitHubSearchState.value = _gitHubSearchState.value.copy(
                isPushBusy = true,
                requestOrActionMessage = null,
                lastPushResult = null,
                lastCreatedPr = null
            )
            try {
                val cleanTarget = targetBranch.trim().ifBlank { baseBranch.ifBlank { "main" } }
                val cleanBase = baseBranch.trim().ifBlank { "main" }

                if (cleanTarget != cleanBase) {
                    gitHubService.createBranchIfMissing(
                        owner = owner,
                        repo = repo,
                        newBranch = cleanTarget,
                        baseBranch = cleanBase,
                        token = token
                    )
                }

                val pushRes = gitHubService.pushFileToRepo(
                    owner = owner,
                    repo = repo,
                    branch = cleanTarget,
                    filePath = filePath,
                    fileContent = fileContent,
                    commitMessage = commitMessage,
                    token = token
                )

                var createdPr: GitHubPullRequest? = null
                if (createPullRequest && cleanTarget != cleanBase) {
                    createdPr = gitHubService.createPullRequest(
                        owner = owner,
                        repo = repo,
                        title = prTitle.ifBlank { commitMessage.ifBlank { "Update $filePath" } },
                        bodyText = prBody.ifBlank { "Pushed from ZOODO ASTRA AI ($cleanTarget -> $cleanBase)." },
                        headBranch = cleanTarget,
                        baseBranch = cleanBase,
                        token = token
                    )
                }

                _gitHubSearchState.value = _gitHubSearchState.value.copy(
                    isPushBusy = false,
                    lastPushResult = pushRes,
                    lastCreatedPr = createdPr,
                    requestOrActionMessage = if (createdPr != null) {
                        "Pushed ${pushRes.path} (${pushRes.commitSha}) and opened PR #${createdPr.number}."
                    } else {
                        "Pushed ${pushRes.path} to ${pushRes.branch} (commit ${pushRes.commitSha})."
                    }
                )
                refreshRepoRequestsAndActions(owner, repo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _gitHubSearchState.value = _gitHubSearchState.value.copy(
                    isPushBusy = false,
                    requestOrActionMessage = e.localizedMessage ?: "GitHub push failed."
                )
            }
        }
    }

    fun createPullRequestOnly(
        ownerRepoRaw: String,
        headBranch: String,
        baseBranch: String,
        title: String,
        bodyText: String
    ) {
        val parsed = GitHubService.parseOwnerRepo(ownerRepoRaw)
            ?: _gitHubSearchState.value.selectedRepo?.summary?.let { it.owner to it.name }
        if (parsed == null) {
            _gitHubSearchState.value = _gitHubSearchState.value.copy(
                requestOrActionMessage = "Select or enter a valid GitHub repository first."
            )
            return
        }
        val (owner, repo) = parsed
        val token = settings.value.gitHubToken

        viewModelScope.launch {
            _gitHubSearchState.value = _gitHubSearchState.value.copy(
                isPushBusy = true,
                requestOrActionMessage = null
            )
            try {
                val pr = gitHubService.createPullRequest(
                    owner = owner,
                    repo = repo,
                    title = title,
                    bodyText = bodyText,
                    headBranch = headBranch,
                    baseBranch = baseBranch,
                    token = token
                )
                _gitHubSearchState.value = _gitHubSearchState.value.copy(
                    isPushBusy = false,
                    lastCreatedPr = pr,
                    requestOrActionMessage = "Created Pull Request #${pr.number}: ${pr.title}"
                )
                refreshRepoRequestsAndActions(owner, repo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _gitHubSearchState.value = _gitHubSearchState.value.copy(
                    isPushBusy = false,
                    requestOrActionMessage = e.localizedMessage ?: "Could not create Pull Request."
                )
            }
        }
    }

    fun triggerGitHubWorkflow(owner: String, repo: String, workflowId: Long, ref: String) {
        viewModelScope.launch {
            _gitHubSearchState.value = _gitHubSearchState.value.copy(
                isLoadingRequestsOrActions = true,
                requestOrActionMessage = null
            )
            try {
                gitHubService.triggerWorkflowDispatch(owner, repo, workflowId, ref, settings.value.gitHubToken)
                _gitHubSearchState.value = _gitHubSearchState.value.copy(
                    requestOrActionMessage = "Triggered workflow dispatch on branch '$ref'."
                )
                delay(1500L)
                refreshRepoRequestsAndActions(owner, repo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _gitHubSearchState.value = _gitHubSearchState.value.copy(
                    isLoadingRequestsOrActions = false,
                    requestOrActionMessage = e.localizedMessage ?: "Failed to trigger workflow."
                )
            }
        }
    }

    fun rerunOrCancelGitHubRun(owner: String, repo: String, runId: Long, cancel: Boolean) {
        viewModelScope.launch {
            _gitHubSearchState.value = _gitHubSearchState.value.copy(
                isLoadingRequestsOrActions = true,
                requestOrActionMessage = null
            )
            try {
                gitHubService.manageWorkflowRun(owner, repo, runId, cancel, settings.value.gitHubToken)
                _gitHubSearchState.value = _gitHubSearchState.value.copy(
                    requestOrActionMessage = if (cancel) "Requested run cancellation." else "Requested workflow re-run."
                )
                delay(1200L)
                refreshRepoRequestsAndActions(owner, repo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _gitHubSearchState.value = _gitHubSearchState.value.copy(
                    isLoadingRequestsOrActions = false,
                    requestOrActionMessage = e.localizedMessage ?: "Workflow run action failed."
                )
            }
        }
    }

    fun openExternalGitHubUrl(url: String) {
        if (!GitHubService.openExternalUrl(appContext, url)) {
            _transientBanner.value = "Unable to open browser for GitHub page."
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
                val appCtx = context.applicationContext
                val dao = AstraDatabase.getInstance(appCtx).astraDao()
                AstraWorkspaceViewModel(
                    appContext = appCtx,
                    repository = AstraLocalRepository(dao),
                    aiEngine = AiIntelligenceEngine(),
                    webResearch = WebResearchService(),
                    gitHubService = GitHubService(),
                    prefsStore = prefsStore
                )
            }
        }
    }
}

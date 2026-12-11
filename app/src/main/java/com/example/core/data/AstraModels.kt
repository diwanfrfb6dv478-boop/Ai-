package com.example.core.data

inline fun <reified T : Enum<T>> safeEnum(raw: String?, default: T): T {
    if (raw.isNullOrBlank()) return default
    return enumValues<T>().firstOrNull { it.name == raw } ?: default
}

enum class MessageRole {
    USER,
    MODEL,
    SYSTEM
}

enum class ProjectStack(val label: String, val defaultLanguage: String, val defaultFileName: String) {
    ANDROID("Android (Kotlin)", "Kotlin", "MainViewModel.kt"),
    WEB("Web (TypeScript/HTML)", "TypeScript", "app.ts"),
    ROBLOX("Roblox (Luau)", "Luau", "GameController.luau"),
    GAME("Game (GDScript / C#)", "GDScript", "player_controller.gd"),
    PYTHON("Python AI / Scripts", "Python", "main.py"),
    GENERAL("General Workspace", "Markdown", "README.md")
}

enum class MemoryScope(val label: String) {
    SHORT_TERM("Short-Term"),
    LONG_TERM("Long-Term"),
    PROJECT("Project")
}

enum class AgentType(val title: String, val specialty: String) {
    ORCHESTRATOR("Central Orchestrator", "Decomposes goals, delegates to specialist agents, verifies outputs"),
    RESEARCH("Research Agent", "Live web research, source comparison, and cited synthesis"),
    CODING("Coding Agent", "Multi-language code generation, debugging, and test design"),
    PLANNING("Planning Agent", "Project planning, dependency mapping, and progress tracking"),
    DOCUMENT("Document Agent", "Document parsing, PDF analysis, and structured summarization"),
    ANALYSIS("Analysis Agent", "Data, image, screenshot, and technical diagnostics"),
    CREATIVE("Creative Agent", "Original concepts, narratives, UI copy, and design ideas"),
    REVIEW("Review Agent", "Constraint verification, contradiction checks, and QA sign-off"),
    PHONE_PILOT("Phone Pilot Agent", "Searches apps, reads live UI, and executes multi-step phone actions")
}

enum class TaskStatus(val label: String) {
    PENDING("PENDING"),
    PLANNING("PLANNING"),
    RUNNING("RUNNING"),
    WAITING_FOR_APPROVAL("WAITING FOR APPROVAL"),
    FAILED("FAILED"),
    COMPLETED("COMPLETED")
}

data class Conversation(
    val id: String = "",
    val title: String = "New Conversation",
    val modelId: String = "gemini-4-hydrogen",
    val projectId: String? = null,
    val lastMessagePreview: String? = null,
    val messageCount: Long = 0L,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class ChatMessage(
    val id: String = "",
    val conversationId: String = "",
    val role: String = MessageRole.USER.name,
    val content: String = "",
    val modelId: String? = null,
    val attachmentName: String? = null,
    val attachmentMime: String? = null,
    val pipelineSteps: List<String>? = null,
    val estimatedTokens: Long = 0L,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val parsedRole: MessageRole get() = safeEnum(role, MessageRole.USER)
}

data class ProjectWorkspace(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val instructions: String = "",
    val stack: String = ProjectStack.GENERAL.name,
    val progressPercent: Long = 0L,
    val savedContext: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val parsedStack: ProjectStack get() = safeEnum(stack, ProjectStack.GENERAL)
}

data class CodeFile(
    val id: String = "",
    val projectId: String = "",
    val fileName: String = "",
    val language: String = "Kotlin",
    val content: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class MemoryItem(
    val id: String = "",
    val scope: String = MemoryScope.LONG_TERM.name,
    val projectId: String? = null,
    val title: String = "",
    val content: String = "",
    val approved: Boolean = true,
    val tags: List<String> = emptyList(),
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val parsedScope: MemoryScope get() = safeEnum(scope, MemoryScope.LONG_TERM)
}

data class AgentTask(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val agentType: String = AgentType.ORCHESTRATOR.name,
    val status: String = TaskStatus.PENDING.name,
    val progressPercent: Long = 0L,
    val steps: List<String> = emptyList(),
    val dependencies: List<String> = emptyList(),
    val logs: List<String> = emptyList(),
    val errorHistory: List<String> = emptyList(),
    val resultText: String? = null,
    val verificationNotes: String? = null,
    val projectId: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val parsedAgentType: AgentType get() = safeEnum(agentType, AgentType.ORCHESTRATOR)
    val parsedStatus: TaskStatus get() = safeEnum(status, TaskStatus.PENDING)
}

data class ResearchReport(
    val id: String = "",
    val query: String = "",
    val title: String = "",
    val summary: String = "",
    val sourceUrls: List<String> = emptyList(),
    val sourceTitles: List<String> = emptyList(),
    val projectId: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class UsageRecord(
    val id: String = "",
    val modelId: String = "",
    val provider: String = "",
    val requestCount: Long = 0L,
    val estimatedInputTokens: Long = 0L,
    val estimatedOutputTokens: Long = 0L,
    val estimatedCostUsd: Double = 0.0,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

enum class GitHubDownloadMode(val label: String) {
    IMPORT_PROJECT("Extract to Coding Workspace"),
    SOURCE_ZIP("Save Source Archive (.zip)"),
    RELEASE_ASSET("Download Release Asset")
}

enum class GitHubDownloadStatus(val label: String) {
    QUEUED("QUEUED"),
    FETCHING_METADATA("FETCHING"),
    DOWNLOADING("DOWNLOADING"),
    EXTRACTING("EXTRACTING"),
    COMPLETED("COMPLETED"),
    FAILED("FAILED"),
    CANCELLED("CANCELLED")
}

data class GitHubDownloadRecord(
    val id: String = "",
    val owner: String = "",
    val repo: String = "",
    val branchOrTag: String = "main",
    val mode: String = GitHubDownloadMode.IMPORT_PROJECT.name,
    val status: String = GitHubDownloadStatus.QUEUED.name,
    val progressPercent: Int = 0,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val localFilePath: String? = null,
    val importedProjectId: String? = null,
    val extractedFileCount: Int = 0,
    val extensionFilter: String = "",
    val errorMessage: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val parsedMode: GitHubDownloadMode get() = safeEnum(mode, GitHubDownloadMode.IMPORT_PROJECT)
    val parsedStatus: GitHubDownloadStatus get() = safeEnum(status, GitHubDownloadStatus.QUEUED)
    val fullName: String get() = if (owner.isNotBlank() && repo.isNotBlank()) "$owner/$repo" else repo
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

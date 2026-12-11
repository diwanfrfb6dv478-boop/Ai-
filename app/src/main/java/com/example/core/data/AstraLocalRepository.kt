package com.example.core.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class AstraLocalRepository(private val dao: AstraDao) {

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    // --- Conversations & Messages ---

    fun observeConversations(): Flow<List<Conversation>> =
        dao.observeConversations().map { rows -> rows.map { it.toDomain() } }

    fun observeMessages(conversationId: String): Flow<List<ChatMessage>> =
        dao.observeMessages(conversationId).map { rows -> rows.map { it.toDomain() } }

    suspend fun createConversation(
        title: String,
        modelId: String,
        projectId: String? = null
    ): Result<String> = runSafely {
        val convId = newId("conv")
        val now = System.currentTimeMillis()
        dao.upsertConversation(
            ConversationEntity(
                id = convId,
                title = title.trim().ifBlank { "New Conversation" }.take(200),
                modelId = modelId.trim().ifBlank { "gemini-4-hydrogen" }.take(80),
                projectId = projectId?.takeIf { it.isNotBlank() }?.take(128),
                lastMessagePreview = null,
                messageCount = 0L,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        convId
    }

    suspend fun updateConversationMeta(
        conversationId: String,
        title: String? = null,
        modelId: String? = null,
        lastMessagePreview: String? = null,
        incrementMessageCountBy: Long = 0L
    ): Result<Unit> = runSafely {
        val existing = dao.getConversation(conversationId) ?: return@runSafely
        dao.upsertConversation(
            existing.copy(
                title = title?.trim()?.takeIf { it.isNotBlank() }?.take(200) ?: existing.title,
                modelId = modelId?.trim()?.takeIf { it.isNotBlank() }?.take(80) ?: existing.modelId,
                lastMessagePreview = lastMessagePreview?.take(400) ?: existing.lastMessagePreview,
                messageCount = (existing.messageCount + incrementMessageCountBy).coerceAtLeast(0L),
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun addMessage(
        conversationId: String,
        role: MessageRole,
        content: String,
        modelId: String? = null,
        attachmentName: String? = null,
        attachmentMime: String? = null,
        pipelineSteps: List<String>? = null,
        estimatedTokens: Long = 0L
    ): Result<String> = runSafely {
        val msgId = newId("msg")
        val now = System.currentTimeMillis()
        dao.upsertMessage(
            ChatMessageEntity(
                id = msgId,
                conversationId = conversationId,
                role = role.name,
                content = content.take(100000),
                modelId = modelId?.takeIf { it.isNotBlank() }?.take(80),
                attachmentName = attachmentName?.takeIf { it.isNotBlank() }?.take(200),
                attachmentMime = attachmentMime?.takeIf { it.isNotBlank() }?.take(100),
                pipelineSteps = pipelineSteps?.take(12)?.map { it.take(300) },
                estimatedTokens = estimatedTokens.coerceAtLeast(0L),
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        msgId
    }

    suspend fun updateMessageContent(
        messageId: String,
        newContent: String,
        estimatedTokens: Long
    ): Result<Unit> = runSafely {
        dao.updateMessageContent(
            messageId = messageId,
            content = newContent.take(100000),
            tokens = estimatedTokens.coerceAtLeast(0L),
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    suspend fun deleteMessage(messageId: String): Result<Unit> = runSafely {
        dao.deleteMessage(messageId)
    }

    suspend fun deleteConversation(conversationId: String): Result<Unit> = runSafely {
        dao.deleteConversation(conversationId)
    }

    // --- Projects & Code Files ---

    fun observeProjects(): Flow<List<ProjectWorkspace>> =
        dao.observeProjects().map { rows -> rows.map { it.toDomain() } }

    fun observeProjectFiles(projectId: String): Flow<List<CodeFile>> =
        dao.observeProjectFiles(projectId).map { rows -> rows.map { it.toDomain() } }

    suspend fun createProject(
        name: String,
        description: String,
        instructions: String,
        stack: ProjectStack,
        starterCode: String? = null
    ): Result<String> = runSafely {
        val projectId = newId("proj")
        val now = System.currentTimeMillis()
        dao.upsertProject(
            ProjectEntity(
                id = projectId,
                name = name.trim().ifBlank { "Untitled Project" }.take(120),
                description = description.trim().take(2000),
                instructions = instructions.trim().take(8000),
                stack = stack.name,
                progressPercent = 10L,
                savedContext = null,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        val initialContent = starterCode ?: "// ${name.trim()} — ${stack.label}\n"
        dao.upsertCodeFile(
            CodeFileEntity(
                id = newId("file"),
                projectId = projectId,
                fileName = stack.defaultFileName,
                language = stack.defaultLanguage,
                content = initialContent.take(200000),
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        projectId
    }

    suspend fun updateProject(
        projectId: String,
        name: String? = null,
        description: String? = null,
        instructions: String? = null,
        progressPercent: Long? = null,
        savedContext: String? = null
    ): Result<Unit> = runSafely {
        val existing = dao.getProject(projectId) ?: return@runSafely
        dao.upsertProject(
            existing.copy(
                name = name?.trim()?.takeIf { it.isNotBlank() }?.take(120) ?: existing.name,
                description = description?.trim()?.take(2000) ?: existing.description,
                instructions = instructions?.trim()?.take(8000) ?: existing.instructions,
                progressPercent = progressPercent?.coerceIn(0L, 100L) ?: existing.progressPercent,
                savedContext = savedContext?.take(8000) ?: existing.savedContext,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun saveCodeFile(
        projectId: String,
        fileId: String? = null,
        fileName: String,
        language: String,
        content: String
    ): Result<String> = runSafely {
        val now = System.currentTimeMillis()
        val existing = fileId?.takeIf { it.isNotBlank() }?.let { dao.getCodeFile(it) }
        val targetId = existing?.id ?: fileId?.takeIf { it.isNotBlank() } ?: newId("file")
        dao.upsertCodeFile(
            CodeFileEntity(
                id = targetId,
                projectId = projectId,
                fileName = fileName.trim().ifBlank { "untitled.txt" }.take(160),
                language = language.trim().ifBlank { "PlainText" }.take(40),
                content = content.take(200000),
                createdAtMillis = existing?.createdAtMillis ?: now,
                updatedAtMillis = now
            )
        )
        targetId
    }

    suspend fun deleteCodeFile(fileId: String): Result<Unit> = runSafely {
        dao.deleteCodeFile(fileId)
    }

    suspend fun deleteProject(projectId: String): Result<Unit> = runSafely {
        dao.deleteProject(projectId)
    }

    // --- Memory Center ---

    fun observeMemories(): Flow<List<MemoryItem>> =
        dao.observeMemories().map { rows -> rows.map { it.toDomain() } }

    suspend fun saveMemory(
        scope: MemoryScope,
        title: String,
        content: String,
        approved: Boolean = true,
        projectId: String? = null,
        tags: List<String> = emptyList()
    ): Result<String> = runSafely {
        val memId = newId("mem")
        val now = System.currentTimeMillis()
        dao.upsertMemory(
            MemoryEntity(
                id = memId,
                scope = scope.name,
                projectId = projectId?.takeIf { it.isNotBlank() }?.take(128),
                title = title.trim().ifBlank { "Memory Note" }.take(160),
                content = content.trim().ifBlank { "Empty" }.take(4000),
                approved = approved,
                tags = tags.take(10).map { it.trim().take(32) }.filter { it.isNotEmpty() },
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        memId
    }

    suspend fun updateMemory(
        memoryId: String,
        title: String,
        content: String,
        scope: MemoryScope,
        approved: Boolean,
        tags: List<String>
    ): Result<Unit> = runSafely {
        val existing = dao.getMemory(memoryId) ?: return@runSafely
        dao.upsertMemory(
            existing.copy(
                title = title.trim().ifBlank { "Memory Note" }.take(160),
                content = content.trim().ifBlank { "Empty" }.take(4000),
                scope = scope.name,
                approved = approved,
                tags = tags.take(10).map { it.trim().take(32) }.filter { it.isNotEmpty() },
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteMemory(memoryId: String): Result<Unit> = runSafely {
        dao.deleteMemory(memoryId)
    }

    suspend fun clearAllMemories(): Result<Int> = runSafely {
        dao.clearAllMemories()
    }

    // --- Agent Tasks ---

    fun observeTasks(): Flow<List<AgentTask>> =
        dao.observeTasks().map { rows -> rows.map { it.toDomain() } }

    suspend fun createTask(
        name: String,
        description: String,
        agentType: AgentType,
        status: TaskStatus = TaskStatus.PLANNING,
        steps: List<String> = emptyList(),
        dependencies: List<String> = emptyList(),
        logs: List<String> = emptyList(),
        projectId: String? = null
    ): Result<String> = runSafely {
        val taskId = newId("task")
        val now = System.currentTimeMillis()
        dao.upsertTask(
            AgentTaskEntity(
                id = taskId,
                name = name.trim().ifBlank { "Agent Task" }.take(200),
                description = description.trim().take(4000),
                agentType = agentType.name,
                status = status.name,
                progressPercent = 5L,
                steps = steps.take(20).map { it.take(300) },
                dependencies = dependencies.take(10).map { it.take(160) },
                logs = logs.take(50).map { it.take(400) },
                errorHistory = emptyList(),
                resultText = null,
                verificationNotes = null,
                projectId = projectId?.takeIf { it.isNotBlank() }?.take(128),
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        taskId
    }

    suspend fun updateTaskProgress(
        taskId: String,
        status: TaskStatus,
        progressPercent: Long,
        steps: List<String>? = null,
        logs: List<String>? = null,
        errorHistory: List<String>? = null,
        resultText: String? = null,
        verificationNotes: String? = null
    ): Result<Unit> = runSafely {
        val existing = dao.getTask(taskId) ?: return@runSafely
        dao.upsertTask(
            existing.copy(
                status = status.name,
                progressPercent = progressPercent.coerceIn(0L, 100L),
                steps = steps?.take(20)?.map { it.take(300) } ?: existing.steps,
                logs = logs?.take(50)?.map { it.take(400) } ?: existing.logs,
                errorHistory = errorHistory?.take(20)?.map { it.take(400) } ?: existing.errorHistory,
                resultText = resultText?.take(100000) ?: existing.resultText,
                verificationNotes = verificationNotes?.take(4000) ?: existing.verificationNotes,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteTask(taskId: String): Result<Unit> = runSafely {
        dao.deleteTask(taskId)
    }

    // --- Research Reports ---

    fun observeResearchReports(): Flow<List<ResearchReport>> =
        dao.observeResearchReports().map { rows -> rows.map { it.toDomain() } }

    suspend fun saveResearchReport(
        query: String,
        title: String,
        summary: String,
        sourceUrls: List<String>,
        sourceTitles: List<String>,
        projectId: String? = null
    ): Result<String> = runSafely {
        val reportId = newId("res")
        val now = System.currentTimeMillis()
        dao.upsertResearchReport(
            ResearchReportEntity(
                id = reportId,
                query = query.trim().ifBlank { "Research Query" }.take(400),
                title = title.trim().ifBlank { "Research Report" }.take(200),
                summary = summary.take(100000),
                sourceUrls = sourceUrls.take(20).map { it.take(500) },
                sourceTitles = sourceTitles.take(20).map { it.take(200) },
                projectId = projectId?.takeIf { it.isNotBlank() }?.take(128),
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        reportId
    }

    suspend fun deleteResearchReport(reportId: String): Result<Unit> = runSafely {
        dao.deleteResearchReport(reportId)
    }

    // --- Usage Tracking ---

    fun observeUsageRecords(): Flow<List<UsageRecord>> =
        dao.observeUsageRecords().map { rows -> rows.map { it.toDomain() } }

    suspend fun recordUsage(
        modelId: String,
        provider: String,
        inputTokens: Long,
        outputTokens: Long,
        estimatedCostUsd: Double
    ): Result<Unit> = runSafely {
        val safeDocId = modelId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "default_model" }.take(80)
        val now = System.currentTimeMillis()
        val existing = dao.getUsageRecord(safeDocId)
        if (existing != null) {
            dao.upsertUsageRecord(
                existing.copy(
                    requestCount = existing.requestCount + 1L,
                    estimatedInputTokens = existing.estimatedInputTokens + inputTokens.coerceAtLeast(0L),
                    estimatedOutputTokens = existing.estimatedOutputTokens + outputTokens.coerceAtLeast(0L),
                    estimatedCostUsd = existing.estimatedCostUsd + estimatedCostUsd.coerceAtLeast(0.0),
                    updatedAtMillis = now
                )
            )
        } else {
            dao.upsertUsageRecord(
                UsageRecordEntity(
                    id = safeDocId,
                    modelId = modelId.take(80),
                    provider = provider.take(40),
                    requestCount = 1L,
                    estimatedInputTokens = inputTokens.coerceAtLeast(0L),
                    estimatedOutputTokens = outputTokens.coerceAtLeast(0L),
                    estimatedCostUsd = estimatedCostUsd.coerceAtLeast(0.0),
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
        }
    }

    // --- GitHub Downloads ---

    fun observeGitHubDownloads(): Flow<List<GitHubDownloadRecord>> =
        dao.observeGitHubDownloads().map { rows -> rows.map { it.toDomain() } }

    suspend fun saveGitHubDownload(record: GitHubDownloadRecord): Result<String> = runSafely {
        val id = record.id.ifBlank { newId("ghdl") }
        val now = System.currentTimeMillis()
        dao.upsertGitHubDownload(
            GitHubDownloadEntity(
                id = id,
                owner = record.owner.take(120),
                repo = record.repo.take(120),
                branchOrTag = record.branchOrTag.take(120),
                mode = record.mode,
                status = record.status,
                progressPercent = record.progressPercent.coerceIn(0, 100),
                bytesDownloaded = record.bytesDownloaded.coerceAtLeast(0L),
                totalBytes = record.totalBytes,
                localFilePath = record.localFilePath,
                importedProjectId = record.importedProjectId,
                extractedFileCount = record.extractedFileCount.coerceAtLeast(0),
                extensionFilter = record.extensionFilter.take(200),
                errorMessage = record.errorMessage?.take(1000),
                createdAtMillis = record.createdAtMillis,
                updatedAtMillis = now
            )
        )
        id
    }

    suspend fun deleteGitHubDownload(id: String): Result<Unit> = runSafely {
        dao.deleteGitHubDownload(id)
    }

    private suspend inline fun <T> runSafely(block: () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

private fun ConversationEntity.toDomain() = Conversation(
    id = id,
    title = title,
    modelId = modelId,
    projectId = projectId,
    lastMessagePreview = lastMessagePreview,
    messageCount = messageCount,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

private fun ChatMessageEntity.toDomain() = ChatMessage(
    id = id,
    conversationId = conversationId,
    role = role,
    content = content,
    modelId = modelId,
    attachmentName = attachmentName,
    attachmentMime = attachmentMime,
    pipelineSteps = pipelineSteps,
    estimatedTokens = estimatedTokens,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

private fun ProjectEntity.toDomain() = ProjectWorkspace(
    id = id,
    name = name,
    description = description,
    instructions = instructions,
    stack = stack,
    progressPercent = progressPercent,
    savedContext = savedContext,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

private fun CodeFileEntity.toDomain() = CodeFile(
    id = id,
    projectId = projectId,
    fileName = fileName,
    language = language,
    content = content,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

private fun MemoryEntity.toDomain() = MemoryItem(
    id = id,
    scope = scope,
    projectId = projectId,
    title = title,
    content = content,
    approved = approved,
    tags = tags,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

private fun AgentTaskEntity.toDomain() = AgentTask(
    id = id,
    name = name,
    description = description,
    agentType = agentType,
    status = status,
    progressPercent = progressPercent,
    steps = steps,
    dependencies = dependencies,
    logs = logs,
    errorHistory = errorHistory,
    resultText = resultText,
    verificationNotes = verificationNotes,
    projectId = projectId,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

private fun ResearchReportEntity.toDomain() = ResearchReport(
    id = id,
    query = query,
    title = title,
    summary = summary,
    sourceUrls = sourceUrls,
    sourceTitles = sourceTitles,
    projectId = projectId,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

private fun UsageRecordEntity.toDomain() = UsageRecord(
    id = id,
    modelId = modelId,
    provider = provider,
    requestCount = requestCount,
    estimatedInputTokens = estimatedInputTokens,
    estimatedOutputTokens = estimatedOutputTokens,
    estimatedCostUsd = estimatedCostUsd,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

private fun GitHubDownloadEntity.toDomain() = GitHubDownloadRecord(
    id = id,
    owner = owner,
    repo = repo,
    branchOrTag = branchOrTag,
    mode = mode,
    status = status,
    progressPercent = progressPercent,
    bytesDownloaded = bytesDownloaded,
    totalBytes = totalBytes,
    localFilePath = localFilePath,
    importedProjectId = importedProjectId,
    extractedFileCount = extractedFileCount,
    extensionFilter = extensionFilter,
    errorMessage = errorMessage,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

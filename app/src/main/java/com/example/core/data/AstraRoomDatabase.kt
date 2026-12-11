package com.example.core.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray

class AstraRoomConverters {
    @TypeConverter
    fun fromStringList(list: List<String>?): String? {
        if (list == null) return null
        return JSONArray(list).toString()
    }

    @TypeConverter
    fun toStringList(raw: String?): List<String>? {
        if (raw == null) return null
        val arr = JSONArray(raw)
        return List(arr.length()) { idx -> arr.optString(idx) }
    }
}

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val modelId: String,
    val projectId: String?,
    val lastMessagePreview: String?,
    val messageCount: Long,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId")]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val modelId: String?,
    val attachmentName: String?,
    val attachmentMime: String?,
    val pipelineSteps: List<String>?,
    val estimatedTokens: Long,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val instructions: String,
    val stack: String,
    val progressPercent: Long,
    val savedContext: String?,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(
    tableName = "code_files",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class CodeFileEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val fileName: String,
    val language: String,
    val content: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey val id: String,
    val scope: String,
    val projectId: String?,
    val title: String,
    val content: String,
    val approved: Boolean,
    val tags: List<String>,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "agent_tasks")
data class AgentTaskEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val agentType: String,
    val status: String,
    val progressPercent: Long,
    val steps: List<String>,
    val dependencies: List<String>,
    val logs: List<String>,
    val errorHistory: List<String>,
    val resultText: String?,
    val verificationNotes: String?,
    val projectId: String?,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "research_reports")
data class ResearchReportEntity(
    @PrimaryKey val id: String,
    val query: String,
    val title: String,
    val summary: String,
    val sourceUrls: List<String>,
    val sourceTitles: List<String>,
    val projectId: String?,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "usage_records")
data class UsageRecordEntity(
    @PrimaryKey val id: String,
    val modelId: String,
    val provider: String,
    val requestCount: Long,
    val estimatedInputTokens: Long,
    val estimatedOutputTokens: Long,
    val estimatedCostUsd: Double,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "github_downloads")
data class GitHubDownloadEntity(
    @PrimaryKey val id: String,
    val owner: String,
    val repo: String,
    val branchOrTag: String,
    val mode: String,
    val status: String,
    val progressPercent: Int,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val localFilePath: String?,
    val importedProjectId: String?,
    val extractedFileCount: Int,
    val extensionFilter: String,
    val errorMessage: String?,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Dao
interface AstraDao {
    // Conversations
    @Query("SELECT * FROM conversations ORDER BY updatedAtMillis DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getConversation(id: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(entity: ConversationEntity)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: String)

    // Messages
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC")
    fun observeMessages(conversationId: String): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(entity: ChatMessageEntity)

    @Query("UPDATE messages SET content = :content, estimatedTokens = :tokens, updatedAtMillis = :updatedAtMillis WHERE id = :messageId")
    suspend fun updateMessageContent(messageId: String, content: String, tokens: Long, updatedAtMillis: Long)

    @Query("DELETE FROM messages WHERE id = :messageId")
    suspend fun deleteMessage(messageId: String)

    // Projects
    @Query("SELECT * FROM projects ORDER BY updatedAtMillis DESC")
    fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getProject(id: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(entity: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProject(id: String)

    // Code Files
    @Query("SELECT * FROM code_files WHERE projectId = :projectId ORDER BY updatedAtMillis DESC")
    fun observeProjectFiles(projectId: String): Flow<List<CodeFileEntity>>

    @Query("SELECT * FROM code_files WHERE id = :fileId LIMIT 1")
    suspend fun getCodeFile(fileId: String): CodeFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCodeFile(entity: CodeFileEntity)

    @Query("DELETE FROM code_files WHERE id = :fileId")
    suspend fun deleteCodeFile(fileId: String)

    // Memories
    @Query("SELECT * FROM memories ORDER BY updatedAtMillis DESC")
    fun observeMemories(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE id = :id LIMIT 1")
    suspend fun getMemory(id: String): MemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemory(entity: MemoryEntity)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteMemory(id: String)

    @Query("DELETE FROM memories")
    suspend fun clearAllMemories(): Int

    // Agent Tasks
    @Query("SELECT * FROM agent_tasks ORDER BY updatedAtMillis DESC")
    fun observeTasks(): Flow<List<AgentTaskEntity>>

    @Query("SELECT * FROM agent_tasks WHERE id = :id LIMIT 1")
    suspend fun getTask(id: String): AgentTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(entity: AgentTaskEntity)

    @Query("DELETE FROM agent_tasks WHERE id = :id")
    suspend fun deleteTask(id: String)

    // Research Reports
    @Query("SELECT * FROM research_reports ORDER BY updatedAtMillis DESC")
    fun observeResearchReports(): Flow<List<ResearchReportEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertResearchReport(entity: ResearchReportEntity)

    @Query("DELETE FROM research_reports WHERE id = :id")
    suspend fun deleteResearchReport(id: String)

    // Usage Records
    @Query("SELECT * FROM usage_records ORDER BY updatedAtMillis DESC")
    fun observeUsageRecords(): Flow<List<UsageRecordEntity>>

    @Query("SELECT * FROM usage_records WHERE id = :id LIMIT 1")
    suspend fun getUsageRecord(id: String): UsageRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUsageRecord(entity: UsageRecordEntity)

    // GitHub Downloads
    @Query("SELECT * FROM github_downloads ORDER BY updatedAtMillis DESC")
    fun observeGitHubDownloads(): Flow<List<GitHubDownloadEntity>>

    @Query("SELECT * FROM github_downloads WHERE id = :id LIMIT 1")
    suspend fun getGitHubDownload(id: String): GitHubDownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGitHubDownload(entity: GitHubDownloadEntity)

    @Query("DELETE FROM github_downloads WHERE id = :id")
    suspend fun deleteGitHubDownload(id: String)
}

@Database(
    entities = [
        ConversationEntity::class,
        ChatMessageEntity::class,
        ProjectEntity::class,
        CodeFileEntity::class,
        MemoryEntity::class,
        AgentTaskEntity::class,
        ResearchReportEntity::class,
        UsageRecordEntity::class,
        GitHubDownloadEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(AstraRoomConverters::class)
abstract class AstraDatabase : RoomDatabase() {
    abstract fun astraDao(): AstraDao

    companion object {
        @Volatile
        private var INSTANCE: AstraDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `github_downloads` (
                        `id` TEXT NOT NULL,
                        `owner` TEXT NOT NULL,
                        `repo` TEXT NOT NULL,
                        `branchOrTag` TEXT NOT NULL,
                        `mode` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `progressPercent` INTEGER NOT NULL,
                        `bytesDownloaded` INTEGER NOT NULL,
                        `totalBytes` INTEGER NOT NULL,
                        `localFilePath` TEXT,
                        `importedProjectId` TEXT,
                        `extractedFileCount` INTEGER NOT NULL,
                        `extensionFilter` TEXT NOT NULL,
                        `errorMessage` TEXT,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AstraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AstraDatabase::class.java,
                    "zoodo_astra_workspace.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

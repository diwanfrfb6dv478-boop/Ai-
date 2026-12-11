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
        UsageRecordEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(AstraRoomConverters::class)
abstract class AstraDatabase : RoomDatabase() {
    abstract fun astraDao(): AstraDao

    companion object {
        @Volatile
        private var INSTANCE: AstraDatabase? = null

        fun getInstance(context: Context): AstraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AstraDatabase::class.java,
                    "zoodo_astra_workspace.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

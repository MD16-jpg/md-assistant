package com.example.data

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
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "executive_profile")
data class ExecutiveProfileEntity(
    @PrimaryKey val id: Int = 1,
    val displayName: String = "",
    val businessName: String = "",
    val goals: String = "",
    val preferences: String = "",
    val languageStyle: String = MdLanguageStyle.AUTO.name,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    val lastPreview: String,
    val messageCount: Long,
    val pinned: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["conversationId", "createdAtMillis"])]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val hasImageAttachment: Boolean,
    val createdAtMillis: Long
)

@Entity(tableName = "saved_drafts")
data class SavedDraftEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    val content: String,
    val sourceConversationId: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Dao
interface MdDao {
    @Query("SELECT * FROM executive_profile WHERE id = 1 LIMIT 1")
    fun observeProfile(): Flow<ExecutiveProfileEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: ExecutiveProfileEntity)

    @Query("SELECT * FROM conversations ORDER BY pinned DESC, updatedAtMillis DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Query(
        "UPDATE conversations SET lastPreview = :preview, messageCount = :count, " +
            "category = COALESCE(:category, category), updatedAtMillis = :updatedAt WHERE id = :id"
    )
    suspend fun updateConversationMeta(
        id: String,
        preview: String,
        count: Long,
        category: String?,
        updatedAt: Long
    )

    @Query("UPDATE conversations SET pinned = :pinned, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateConversationPinned(id: String, pinned: Boolean, updatedAt: Long)

    @Query("UPDATE conversations SET title = :title, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateConversationTitle(id: String, title: String, updatedAt: Long)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: String)

    @Query("SELECT * FROM chat_messages WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC")
    fun observeMessages(conversationId: String): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query("SELECT * FROM saved_drafts ORDER BY updatedAtMillis DESC")
    fun observeSavedDrafts(): Flow<List<SavedDraftEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDraft(draft: SavedDraftEntity)

    @Query(
        "UPDATE saved_drafts SET title = :title, category = :category, " +
            "content = :content, updatedAtMillis = :updatedAt WHERE id = :id"
    )
    suspend fun updateDraft(
        id: String,
        title: String,
        category: String,
        content: String,
        updatedAt: Long
    )

    @Query("DELETE FROM saved_drafts WHERE id = :id")
    suspend fun deleteDraft(id: String)
}

@Database(
    entities = [
        ExecutiveProfileEntity::class,
        ConversationEntity::class,
        ChatMessageEntity::class,
        SavedDraftEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MdDatabase : RoomDatabase() {
    abstract fun mdDao(): MdDao

    companion object {
        @Volatile
        private var INSTANCE: MdDatabase? = null

        fun getInstance(context: Context): MdDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MdDatabase::class.java,
                    "md_assistant_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

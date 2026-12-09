package com.example.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class MdLocalRepository(private val dao: MdDao) {

    fun observeProfile(): Flow<ExecutiveProfile?> =
        dao.observeProfile().map { entity ->
            entity?.let {
                ExecutiveProfile(
                    displayName = it.displayName,
                    businessName = it.businessName,
                    goals = it.goals,
                    preferences = it.preferences,
                    languageStyle = it.languageStyle,
                    updatedAtMillis = it.updatedAtMillis
                )
            }
        }

    suspend fun saveProfile(
        displayName: String,
        businessName: String,
        goals: String,
        preferences: String,
        languageStyle: MdLanguageStyle
    ): Result<Unit> = runCatchingSuspend {
        dao.upsertProfile(
            ExecutiveProfileEntity(
                id = 1,
                displayName = displayName.trim().take(100),
                businessName = businessName.trim().take(150),
                goals = goals.trim().take(1000),
                preferences = preferences.trim().take(1000),
                languageStyle = languageStyle.name,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    fun observeConversations(): Flow<List<Conversation>> =
        dao.observeConversations().map { list ->
            list.map {
                Conversation(
                    id = it.id,
                    title = it.title,
                    category = it.category,
                    lastPreview = it.lastPreview,
                    messageCount = it.messageCount,
                    pinned = it.pinned,
                    createdAtMillis = it.createdAtMillis,
                    updatedAtMillis = it.updatedAtMillis
                )
            }
        }

    fun observeMessages(conversationId: String): Flow<List<ChatMessage>> =
        dao.observeMessages(conversationId).map { list ->
            list.map {
                ChatMessage(
                    id = it.id,
                    conversationId = it.conversationId,
                    role = it.role,
                    content = it.content,
                    hasImageAttachment = it.hasImageAttachment,
                    createdAtMillis = it.createdAtMillis
                )
            }
        }

    suspend fun createConversation(
        title: String,
        category: MdCategory,
        initialPreview: String
    ): Result<String> = runCatchingSuspend {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        dao.upsertConversation(
            ConversationEntity(
                id = id,
                title = title.trim().ifBlank { "New Brief" }.take(120),
                category = category.name,
                lastPreview = initialPreview.trim().take(240),
                messageCount = 0L,
                pinned = false,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        id
    }

    suspend fun appendMessage(
        conversationId: String,
        role: String,
        content: String,
        hasImageAttachment: Boolean,
        newMessageCount: Long,
        updatedCategory: MdCategory? = null
    ): Result<String> = runCatchingSuspend {
        val msgId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val safeContent = content.trim().take(40000)
        require(safeContent.isNotEmpty()) { "Message content cannot be blank" }

        dao.insertMessage(
            ChatMessageEntity(
                id = msgId,
                conversationId = conversationId,
                role = role,
                content = safeContent,
                hasImageAttachment = hasImageAttachment,
                createdAtMillis = now
            )
        )
        dao.updateConversationMeta(
            id = conversationId,
            preview = safeContent.replace("\n", " ").take(240),
            count = newMessageCount.coerceAtLeast(0L),
            category = updatedCategory?.name,
            updatedAt = now
        )
        msgId
    }

    suspend fun togglePinConversation(conversationId: String, pinned: Boolean): Result<Unit> =
        runCatchingSuspend {
            dao.updateConversationPinned(conversationId, pinned, System.currentTimeMillis())
        }

    suspend fun renameConversation(conversationId: String, newTitle: String): Result<Unit> =
        runCatchingSuspend {
            val safeTitle = newTitle.trim().take(120)
            require(safeTitle.isNotEmpty()) { "Title cannot be empty" }
            dao.updateConversationTitle(conversationId, safeTitle, System.currentTimeMillis())
        }

    suspend fun deleteConversation(conversationId: String): Result<Unit> =
        runCatchingSuspend {
            dao.deleteConversation(conversationId)
        }

    fun observeSavedDrafts(): Flow<List<SavedDraft>> =
        dao.observeSavedDrafts().map { list ->
            list.map {
                SavedDraft(
                    id = it.id,
                    title = it.title,
                    category = it.category,
                    content = it.content,
                    sourceConversationId = it.sourceConversationId,
                    createdAtMillis = it.createdAtMillis,
                    updatedAtMillis = it.updatedAtMillis
                )
            }
        }

    suspend fun saveDraft(
        title: String,
        category: MdCategory,
        content: String,
        sourceConversationId: String = ""
    ): Result<String> = runCatchingSuspend {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val safeContent = content.trim().take(40000)
        require(safeContent.isNotEmpty()) { "Draft content cannot be empty" }
        dao.upsertDraft(
            SavedDraftEntity(
                id = id,
                title = title.trim().ifBlank { "Saved Brief" }.take(140),
                category = category.name,
                content = safeContent,
                sourceConversationId = sourceConversationId,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        id
    }

    suspend fun updateDraft(
        draftId: String,
        title: String,
        category: MdCategory,
        content: String
    ): Result<Unit> = runCatchingSuspend {
        val safeTitle = title.trim().take(140)
        val safeContent = content.trim().take(40000)
        require(safeTitle.isNotEmpty() && safeContent.isNotEmpty())
        dao.updateDraft(draftId, safeTitle, category.name, safeContent, System.currentTimeMillis())
    }

    suspend fun deleteDraft(draftId: String): Result<Unit> = runCatchingSuspend {
        dao.deleteDraft(draftId)
    }

    private suspend inline fun <T> runCatchingSuspend(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
}

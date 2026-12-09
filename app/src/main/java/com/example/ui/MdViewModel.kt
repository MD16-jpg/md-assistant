package com.example.ui

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.MdAiService
import com.example.data.ChatMessage
import com.example.data.Conversation
import com.example.data.ExecutiveProfile
import com.example.data.MdCategory
import com.example.data.MdLanguageStyle
import com.example.data.MdLocalRepository
import com.example.data.SavedDraft
import com.example.voice.VoiceInputLocale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "MdViewModel"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

sealed interface StreamUiState {
    data object Idle : StreamUiState
    data object Thinking : StreamUiState
    data class Streaming(val partialText: String) : StreamUiState
    data class Error(val message: String) : StreamUiState
}

enum class MainDestination(val label: String) {
    CHAT("Desk"),
    VOICE("Voice"),
    THREADS("Threads"),
    BRIEFS("Briefs"),
    CONTEXT("Context")
}

@OptIn(ExperimentalCoroutinesApi::class)
class MdViewModel(
    private val repository: MdLocalRepository,
    private val aiService: MdAiService
) : ViewModel() {

    private val _activeDestination = MutableStateFlow(MainDestination.CHAT)
    val activeDestination: StateFlow<MainDestination> = _activeDestination.asStateFlow()

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _selectedCategory = MutableStateFlow(MdCategory.GENERAL)
    val selectedCategory: StateFlow<MdCategory> = _selectedCategory.asStateFlow()

    private val _streamState = MutableStateFlow<StreamUiState>(StreamUiState.Idle)
    val streamState: StateFlow<StreamUiState> = _streamState.asStateFlow()

    private val _attachedBitmap = MutableStateFlow<Bitmap?>(null)
    val attachedBitmap: StateFlow<Bitmap?> = _attachedBitmap.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    // Voice Assistant settings
    private val _voiceLocale = MutableStateFlow(VoiceInputLocale.AUTO_INDIA)
    val voiceLocale: StateFlow<VoiceInputLocale> = _voiceLocale.asStateFlow()

    private val _handsFreeLoop = MutableStateFlow(true)
    val handsFreeLoop: StateFlow<Boolean> = _handsFreeLoop.asStateFlow()

    private val _speechRate = MutableStateFlow(1.0f)
    val speechRate: StateFlow<Float> = _speechRate.asStateFlow()

    private val _preferDirectAudio = MutableStateFlow(false)
    val preferDirectAudio: StateFlow<Boolean> = _preferDirectAudio.asStateFlow()

    private var activeGenerationJob: Job? = null

    val profileState: StateFlow<DataUiState<ExecutiveProfile?>> =
        repository.observeProfile()
            .map<ExecutiveProfile?, DataUiState<ExecutiveProfile?>> { DataUiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "Error observing executive profile", error)
                emit(DataUiState.Error(error.message ?: "Unable to load executive context."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val conversationsState: StateFlow<DataUiState<List<Conversation>>> =
        repository.observeConversations()
            .map<List<Conversation>, DataUiState<List<Conversation>>> { DataUiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "Error observing conversations", error)
                emit(DataUiState.Error(error.message ?: "Unable to load threads."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val savedDraftsState: StateFlow<DataUiState<List<SavedDraft>>> =
        repository.observeSavedDrafts()
            .map<List<SavedDraft>, DataUiState<List<SavedDraft>>> { DataUiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "Error observing saved drafts", error)
                emit(DataUiState.Error(error.message ?: "Unable to load saved briefs."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val messagesState: StateFlow<DataUiState<List<ChatMessage>>> =
        _activeConversationId
            .flatMapLatest { convId ->
                if (convId.isNullOrBlank()) {
                    flowOf(DataUiState.Success(emptyList()))
                } else {
                    repository.observeMessages(convId)
                        .map<List<ChatMessage>, DataUiState<List<ChatMessage>>> { DataUiState.Success(it) }
                        .catch { error ->
                            if (error is CancellationException) throw error
                            Log.w(TAG, "Error observing messages", error)
                            emit(DataUiState.Error(error.message ?: "Unable to load messages."))
                        }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Success(emptyList()))

    fun selectDestination(destination: MainDestination) {
        _activeDestination.value = destination
    }

    fun selectCategory(category: MdCategory) {
        _selectedCategory.value = category
    }

    fun setAttachedBitmap(bitmap: Bitmap?) {
        _attachedBitmap.value = bitmap
    }

    fun setVoiceLocale(locale: VoiceInputLocale) {
        _voiceLocale.value = locale
    }

    fun toggleHandsFreeLoop() {
        _handsFreeLoop.value = !_handsFreeLoop.value
    }

    fun cycleSpeechRate() {
        val rates = listOf(0.85f, 1.0f, 1.15f, 1.3f)
        val currentIdx = rates.indexOfFirst { kotlin.math.abs(it - _speechRate.value) < 0.05f }
        _speechRate.value = rates[(currentIdx + 1) % rates.size]
    }

    fun toggleDirectAudioMode() {
        _preferDirectAudio.value = !_preferDirectAudio.value
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showNotice(message: String) {
        _snackbarMessage.value = message
    }

    fun startNewConversation(
        category: MdCategory = MdCategory.GENERAL,
        navigateToDestination: MainDestination = MainDestination.CHAT
    ) {
        activeGenerationJob?.cancel()
        _streamState.value = StreamUiState.Idle
        _activeConversationId.value = null
        _selectedCategory.value = category
        _attachedBitmap.value = null
        _activeDestination.value = navigateToDestination
    }

    fun openConversation(conversation: Conversation) {
        activeGenerationJob?.cancel()
        _streamState.value = StreamUiState.Idle
        _activeConversationId.value = conversation.id
        _selectedCategory.value = conversation.resolvedCategory
        _attachedBitmap.value = null
        _activeDestination.value = MainDestination.CHAT
    }

    fun stopGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _streamState.value = StreamUiState.Idle
    }

    fun sendMessage(rawPrompt: String, explicitCategory: MdCategory? = null) {
        val prompt = rawPrompt.trim()
        val image = _attachedBitmap.value
        if (prompt.isEmpty() && image == null) return

        val effectivePrompt = prompt.ifEmpty {
            "Analyze this image concisely and tell me the key takeaways or action items."
        }
        val category = explicitCategory ?: inferCategory(effectivePrompt, _selectedCategory.value)
        _selectedCategory.value = category
        _attachedBitmap.value = null
        _activeDestination.value = MainDestination.CHAT

        launchAiTurn(
            displayUserMessage = effectivePrompt,
            aiPrompt = effectivePrompt,
            image = image,
            audioWavBytes = null,
            category = category,
            voiceMode = false,
            onReplyReady = null
        )
    }

    fun sendVoiceTranscript(transcript: String, onReplyReady: (String) -> Unit) {
        val clean = transcript.trim()
        if (clean.isEmpty()) return
        val category = inferCategory(clean, _selectedCategory.value)
        _selectedCategory.value = category

        launchAiTurn(
            displayUserMessage = clean,
            aiPrompt = clean,
            image = null,
            audioWavBytes = null,
            category = category,
            voiceMode = true,
            onReplyReady = onReplyReady
        )
    }

    fun sendVoiceAudio(wavBytes: ByteArray, onReplyReady: (String) -> Unit) {
        if (wavBytes.isEmpty()) return
        val category = _selectedCategory.value

        launchAiTurn(
            displayUserMessage = "[Voice message]",
            aiPrompt = "Listen carefully to the attached voice recording from the user. Respond directly as MD in the exact language and style the user spoke (English, Gujarati, Gujlish, or Hinglish).",
            image = null,
            audioWavBytes = wavBytes,
            category = category,
            voiceMode = true,
            onReplyReady = onReplyReady
        )
    }

    private fun launchAiTurn(
        displayUserMessage: String,
        aiPrompt: String,
        image: Bitmap?,
        audioWavBytes: ByteArray?,
        category: MdCategory,
        voiceMode: Boolean,
        onReplyReady: ((String) -> Unit)?
    ) {
        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            _streamState.value = StreamUiState.Thinking
            try {
                val existingHistory = (messagesState.value as? DataUiState.Success)?.data.orEmpty()
                val currentProfile = (profileState.value as? DataUiState.Success)?.data

                var convId = _activeConversationId.value
                var currentCount = existingHistory.size.toLong()
                if (convId.isNullOrBlank()) {
                    val title = if (audioWavBytes != null) {
                        "Voice Session"
                    } else {
                        deriveThreadTitle(displayUserMessage)
                    }
                    val createResult = repository.createConversation(
                        title = title,
                        category = category,
                        initialPreview = displayUserMessage
                    )
                    convId = createResult.getOrElse { err ->
                        _streamState.value = StreamUiState.Error(
                            err.localizedMessage ?: "Could not start thread."
                        )
                        return@launch
                    }
                    _activeConversationId.value = convId
                    currentCount = 0L
                }

                val userWriteResult = repository.appendMessage(
                    conversationId = convId,
                    role = "user",
                    content = displayUserMessage,
                    hasImageAttachment = image != null,
                    newMessageCount = currentCount + 1L,
                    updatedCategory = category
                )
                if (userWriteResult.isFailure) {
                    _streamState.value = StreamUiState.Error(
                        userWriteResult.exceptionOrNull()?.localizedMessage ?: "Failed to save message."
                    )
                    return@launch
                }

                val replyText = aiService.streamReply(
                    historyMessages = existingHistory,
                    userPrompt = aiPrompt,
                    attachedImage = image,
                    audioWavBytes = audioWavBytes,
                    profile = currentProfile,
                    categoryHint = category,
                    voiceMode = voiceMode,
                    onFirstReset = { _streamState.value = StreamUiState.Thinking },
                    onDelta = { partial -> _streamState.value = StreamUiState.Streaming(partial) }
                )

                if (replyText.isBlank()) {
                    _streamState.value = StreamUiState.Error("MD returned an empty response. Please retry.")
                    return@launch
                }

                val modelWriteResult = repository.appendMessage(
                    conversationId = convId,
                    role = "model",
                    content = replyText,
                    hasImageAttachment = false,
                    newMessageCount = currentCount + 2L
                )
                if (modelWriteResult.isFailure) {
                    _streamState.value = StreamUiState.Error(
                        modelWriteResult.exceptionOrNull()?.localizedMessage ?: "Reply received, but failed to save locally."
                    )
                } else {
                    _streamState.value = StreamUiState.Idle
                    onReplyReady?.invoke(replyText)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "MD response timed out after fallback", e)
                _streamState.value = StreamUiState.Error(
                    "Response timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "MD AI generation failed", e)
                _streamState.value = StreamUiState.Error(
                    e.localizedMessage ?: "Unable to reach MD right now."
                )
            }
        }
    }

    fun togglePin(conversation: Conversation) {
        viewModelScope.launch {
            val result = repository.togglePinConversation(conversation.id, !conversation.pinned)
            if (result.isFailure) {
                _snackbarMessage.value = "Could not update pin status."
            }
        }
    }

    fun renameConversation(conversationId: String, newTitle: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch {
            val result = repository.renameConversation(conversationId, newTitle)
            _snackbarMessage.value = if (result.isSuccess) "Thread renamed." else "Could not rename thread."
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            if (_activeConversationId.value == conversationId) {
                activeGenerationJob?.cancel()
                _activeConversationId.value = null
                _streamState.value = StreamUiState.Idle
            }
            val result = repository.deleteConversation(conversationId)
            _snackbarMessage.value = if (result.isSuccess) "Thread deleted." else "Could not delete thread."
        }
    }

    fun saveMessageAsBrief(title: String, content: String, category: MdCategory = _selectedCategory.value) {
        viewModelScope.launch {
            val result = repository.saveDraft(
                title = title,
                category = category,
                content = content,
                sourceConversationId = _activeConversationId.value.orEmpty()
            )
            _snackbarMessage.value = if (result.isSuccess) {
                "Saved to Briefs."
            } else {
                result.exceptionOrNull()?.localizedMessage ?: "Could not save brief."
            }
        }
    }

    fun updateDraft(draftId: String, title: String, category: MdCategory, content: String) {
        viewModelScope.launch {
            val result = repository.updateDraft(draftId, title, category, content)
            _snackbarMessage.value = if (result.isSuccess) "Brief updated." else "Could not update brief."
        }
    }

    fun deleteDraft(draftId: String) {
        viewModelScope.launch {
            val result = repository.deleteDraft(draftId)
            _snackbarMessage.value = if (result.isSuccess) "Brief removed." else "Could not remove brief."
        }
    }

    fun saveExecutiveProfile(
        displayName: String,
        businessName: String,
        goals: String,
        preferences: String,
        languageStyle: MdLanguageStyle
    ) {
        viewModelScope.launch {
            val result = repository.saveProfile(
                displayName = displayName,
                businessName = businessName,
                goals = goals,
                preferences = preferences,
                languageStyle = languageStyle
            )
            _snackbarMessage.value = if (result.isSuccess) {
                "Executive context saved locally. MD will apply it silently."
            } else {
                result.exceptionOrNull()?.localizedMessage ?: "Failed to save context."
            }
        }
    }

    private fun deriveThreadTitle(prompt: String): String {
        val cleaned = prompt
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (cleaned.length <= 46) cleaned else cleaned.take(43).trimEnd() + "..."
    }

    private fun inferCategory(prompt: String, current: MdCategory): MdCategory {
        if (current != MdCategory.GENERAL) return current
        val lower = prompt.lowercase()
        return when {
            listOf("email", "letter", "caption", "post", "speech", "bio", "lakhi", "draft").any { it in lower } ->
                MdCategory.WRITING
            listOf("compare", " vs ", "pros and cons", "analyze", "analysis", "calculate", "budget").any { it in lower } ->
                MdCategory.ANALYSIS
            listOf("code", "python", "kotlin", "javascript", "sql", "bug", "debug", "api", "script").any { it in lower } ->
                MdCategory.CODING
            listOf("translate", "gujarati", "hindi", "rewrite", "convert to english").any { it in lower } ->
                MdCategory.TRANSLATION
            listOf("proposal", "sop", "pricing", "strategy", "client", "pitch", "business").any { it in lower } ->
                MdCategory.BUSINESS
            listOf("agenda", "checklist", "to-do", "todo", "schedule", "plan", "meeting").any { it in lower } ->
                MdCategory.PRODUCTIVITY
            listOf("explain", "teach", "how does", "what is", "beginner").any { it in lower } ->
                MdCategory.LEARNING
            else -> MdCategory.GENERAL
        }
    }
}

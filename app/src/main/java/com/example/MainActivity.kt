package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.MdAiService
import com.example.data.MdDatabase
import com.example.data.MdLocalRepository
import com.example.firebase.configureAppCheck
import com.example.ui.DataUiState
import com.example.ui.MainDestination
import com.example.ui.MdViewModel
import com.example.ui.screens.BriefsScreen
import com.example.ui.screens.ChatDeskScreen
import com.example.ui.screens.ContextScreen
import com.example.ui.screens.ThreadsScreen
import com.example.ui.screens.VoiceAssistantScreen
import com.example.ui.theme.MdAssistantTheme
import com.example.voice.MdVoiceEngine
import com.example.voice.VoiceEngineState
import com.example.voice.VoiceInputLocale
import com.example.voice.VoicePhase

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE UI, ViewModels, or Firebase AI operations.
        configureAppCheck(this, intent)

        // STEP 2: Enable Edge-to-Edge layout
        enableEdgeToEdge()

        // STEP 3: Launch directly into MD Executive Desk & Voice Assistant (personal app, no sign-in)
        setContent {
            MdAssistantTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MdAppShell()
                }
            }
        }
    }
}

@Composable
private fun MdAppShell() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val voiceEngine = remember(context) { MdVoiceEngine(context, scope) }
    DisposableEffect(voiceEngine) {
        onDispose { voiceEngine.release() }
    }

    val viewModel: MdViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val db = MdDatabase.getInstance(app)
                MdViewModel(
                    repository = MdLocalRepository(db.mdDao()),
                    aiService = MdAiService()
                )
            }
        }
    )

    val destination by viewModel.activeDestination.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val streamState by viewModel.streamState.collectAsStateWithLifecycle()
    val attachedBitmap by viewModel.attachedBitmap.collectAsStateWithLifecycle()
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val conversationsState by viewModel.conversationsState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val savedDraftsState by viewModel.savedDraftsState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val voiceState by voiceEngine.state.collectAsStateWithLifecycle()
    val voiceLocale by viewModel.voiceLocale.collectAsStateWithLifecycle()
    val handsFreeLoop by viewModel.handsFreeLoop.collectAsStateWithLifecycle()
    val speechRate by viewModel.speechRate.collectAsStateWithLifecycle()
    val preferDirectAudio by viewModel.preferDirectAudio.collectAsStateWithLifecycle()

    // Stop active mic capture if user navigates away from Voice tab
    LaunchedEffect(destination) {
        if (destination != MainDestination.VOICE) {
            voiceEngine.cancelListening()
        }
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    BackHandler(enabled = destination != MainDestination.CHAT) {
        voiceEngine.stopSpeaking()
        voiceEngine.cancelListening()
        viewModel.selectDestination(MainDestination.CHAT)
    }

    val activeProfile = (profileState as? DataUiState.Success)?.data
    val activeConversationTitle = remember(conversationsState, activeConversationId) {
        val list = (conversationsState as? DataUiState.Success)?.data.orEmpty()
        list.firstOrNull { it.id == activeConversationId }?.title
    }

    fun startVoiceTurn() {
        voiceEngine.startListening(
            locale = voiceLocale,
            preferDirectAudio = preferDirectAudio,
            onTranscriptReady = { spoken ->
                viewModel.sendVoiceTranscript(spoken) { reply ->
                    voiceEngine.speak(
                        markdownText = reply,
                        speechRate = speechRate,
                        onFinished = {
                            if (viewModel.handsFreeLoop.value &&
                                viewModel.activeDestination.value == MainDestination.VOICE
                            ) {
                                startVoiceTurn()
                            }
                        }
                    )
                }
            },
            onAudioReady = { wavBytes ->
                viewModel.sendVoiceAudio(wavBytes) { reply ->
                    voiceEngine.speak(
                        markdownText = reply,
                        speechRate = speechRate,
                        onFinished = {
                            if (viewModel.handsFreeLoop.value &&
                                viewModel.activeDestination.value == MainDestination.VOICE
                            ) {
                                startVoiceTurn()
                            }
                        }
                    )
                }
            }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        if (useRail) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        MainDestination.entries.forEach { dest ->
                            val selected = destination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectDestination(dest) },
                                icon = {
                                    Icon(
                                        imageVector = destIcon(dest, selected),
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_rail_${dest.name.lowercase()}")
                            )
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        DestinationContent(
                            destination = destination,
                            viewModel = viewModel,
                            voiceEngine = voiceEngine,
                            voiceState = voiceState,
                            voiceLocale = voiceLocale,
                            handsFreeLoop = handsFreeLoop,
                            speechRate = speechRate,
                            preferDirectAudio = preferDirectAudio,
                            activeProfile = activeProfile,
                            activeConversationId = activeConversationId,
                            activeConversationTitle = activeConversationTitle,
                            selectedCategory = selectedCategory,
                            streamState = streamState,
                            attachedBitmap = attachedBitmap,
                            profileState = profileState,
                            conversationsState = conversationsState,
                            messagesState = messagesState,
                            savedDraftsState = savedDraftsState,
                            onStartVoiceTurn = ::startVoiceTurn
                        )
                    }
                }
            }
        } else {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp
                    ) {
                        MainDestination.entries.forEach { dest ->
                            val selected = destination == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectDestination(dest) },
                                icon = {
                                    Icon(
                                        imageVector = destIcon(dest, selected),
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_bar_${dest.name.lowercase()}")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    DestinationContent(
                        destination = destination,
                        viewModel = viewModel,
                        voiceEngine = voiceEngine,
                        voiceState = voiceState,
                        voiceLocale = voiceLocale,
                        handsFreeLoop = handsFreeLoop,
                        speechRate = speechRate,
                        preferDirectAudio = preferDirectAudio,
                        activeProfile = activeProfile,
                        activeConversationId = activeConversationId,
                        activeConversationTitle = activeConversationTitle,
                        selectedCategory = selectedCategory,
                        streamState = streamState,
                        attachedBitmap = attachedBitmap,
                        profileState = profileState,
                        conversationsState = conversationsState,
                        messagesState = messagesState,
                        savedDraftsState = savedDraftsState,
                        onStartVoiceTurn = ::startVoiceTurn
                    )
                }
            }
        }
    }
}

@Composable
private fun DestinationContent(
    destination: MainDestination,
    viewModel: MdViewModel,
    voiceEngine: MdVoiceEngine,
    voiceState: VoiceEngineState,
    voiceLocale: VoiceInputLocale,
    handsFreeLoop: Boolean,
    speechRate: Float,
    preferDirectAudio: Boolean,
    activeProfile: com.example.data.ExecutiveProfile?,
    activeConversationId: String?,
    activeConversationTitle: String?,
    selectedCategory: com.example.data.MdCategory,
    streamState: com.example.ui.StreamUiState,
    attachedBitmap: android.graphics.Bitmap?,
    profileState: DataUiState<com.example.data.ExecutiveProfile?>,
    conversationsState: DataUiState<List<com.example.data.Conversation>>,
    messagesState: DataUiState<List<com.example.data.ChatMessage>>,
    savedDraftsState: DataUiState<List<com.example.data.SavedDraft>>,
    onStartVoiceTurn: () -> Unit
) {
    when (destination) {
        MainDestination.CHAT -> {
            ChatDeskScreen(
                messagesState = messagesState,
                streamState = streamState,
                profile = activeProfile,
                activeTitle = activeConversationTitle,
                selectedCategory = selectedCategory,
                attachedBitmap = attachedBitmap,
                onSelectCategory = viewModel::selectCategory,
                onAttachBitmap = viewModel::setAttachedBitmap,
                onSendMessage = viewModel::sendMessage,
                onStopGeneration = viewModel::stopGeneration,
                onNewChat = {
                    voiceEngine.stopSpeaking()
                    viewModel.startNewConversation()
                },
                onSaveBrief = { title, content ->
                    viewModel.saveMessageAsBrief(title, content, selectedCategory)
                },
                onCopyNotice = viewModel::showNotice,
                isSpeakingAloud = voiceState.phase == VoicePhase.SPEAKING,
                onSpeakAloud = { text ->
                    voiceEngine.speak(markdownText = text, speechRate = speechRate)
                },
                onStopSpeaking = { voiceEngine.stopSpeaking() },
                onOpenVoiceMode = {
                    voiceEngine.stopSpeaking()
                    viewModel.selectDestination(MainDestination.VOICE)
                }
            )
        }

        MainDestination.VOICE -> {
            VoiceAssistantScreen(
                voiceState = voiceState,
                streamState = streamState,
                messagesState = messagesState,
                activeTitle = activeConversationTitle,
                selectedLocale = voiceLocale,
                handsFreeLoop = handsFreeLoop,
                speechRate = speechRate,
                preferDirectAudio = preferDirectAudio,
                onSelectLocale = viewModel::setVoiceLocale,
                onToggleHandsFree = viewModel::toggleHandsFreeLoop,
                onCycleSpeed = viewModel::cycleSpeechRate,
                onToggleDirectAudio = {
                    voiceEngine.clearError()
                    viewModel.toggleDirectAudioMode()
                },
                onStartListening = onStartVoiceTurn,
                onStopAndCommitListening = { voiceEngine.stopListeningAndCommit() },
                onStopAll = {
                    viewModel.stopGeneration()
                    voiceEngine.stopSpeaking()
                    voiceEngine.cancelListening()
                },
                onReplayLatest = { text ->
                    voiceEngine.speak(markdownText = text, speechRate = speechRate)
                },
                onNewVoiceSession = {
                    voiceEngine.stopSpeaking()
                    voiceEngine.cancelListening()
                    viewModel.startNewConversation(navigateToDestination = MainDestination.VOICE)
                },
                onOpenInDesk = {
                    voiceEngine.cancelListening()
                    viewModel.selectDestination(MainDestination.CHAT)
                },
                onSaveBrief = { title, content ->
                    viewModel.saveMessageAsBrief(title, content, selectedCategory)
                },
                onCopyNotice = viewModel::showNotice
            )
        }

        MainDestination.THREADS -> {
            ThreadsScreen(
                conversationsState = conversationsState,
                activeConversationId = activeConversationId,
                onOpenConversation = viewModel::openConversation,
                onNewConversation = { viewModel.startNewConversation() },
                onTogglePin = viewModel::togglePin,
                onRename = viewModel::renameConversation,
                onDelete = viewModel::deleteConversation
            )
        }

        MainDestination.BRIEFS -> {
            BriefsScreen(
                draftsState = savedDraftsState,
                onCreateDraft = { title, category, content ->
                    viewModel.saveMessageAsBrief(title, content, category)
                },
                onUpdateDraft = viewModel::updateDraft,
                onDeleteDraft = viewModel::deleteDraft,
                onCopyNotice = viewModel::showNotice
            )
        }

        MainDestination.CONTEXT -> {
            ContextScreen(
                profileState = profileState,
                onSaveProfile = viewModel::saveExecutiveProfile
            )
        }
    }
}

private fun destIcon(destination: MainDestination, selected: Boolean): ImageVector = when (destination) {
    MainDestination.CHAT -> if (selected) Icons.Filled.EditNote else Icons.Outlined.EditNote
    MainDestination.VOICE -> if (selected) Icons.Filled.Mic else Icons.Outlined.MicNone
    MainDestination.THREADS -> if (selected) Icons.Filled.Forum else Icons.Outlined.Forum
    MainDestination.BRIEFS -> if (selected) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder
    MainDestination.CONTEXT -> if (selected) Icons.Filled.Tune else Icons.Outlined.Tune
}

package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.ChatMessage
import com.example.ui.DataUiState
import com.example.ui.StreamUiState
import com.example.ui.components.MdMarkdownContent
import com.example.voice.VoiceCaptureMode
import com.example.voice.VoiceEngineState
import com.example.voice.VoiceInputLocale
import com.example.voice.VoicePhase
import java.util.Locale

@Composable
fun VoiceAssistantScreen(
    voiceState: VoiceEngineState,
    streamState: StreamUiState,
    messagesState: DataUiState<List<ChatMessage>>,
    activeTitle: String?,
    selectedLocale: VoiceInputLocale,
    handsFreeLoop: Boolean,
    speechRate: Float,
    preferDirectAudio: Boolean,
    onSelectLocale: (VoiceInputLocale) -> Unit,
    onToggleHandsFree: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleDirectAudio: () -> Unit,
    onStartListening: () -> Unit,
    onStopAndCommitListening: () -> Unit,
    onStopAll: () -> Unit,
    onReplayLatest: (String) -> Unit,
    onNewVoiceSession: () -> Unit,
    onOpenInDesk: () -> Unit,
    onSaveBrief: (String, String) -> Unit,
    onCopyNotice: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            permissionDeniedOnce = false
            onStartListening()
        } else {
            permissionDeniedOnce = true
        }
    }

    val messages = (messagesState as? DataUiState.Success)?.data.orEmpty()
    val latestUserText = messages.lastOrNull { it.isUserMessage }?.content
    val latestModelText = when (streamState) {
        is StreamUiState.Streaming -> streamState.partialText
        else -> messages.lastOrNull { !it.isUserMessage }?.content
    }

    val isThinking = streamState is StreamUiState.Thinking
    val isStreaming = streamState is StreamUiState.Streaming
    val isListening = voiceState.phase == VoicePhase.LISTENING || voiceState.phase == VoicePhase.RECORDING_AUDIO
    val isSpeaking = voiceState.phase == VoicePhase.SPEAKING

    val handleOrbTap: () -> Unit = {
        when {
            !hasMicPermission -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            voiceState.phase == VoicePhase.RECORDING_AUDIO -> onStopAndCommitListening()
            voiceState.phase == VoicePhase.LISTENING -> onStopAndCommitListening()
            isThinking || isStreaming -> onStopAll()
            isSpeaking -> {
                // Barge-in: interrupt MD speaking and start listening immediately
                onStopAll()
                onStartListening()
            }
            else -> onStartListening()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "MD Voice",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = activeTitle?.takeIf { it.isNotBlank() }
                                ?: "Speak in English, ગુજરાતી, or Hinglish",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (messages.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onOpenInDesk)
                                    .testTag("voice_open_desk_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.OpenInNew,
                                        contentDescription = "View in Desk",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Desk",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onNewVoiceSession)
                                    .testTag("voice_new_session_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "New voice session",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "New",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Listening language chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VoiceInputLocale.entries.forEach { loc ->
                    FilterChip(
                        selected = selectedLocale == loc,
                        onClick = { onSelectLocale(loc) },
                        label = { Text(loc.label, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("voice_locale_${loc.name.lowercase()}")
                    )
                }
            }

            // Permission rationale banner if user previously denied mic
            if (!hasMicPermission && permissionDeniedOnce) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Microphone permission is needed to talk with MD.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                        ) {
                            Text("Allow Mic")
                        }
                    }
                }
            }

            // Centerpiece Animated Acoustic Voice Orb
            VoiceAcousticOrb(
                phase = voiceState.phase,
                isThinking = isThinking,
                isStreaming = isStreaming,
                amplitude = voiceState.amplitude,
                onClick = handleOrbTap
            )

            // Status headline & live caption
            val statusHeadline = when {
                voiceState.phase == VoicePhase.RECORDING_AUDIO -> "Recording voice — tap orb to send"
                voiceState.phase == VoicePhase.LISTENING -> "Listening..."
                isThinking -> "MD is thinking..."
                isStreaming -> "MD is replying..."
                isSpeaking -> "MD is speaking — tap orb to interrupt"
                else -> "Tap the orb and speak to MD"
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = statusHeadline,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                val liveCaption = when {
                    voiceState.partialTranscript.isNotBlank() && isListening -> voiceState.partialTranscript
                    !latestUserText.isNullOrBlank() -> "You: $latestUserText"
                    else -> "Try: \"Mane client mate payment reminder draft kari aapo\" or \"Summarize my week's priorities\""
                }
                Text(
                    text = liveCaption,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }

            // Voice engine or AI error banner
            val activeError = voiceState.error ?: (streamState as? StreamUiState.Error)?.message
            if (!activeError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = activeError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Latest MD Spoken Response Card
            if (!latestModelText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isSpeaking || isStreaming) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isSpeaking) "MD · SPEAKING" else "MD RESPONSE",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.secondary
                            )
                            if (isSpeaking) {
                                TextButton(onClick = onStopAll) {
                                    Icon(Icons.Default.Stop, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Stop", style = MaterialTheme.typography.labelMedium)
                                }
                            } else if (!isStreaming) {
                                TextButton(
                                    onClick = { onReplayLatest(latestModelText) },
                                    modifier = Modifier.testTag("voice_replay_button")
                                ) {
                                    Icon(Icons.Outlined.VolumeUp, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Replay", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        MdMarkdownContent(
                            markdown = latestModelText,
                            onCopyFeedback = onCopyNotice
                        )

                        if (!isStreaming) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(latestModelText))
                                        onCopyNotice("Response copied.")
                                    }
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy", style = MaterialTheme.typography.labelMedium)
                                }
                                TextButton(
                                    onClick = {
                                        val title = latestModelText.lineSequence()
                                            .firstOrNull { it.isNotBlank() }
                                            ?.replace(Regex("^[#*\\-\\s]+"), "")
                                            ?.take(60)
                                            ?.ifBlank { "MD Voice Brief" }
                                            ?: "MD Voice Brief"
                                        onSaveBrief(title, latestModelText)
                                    }
                                ) {
                                    Icon(Icons.Outlined.BookmarkBorder, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save Brief", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Executive Voice Controls Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = handsFreeLoop,
                        onClick = onToggleHandsFree,
                        leadingIcon = {
                            Icon(Icons.Outlined.AllInclusive, null, Modifier.size(16.dp))
                        },
                        label = { Text("Hands-Free") },
                        modifier = Modifier.testTag("voice_hands_free_toggle")
                    )

                    FilterChip(
                        selected = false,
                        onClick = onCycleSpeed,
                        leadingIcon = {
                            Icon(Icons.Outlined.Speed, null, Modifier.size(16.dp))
                        },
                        label = { Text(String.format(Locale.US, "%.2gx", speechRate)) },
                        modifier = Modifier.testTag("voice_speed_toggle")
                    )

                    val isDirectAudio = preferDirectAudio || voiceState.captureMode == VoiceCaptureMode.DIRECT_AUDIO
                    FilterChip(
                        selected = isDirectAudio,
                        onClick = onToggleDirectAudio,
                        leadingIcon = {
                            Icon(Icons.Outlined.Hearing, null, Modifier.size(16.dp))
                        },
                        label = { Text(if (isDirectAudio) "Direct AI Audio" else "Live Captions") },
                        modifier = Modifier.testTag("voice_capture_mode_toggle")
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceAcousticOrb(
    phase: VoicePhase,
    isThinking: Boolean,
    isStreaming: Boolean,
    amplitude: Float,
    onClick: () -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val accentColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error

    val activeListening = phase == VoicePhase.LISTENING || phase == VoicePhase.RECORDING_AUDIO
    val activeSpeaking = phase == VoicePhase.SPEAKING

    val smoothAmp by animateFloatAsState(
        targetValue = if (activeListening) amplitude.coerceIn(0.08f, 1f) else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 320f),
        label = "voice_amplitude"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "orb_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse_value"
    )

    val ringColor = when {
        activeListening -> accentColor
        activeSpeaking -> tertiaryColor
        isThinking || isStreaming -> primaryColor
        else -> primaryColor.copy(alpha = 0.45f)
    }

    val coreColor = when {
        activeListening -> accentColor
        isThinking || isStreaming -> primaryColor
        activeSpeaking -> primaryColor
        else -> primaryColor
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(216.dp)
            .padding(8.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val maxRadius = size.minDimension / 2f
            val baseRadius = maxRadius * 0.52f

            val dynamicBoost = when {
                activeListening -> smoothAmp * (maxRadius * 0.42f)
                activeSpeaking -> (0.35f + pulse * 0.45f) * (maxRadius * 0.34f)
                isThinking || isStreaming -> (0.2f + pulse * 0.35f) * (maxRadius * 0.28f)
                else -> pulse * (maxRadius * 0.08f)
            }

            // Outer atmospheric glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringColor.copy(alpha = 0.28f),
                        ringColor.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    radius = (baseRadius + dynamicBoost + 24f).coerceAtMost(maxRadius)
                ),
                radius = (baseRadius + dynamicBoost + 24f).coerceAtMost(maxRadius)
            )

            // Outer acoustic harmonic ring
            drawCircle(
                color = ringColor.copy(alpha = if (activeListening || activeSpeaking) 0.48f else 0.22f),
                radius = (baseRadius + dynamicBoost * 0.9f).coerceAtMost(maxRadius - 4f),
                style = Stroke(width = 2.5f)
            )

            // Inner acoustic ring
            drawCircle(
                color = ringColor.copy(alpha = if (activeListening || activeSpeaking) 0.72f else 0.35f),
                radius = (baseRadius + dynamicBoost * 0.45f).coerceAtMost(maxRadius - 12f),
                style = Stroke(width = 3.5f)
            )
        }

        Surface(
            shape = CircleShape,
            color = coreColor,
            shadowElevation = 10.dp,
            border = BorderStroke(
                width = 2.dp,
                color = if (activeListening) Color.White.copy(alpha = 0.7f) else accentColor.copy(alpha = 0.7f)
            ),
            modifier = Modifier
                .size(104.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .testTag("voice_orb_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                val icon = when {
                    activeListening -> Icons.Default.Stop
                    activeSpeaking -> Icons.Default.GraphicEq
                    isThinking || isStreaming -> Icons.Default.Stop
                    else -> Icons.Default.Mic
                }
                Icon(
                    imageVector = icon,
                    contentDescription = stringResource(R.string.cd_voice_mic),
                    tint = if (activeListening) Color.White else MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(40.dp)
                )
            }
        }
    }
}

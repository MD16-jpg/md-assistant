package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.sqrt

private const val TAG = "MdVoiceEngine"
private const val SAMPLE_RATE = 16_000

enum class VoiceInputLocale(val label: String, val bcp47: String) {
    AUTO_INDIA("Auto / EN", "en-IN"),
    GUJARATI("ગુજરાતી", "gu-IN"),
    HINDI("हिन्दी", "hi-IN"),
    ENGLISH_US("English", "en-US")
}

enum class VoiceCaptureMode {
    SPEECH_RECOGNIZER,
    DIRECT_AUDIO
}

enum class VoicePhase {
    IDLE,
    LISTENING,
    RECORDING_AUDIO,
    SPEAKING
}

data class VoiceEngineState(
    val phase: VoicePhase = VoicePhase.IDLE,
    val captureMode: VoiceCaptureMode = VoiceCaptureMode.SPEECH_RECOGNIZER,
    val partialTranscript: String = "",
    val amplitude: Float = 0f,
    val isTtsReady: Boolean = false,
    val error: String? = null
)

class MdVoiceEngine(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var audioRecord: AudioRecord? = null
    private var recordJob: Job? = null
    private var pcmBuffer: ByteArrayOutputStream? = null

    private var onFinalTranscriptCallback: ((String) -> Unit)? = null
    private var onFinalAudioCallback: ((ByteArray) -> Unit)? = null
    private var onSpeechFinishedCallback: (() -> Unit)? = null

    private val _state = MutableStateFlow(
        VoiceEngineState(
            captureMode = if (SpeechRecognizer.isRecognitionAvailable(context)) {
                VoiceCaptureMode.SPEECH_RECOGNIZER
            } else {
                VoiceCaptureMode.DIRECT_AUDIO
            }
        )
    )
    val state: StateFlow<VoiceEngineState> = _state.asStateFlow()

    init {
        initTextToSpeech()
    }

    private fun initTextToSpeech() {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                val ready = status == TextToSpeech.SUCCESS
                if (ready) {
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _state.value = _state.value.copy(phase = VoicePhase.SPEAKING, error = null)
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.post {
                                if (_state.value.phase == VoicePhase.SPEAKING) {
                                    _state.value = _state.value.copy(phase = VoicePhase.IDLE, amplitude = 0f)
                                }
                                onSpeechFinishedCallback?.invoke()
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post {
                                if (_state.value.phase == VoicePhase.SPEAKING) {
                                    _state.value = _state.value.copy(phase = VoicePhase.IDLE, amplitude = 0f)
                                }
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            mainHandler.post {
                                if (_state.value.phase == VoicePhase.SPEAKING) {
                                    _state.value = _state.value.copy(phase = VoicePhase.IDLE, amplitude = 0f)
                                }
                            }
                        }
                    })
                }
                _state.value = _state.value.copy(isTtsReady = ready)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize TextToSpeech", e)
        }
    }

    fun startListening(
        locale: VoiceInputLocale,
        preferDirectAudio: Boolean = false,
        onTranscriptReady: (String) -> Unit,
        onAudioReady: (ByteArray) -> Unit
    ) {
        stopSpeaking()
        onFinalTranscriptCallback = onTranscriptReady
        onFinalAudioCallback = onAudioReady
        _state.value = _state.value.copy(error = null, partialTranscript = "")

        val canUseRecognizer = !preferDirectAudio && SpeechRecognizer.isRecognitionAvailable(context)
        if (canUseRecognizer) {
            startSpeechRecognizer(locale)
        } else {
            startDirectAudioRecording()
        }
    }

    private fun startSpeechRecognizer(locale: VoiceInputLocale) {
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
                speechRecognizer = recognizer

                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _state.value = _state.value.copy(
                            phase = VoicePhase.LISTENING,
                            captureMode = VoiceCaptureMode.SPEECH_RECOGNIZER,
                            error = null
                        )
                    }

                    override fun onBeginningOfSpeech() = Unit

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        _state.value = _state.value.copy(amplitude = normalized)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        _state.value = _state.value.copy(amplitude = 0.1f)
                    }

                    override fun onError(error: Int) {
                        Log.w(TAG, "SpeechRecognizer error code=$error")
                        val fallbackToAudio = error == SpeechRecognizer.ERROR_CLIENT ||
                            error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                            error == SpeechRecognizer.ERROR_NETWORK ||
                            error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                            error == SpeechRecognizer.ERROR_SERVER
                        if (fallbackToAudio) {
                            _state.value = _state.value.copy(
                                captureMode = VoiceCaptureMode.DIRECT_AUDIO,
                                phase = VoicePhase.IDLE,
                                amplitude = 0f,
                                error = "Switching to direct AI audio capture — tap mic to speak."
                            )
                            return
                        }
                        val friendly = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that. Tap the orb and speak clearly."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                            SpeechRecognizer.ERROR_AUDIO -> "Microphone audio could not be captured."
                            else -> "Could not recognize speech (code $error). Try again."
                        }
                        _state.value = _state.value.copy(
                            phase = VoicePhase.IDLE,
                            amplitude = 0f,
                            error = friendly
                        )
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val best = matches?.firstOrNull()?.trim().orEmpty()
                        _state.value = _state.value.copy(
                            phase = VoicePhase.IDLE,
                            amplitude = 0f,
                            partialTranscript = best
                        )
                        if (best.isNotEmpty()) {
                            onFinalTranscriptCallback?.invoke(best)
                        } else {
                            _state.value = _state.value.copy(error = "Didn't catch that. Tap to speak again.")
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotEmpty()) {
                            _state.value = _state.value.copy(partialTranscript = partial)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.bcp47)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale.bcp47)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }

                _state.value = _state.value.copy(
                    phase = VoicePhase.LISTENING,
                    captureMode = VoiceCaptureMode.SPEECH_RECOGNIZER,
                    error = null
                )
                recognizer.startListening(intent)
            } catch (e: Exception) {
                Log.e(TAG, "SpeechRecognizer startup failed; falling back to direct audio", e)
                startDirectAudioRecording()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startDirectAudioRecording() {
        stopDirectAudioRecording(deliverAudio = false)
        try {
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
                _state.value = _state.value.copy(
                    phase = VoicePhase.IDLE,
                    error = "Microphone hardware is unavailable on this device."
                )
                return
            }

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                _state.value = _state.value.copy(
                    phase = VoicePhase.IDLE,
                    error = "Could not initialize microphone recorder."
                )
                return
            }

            audioRecord = recorder
            val output = ByteArrayOutputStream()
            pcmBuffer = output
            recorder.startRecording()

            _state.value = _state.value.copy(
                phase = VoicePhase.RECORDING_AUDIO,
                captureMode = VoiceCaptureMode.DIRECT_AUDIO,
                partialTranscript = "Listening directly... tap orb when finished",
                error = null
            )

            recordJob = scope.launch(Dispatchers.IO) {
                val chunk = ShortArray(minBuf / 2)
                val byteBuf = ByteBuffer.allocate(chunk.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                while (isActive) {
                    val read = recorder.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        byteBuf.clear()
                        for (i in 0 until read) {
                            val s = chunk[i]
                            sumSq += s.toDouble() * s.toDouble()
                            byteBuf.putShort(s)
                        }
                        synchronized(output) {
                            // Keep audio well under 20MB inline limit (~45s max)
                            if (output.size() < 1_500_000) {
                                output.write(byteBuf.array(), 0, read * 2)
                            }
                        }
                        val rms = sqrt(sumSq / read) / 10_000.0
                        _state.value = _state.value.copy(amplitude = rms.toFloat().coerceIn(0f, 1f))
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "AudioRecord failed", e)
            _state.value = _state.value.copy(
                phase = VoicePhase.IDLE,
                amplitude = 0f,
                error = e.localizedMessage ?: "Failed to start microphone recording."
            )
        }
    }

    fun stopListeningAndCommit() {
        when (_state.value.phase) {
            VoicePhase.LISTENING -> {
                mainHandler.post {
                    try {
                        speechRecognizer?.stopListening()
                    } catch (_: Exception) {
                    }
                }
            }

            VoicePhase.RECORDING_AUDIO -> {
                stopDirectAudioRecording(deliverAudio = true)
            }

            else -> Unit
        }
    }

    fun cancelListening() {
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }
        stopDirectAudioRecording(deliverAudio = false)
        _state.value = _state.value.copy(
            phase = VoicePhase.IDLE,
            amplitude = 0f,
            partialTranscript = ""
        )
    }

    private fun stopDirectAudioRecording(deliverAudio: Boolean) {
        recordJob?.cancel()
        recordJob = null
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null

        val rawPcm = pcmBuffer?.let { buf ->
            synchronized(buf) { buf.toByteArray() }
        }
        pcmBuffer = null

        _state.value = _state.value.copy(phase = VoicePhase.IDLE, amplitude = 0f)

        if (deliverAudio && rawPcm != null && rawPcm.size > 3200) {
            val wav = wrapPcmAsWav(rawPcm, SAMPLE_RATE)
            onFinalAudioCallback?.invoke(wav)
        } else if (deliverAudio) {
            _state.value = _state.value.copy(error = "Recording was too short. Tap the orb and speak.")
        }
    }

    fun speak(
        markdownText: String,
        speechRate: Float = 1.0f,
        onFinished: (() -> Unit)? = null
    ) {
        val engine = tts
        if (engine == null || !_state.value.isTtsReady) {
            onFinished?.invoke()
            return
        }
        val cleanText = stripMarkdownForSpeech(markdownText)
        if (cleanText.isBlank()) {
            onFinished?.invoke()
            return
        }
        onSpeechFinishedCallback = onFinished

        val detectedLocale = detectSpeechLocale(cleanText)
        val langResult = engine.setLanguage(detectedLocale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale("en", "IN"))
        }
        engine.setSpeechRate(speechRate.coerceIn(0.75f, 1.5f))
        engine.setPitch(1.0f)

        // Split into safe chunks under TTS max length (~3500 chars)
        val chunks = chunkSpeechText(cleanText, maxLen = 1200)
        chunks.forEachIndexed { index, part ->
            val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val uttId = if (index == chunks.lastIndex) {
                "md_final_${UUID.randomUUID()}"
            } else {
                "md_part_${index}_${UUID.randomUUID()}"
            }
            engine.speak(part, mode, null, uttId)
        }
        _state.value = _state.value.copy(phase = VoicePhase.SPEAKING, error = null)
    }

    fun stopSpeaking() {
        onSpeechFinishedCallback = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        if (_state.value.phase == VoicePhase.SPEAKING) {
            _state.value = _state.value.copy(phase = VoicePhase.IDLE, amplitude = 0f)
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    fun release() {
        stopSpeaking()
        cancelListening()
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                speechRecognizer = null
            } catch (_: Exception) {
            }
        }
        try {
            tts?.shutdown()
            tts = null
        } catch (_: Exception) {
        }
    }

    companion object {
        fun detectSpeechLocale(text: String): Locale {
            var gujaratiCount = 0
            var devanagariCount = 0
            for (ch in text) {
                when (ch.code) {
                    in 0x0A80..0x0AFF -> gujaratiCount++
                    in 0x0900..0x097F -> devanagariCount++
                }
            }
            return when {
                gujaratiCount >= 4 && gujaratiCount >= devanagariCount -> Locale("gu", "IN")
                devanagariCount >= 4 -> Locale("hi", "IN")
                else -> Locale("en", "IN")
            }
        }

        fun stripMarkdownForSpeech(markdown: String): String {
            // Keep copyable email/message blocks readable without reading backticks
            val withoutFenceMarkers = markdown.replace(Regex("```[a-zA-Z0-9_-]*"), "")
            val lines = withoutFenceMarkers.lines().mapNotNull { rawLine ->
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                // Skip pure table separator lines like |---|---|
                if (trimmed.startsWith("|") && trimmed.replace("|", "").replace("-", "").replace(":", "").isBlank()) {
                    return@mapNotNull null
                }
                val cleaned = trimmed
                    .replace(Regex("^#{1,6}\\s+"), "")
                    .replace(Regex("^[\\-*•]\\s+"), "")
                    .replace("**", "")
                    .replace("__", "")
                    .replace("`", "")
                    .replace("|", ", ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                cleaned.takeIf { it.isNotEmpty() }
            }
            return lines.joinToString(". ").replace("..", ".")
        }

        private fun chunkSpeechText(text: String, maxLen: Int): List<String> {
            if (text.length <= maxLen) return listOf(text)
            val result = mutableListOf<String>()
            var remaining = text
            while (remaining.length > maxLen) {
                val cut = remaining.lastIndexOf('.', maxLen)
                    .takeIf { it > maxLen / 2 }
                    ?: remaining.lastIndexOf(' ', maxLen).takeIf { it > maxLen / 2 }
                    ?: maxLen
                result.add(remaining.substring(0, cut + 1).trim())
                remaining = remaining.substring(cut + 1).trim()
            }
            if (remaining.isNotEmpty()) result.add(remaining)
            return result
        }

        private fun wrapPcmAsWav(pcmData: ByteArray, sampleRate: Int): ByteArray {
            val totalDataLen = pcmData.size + 36
            val byteRate = sampleRate * 2 // 16-bit mono
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(totalDataLen)
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16) // PCM chunk size
                putShort(1) // PCM format
                putShort(1) // Mono
                putInt(sampleRate)
                putInt(byteRate)
                putShort(2) // Block align
                putShort(16) // Bits per sample
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(pcmData.size)
            }.array()
            return header + pcmData
        }
    }
}

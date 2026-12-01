package com.example.ui.component

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

enum class VoiceLanguageOption(
    val shortLabel: String,
    val displayName: String,
    val localeTag: String
) {
    AUTO("Auto", "Auto (EN/BN/HI/UR)", ""),
    ENGLISH("EN", "English", "en-US"),
    BANGLA("বাংলা", "Bangla", "bn-BD"),
    HINDI("हिन्दी", "Hindi", "hi-IN"),
    URDU("اردو", "Urdu (PK)", "ur-PK")
}

@Stable
class VoiceInputController(private val context: Context) {
    var isListening by mutableStateOf(false)
        private set

    var selectedLanguage by mutableStateOf(VoiceLanguageOption.AUTO)
        private set

    var committedTranscript by mutableStateOf("")
        private set

    var partialTranscript by mutableStateOf("")
        private set

    var rmsDb by mutableFloatStateOf(0f)
        private set

    var statusMessage by mutableStateOf<String?>(null)
        private set

    val combinedTranscript: String
        get() = listOf(committedTranscript, partialTranscript)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var shouldKeepListening = false

    private val restartRunnable = Runnable {
        if (shouldKeepListening) {
            beginRecognitionSession()
        }
    }

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening() {
        if (!isAvailable()) {
            statusMessage = "Speech recognition service is unavailable on this device."
            isListening = false
            return
        }
        statusMessage = null
        committedTranscript = ""
        partialTranscript = ""
        shouldKeepListening = true
        isListening = true
        mainHandler.removeCallbacks(restartRunnable)
        beginRecognitionSession()
    }

    fun switchLanguage(language: VoiceLanguageOption) {
        selectedLanguage = language
        if (isListening) {
            // Preserve anything spoken so far and restart recognizer in chosen language
            val partial = partialTranscript.trim()
            if (partial.isNotBlank()) {
                committedTranscript = listOf(committedTranscript, partial)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                partialTranscript = ""
            }
            mainHandler.removeCallbacks(restartRunnable)
            mainHandler.post {
                speechRecognizer?.cancel()
                if (shouldKeepListening) {
                    mainHandler.postDelayed(restartRunnable, 120L)
                }
            }
        }
    }

    /**
     * Stops listening and returns whatever speech was captured so far so the user
     * can review and edit it in the input box.
     */
    fun stopForEditing(): String {
        val captured = combinedTranscript
        stopInternal()
        return captured
    }

    /**
     * Stops listening and returns captured speech to be sent immediately.
     */
    fun stopAndConsumeForSend(): String {
        val captured = combinedTranscript
        stopInternal()
        return captured
    }

    fun dispose() {
        shouldKeepListening = false
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.post {
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
        }
        isListening = false
    }

    private fun stopInternal() {
        shouldKeepListening = false
        mainHandler.removeCallbacks(restartRunnable)
        isListening = false
        rmsDb = 0f
        committedTranscript = ""
        partialTranscript = ""
        mainHandler.post {
            runCatching { speechRecognizer?.stopListening() }
            runCatching { speechRecognizer?.cancel() }
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        val existing = speechRecognizer
        if (existing != null) return existing
        return SpeechRecognizer.createSpeechRecognizer(context).also { created ->
            created.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    statusMessage = null
                }

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    rmsDb = rmsdB.coerceIn(0f, 12f)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    if (!shouldKeepListening) return
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                            // Promote partial text if any and keep listening across natural pauses
                            promotePartialToCommitted()
                            mainHandler.removeCallbacks(restartRunnable)
                            mainHandler.postDelayed(restartRunnable, 150L)
                        }
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                            mainHandler.removeCallbacks(restartRunnable)
                            mainHandler.postDelayed(restartRunnable, 300L)
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            statusMessage = "Microphone permission is required."
                            shouldKeepListening = false
                            isListening = false
                        }
                        else -> {
                            promotePartialToCommitted()
                            statusMessage = "Voice capture paused. Tap Stop to edit or Mic to retry."
                            shouldKeepListening = false
                            isListening = false
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    if (best.isNotBlank()) {
                        committedTranscript = listOf(committedTranscript, best)
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                            .trim()
                    }
                    partialTranscript = ""
                    if (shouldKeepListening) {
                        mainHandler.removeCallbacks(restartRunnable)
                        mainHandler.postDelayed(restartRunnable, 120L)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotBlank()) {
                        partialTranscript = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            speechRecognizer = created
        }
    }

    private fun promotePartialToCommitted() {
        val partial = partialTranscript.trim()
        if (partial.isNotBlank()) {
            committedTranscript = listOf(committedTranscript, partial)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .trim()
            partialTranscript = ""
        }
    }

    private fun beginRecognitionSession() {
        mainHandler.post {
            if (!shouldKeepListening) return@post
            runCatching {
                val recognizer = ensureRecognizer()
                val intent = buildRecognizerIntent(selectedLanguage)
                recognizer.startListening(intent)
            }.onFailure {
                statusMessage = "Unable to start speech recognition."
                shouldKeepListening = false
                isListening = false
            }
        }
    }

    private fun buildRecognizerIntent(language: VoiceLanguageOption): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)

            val primaryLocale = if (language == VoiceLanguageOption.AUTO) {
                val sysTag = Locale.getDefault().toLanguageTag()
                val supportedPrefixes = listOf("en", "bn", "hi", "ur")
                if (supportedPrefixes.any { sysTag.startsWith(it, ignoreCase = true) }) sysTag else "en-US"
            } else {
                language.localeTag
            }

            putExtra(RecognizerIntent.EXTRA_LANGUAGE, primaryLocale)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, primaryLocale)
            putExtra(
                "android.speech.extra.SUPPORTED_LANGUAGES",
                arrayListOf("en-US", "bn-BD", "hi-IN", "ur-PK")
            )

            if (language == VoiceLanguageOption.AUTO && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,
                    arrayListOf("en-US", "bn-BD", "hi-IN", "ur-PK")
                )
            }
        }
    }
}

@Composable
fun rememberVoiceInputController(): VoiceInputController {
    val context = LocalContext.current.applicationContext
    val controller = remember(context) { VoiceInputController(context) }
    DisposableEffect(controller) {
        onDispose {
            controller.dispose()
        }
    }
    return controller
}

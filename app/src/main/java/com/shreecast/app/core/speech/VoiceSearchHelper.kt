package com.shreecast.app.core.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.shreecast.app.core.common.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

sealed interface VoiceSearchState {
    data object Idle : VoiceSearchState
    data class Listening(
        val partialText: String = "",
        val rmsDb: Float = 0f
    ) : VoiceSearchState
    data class Result(val text: String) : VoiceSearchState
    data class Error(val message: String) : VoiceSearchState
}

/**
 * Lifecycle-safe wrapper around Android SpeechRecognizer with Main-thread enforcement,
 * real-time partial transcription, meaningful error messages, and RecognizerIntent fallback.
 */
class VoiceSearchHelper(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null

    private val _state = MutableStateFlow<VoiceSearchState>(VoiceSearchState.Idle)
    val state: StateFlow<VoiceSearchState> = _state.asStateFlow()

    fun isInlineRecognitionAvailable(): Boolean {
        return runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }.getOrDefault(false)
    }

    fun startListening(onResultText: (String) -> Unit) {
        mainHandler.post {
            if (!isInlineRecognitionAvailable()) {
                _state.value = VoiceSearchState.Error(
                    "Speech recognition service unavailable on this device."
                )
                return@post
            }

            destroyInternal()

            try {
                val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
                recognizer = sr
                _state.value = VoiceSearchState.Listening()

                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _state.value = VoiceSearchState.Listening()
                    }

                    override fun onBeginningOfSpeech() = Unit

                    override fun onRmsChanged(rmsdB: Float) {
                        val current = _state.value
                        if (current is VoiceSearchState.Listening) {
                            _state.value = current.copy(rmsDb = rmsdB)
                        }
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() = Unit

                    override fun onError(error: Int) {
                        val msg = mapSpeechError(error)
                        AppLogger.w("VoiceSearchHelper", "SpeechRecognizer error=$error ($msg)")
                        destroyInternal()
                        _state.value = VoiceSearchState.Error(msg)
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val best = matches?.firstOrNull { it.isNotBlank() }?.trim()
                        destroyInternal()
                        if (best != null) {
                            _state.value = VoiceSearchState.Result(best)
                            onResultText(best)
                        } else {
                            _state.value = VoiceSearchState.Error("Didn't catch that. Please try speaking again.")
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull { it.isNotBlank() }
                            ?.trim()
                        if (!partial.isNullOrEmpty()) {
                            val current = _state.value
                            if (current is VoiceSearchState.Listening) {
                                _state.value = current.copy(partialText = partial)
                            }
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                }
                sr.startListening(intent)
            } catch (e: Exception) {
                AppLogger.e("VoiceSearchHelper", "Failed starting SpeechRecognizer", e)
                destroyInternal()
                _state.value = VoiceSearchState.Error("Could not start microphone voice recognition.")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            runCatching { recognizer?.stopListening() }
        }
    }

    fun resetState() {
        mainHandler.post {
            destroyInternal()
            _state.value = VoiceSearchState.Idle
        }
    }

    fun destroy() {
        mainHandler.post {
            destroyInternal()
            _state.value = VoiceSearchState.Idle
        }
    }

    private fun destroyInternal() {
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    companion object {
        fun createFallbackRecognizerIntent(prompt: String = "Speak video title to search"): Intent {
            return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            }
        }

        private fun mapSpeechError(errorCode: Int): String {
            return when (errorCode) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone."
                SpeechRecognizer.ERROR_CLIENT -> "Speech recognition cancelled."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required for voice search."
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during voice recognition."
                SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized. Speak clearly and try again."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Voice recognizer is busy. Please wait a moment."
                SpeechRecognizer.ERROR_SERVER -> "Speech recognition server error. Try again."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the microphone and speak."
                else -> "Voice search failed (code $errorCode)."
            }
        }
    }
}

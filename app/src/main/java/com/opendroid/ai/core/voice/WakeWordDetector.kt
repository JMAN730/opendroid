package com.opendroid.ai.core.voice

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer

/** Silence ends a healthy recognition session. Only repeated service failures need backoff. */
internal class WakeWordRetry {
    private var nextDelayMs = NORMAL_DELAY_MS

    fun reset() {
        nextDelayMs = NORMAL_DELAY_MS
    }

    fun delayAfter(error: Int? = null): Long {
        if (error == null || error == SpeechRecognizer.ERROR_NO_MATCH ||
            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        ) {
            reset()
            return NORMAL_DELAY_MS
        }
        val delay = nextDelayMs
        nextDelayMs = (delay * 2).coerceAtMost(MAX_DELAY_MS)
        return delay
    }

    private companion object {
        const val NORMAL_DELAY_MS = 1_000L
        const val MAX_DELAY_MS = 30_000L
    }
}

class WakeWordDetector(private val context: Context) {

    private val retry = WakeWordRetry()

    private var speechRecognizer: SpeechRecognizer? = null
    private var onWakeWordDetectedCallback: (() -> Unit)? = null
    private var isListening = false

    private val handler = Handler(Looper.getMainLooper())
    private val restartRunnable = Runnable {
        startSpeechListening()
    }

    fun startListening(onWakeWordDetected: () -> Unit) {
        if (isListening) return
        this.onWakeWordDetectedCallback = onWakeWordDetected
        retry.reset()
        isListening = true
        startSpeechListening()
    }

    private fun startSpeechListening() {
        if (!isListening) return

        cleanupRecognizer()

        val onDeviceAvailable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        } else {
            false
        }
        val kind = wakeWordRecognizerKind(
            sdkInt = Build.VERSION.SDK_INT,
            onDeviceAvailable = onDeviceAvailable,
            recognitionAvailable = SpeechRecognizer.isRecognitionAvailable(context)
        )
        if (kind == WakeWordRecognizerKind.UNAVAILABLE) {
            return
        }

        try {
            speechRecognizer = when (kind) {
                WakeWordRecognizerKind.ON_DEVICE -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                    } else {
                        null
                    }
                }
                WakeWordRecognizerKind.OFFLINE_PREFERRED ->
                    SpeechRecognizer.createSpeechRecognizer(context)
                WakeWordRecognizerKind.UNAVAILABLE -> null
            }
        } catch (e: Exception) {
            return
        }

        val recognizer = speechRecognizer ?: return
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                if (recognizer === speechRecognizer) scheduleRestart(error)
            }

            override fun onResults(results: Bundle?) {
                if (recognizer !== speechRecognizer) return
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (matches != null) {
                    for (match in matches) {
                        if (match.contains("opendroid", ignoreCase = true) || match.contains("open droid", ignoreCase = true)) {
                            triggerWakeWord()
                            break
                        }
                    }
                }
                scheduleRestart()
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (recognizer !== speechRecognizer) return
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (matches != null) {
                    for (match in matches) {
                        if (match.contains("opendroid", ignoreCase = true) || match.contains("open droid", ignoreCase = true)) {
                            triggerWakeWord()
                            break
                        }
                    }
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        try {
            recognizer.startListening(wakeWordRecognizerIntent())
        } catch (e: Exception) {
            scheduleRestart(SpeechRecognizer.ERROR_CLIENT)
        }
    }

    private fun triggerWakeWord() {
        onWakeWordDetectedCallback?.invoke()
    }

    private fun scheduleRestart(error: Int? = null) {
        handler.removeCallbacks(restartRunnable)
        if (isListening) {
            handler.postDelayed(restartRunnable, retry.delayAfter(error))
        }
    }

    private fun cleanupRecognizer() {
        val previous = speechRecognizer ?: return
        // Invalidate callbacks before stopListening can synchronously report a final result.
        speechRecognizer = null
        try {
            previous.stopListening()
        } catch (e: Exception) {}
        try {
            previous.destroy()
        } catch (e: Exception) {}
    }

    fun stopListening() {
        isListening = false
        handler.removeCallbacks(restartRunnable)
        cleanupRecognizer()
        onWakeWordDetectedCallback = null
    }

    fun destroy() {
        stopListening()
    }
}

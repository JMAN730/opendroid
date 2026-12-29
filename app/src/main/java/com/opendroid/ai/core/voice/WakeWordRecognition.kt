package com.opendroid.ai.core.voice

import android.content.Intent
import android.os.Build
import android.speech.RecognizerIntent
import com.opendroid.ai.data.models.LLMConfig
import java.util.Locale

internal enum class WakeWordRecognizerKind {
    ON_DEVICE,
    OFFLINE_PREFERRED,
    UNAVAILABLE
}

internal fun shouldListenForWakeWord(config: LLMConfig): Boolean = config.wakeWordEnabled

internal fun wakeWordRecognizerKind(
    sdkInt: Int,
    onDeviceAvailable: Boolean,
    recognitionAvailable: Boolean
): WakeWordRecognizerKind {
    if (sdkInt >= Build.VERSION_CODES.S && onDeviceAvailable) {
        return WakeWordRecognizerKind.ON_DEVICE
    }
    if (sdkInt >= Build.VERSION_CODES.S) {
        return WakeWordRecognizerKind.UNAVAILABLE
    }
    return if (recognitionAvailable) {
        WakeWordRecognizerKind.OFFLINE_PREFERRED
    } else {
        WakeWordRecognizerKind.UNAVAILABLE
    }
}

internal fun wakeWordRecognizerIntent(): Intent =
    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
    }

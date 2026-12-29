package com.opendroid.ai.core.voice

import android.app.KeyguardManager
import android.content.Context

internal const val UNLOCK_PHONE_FIRST = "Unlock your phone first."

internal fun isKeyguardLocked(context: Context): Boolean {
    val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    return keyguard?.isKeyguardLocked == true
}

internal fun shouldAcceptVoiceCommand(keyguardLocked: Boolean): Boolean = !keyguardLocked

internal fun shouldAcceptSpokenApproval(keyguardLocked: Boolean): Boolean = !keyguardLocked

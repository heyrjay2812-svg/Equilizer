package com.example.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect

/**
 * Receives Android's OPEN/CLOSE_AUDIO_EFFECT_CONTROL_SESSION broadcasts emitted by
 * compatible media players, video players, and streaming apps so Raissa Equalizer can
 * enhance their audio streams directly.
 */
class ExternalAudioSessionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR)
        val packageName = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: "External App"
        val contentType = intent.getIntExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)

        when (intent.action) {
            AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                if (sessionId > 0) {
                    SystemWideAudioSessionManager.openExternalSession(sessionId, packageName, contentType)
                }
            }
            AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                if (sessionId > 0) {
                    SystemWideAudioSessionManager.closeExternalSession(sessionId)
                }
            }
        }
    }
}

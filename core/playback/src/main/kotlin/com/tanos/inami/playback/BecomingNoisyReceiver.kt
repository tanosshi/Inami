package com.tanos.inami.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager

class BecomingNoisyReceiver(
    private val context: Context,
    private val onBecomingNoisy: () -> Unit,
) : BroadcastReceiver() {

    private val intentFilter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
    private var registered = false

    fun register() {
        if (registered) return
        context.registerReceiver(this, intentFilter)
        registered = true
    }

    fun unregister() {
        if (!registered) return
        runCatching { context.unregisterReceiver(this) }
        registered = false
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
            onBecomingNoisy()
        }
    }
}

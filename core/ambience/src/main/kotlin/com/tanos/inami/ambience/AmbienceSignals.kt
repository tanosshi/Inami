package com.tanos.inami.ambience

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/**
 * System events Ambience reacts to while it is on: media playing in any app, calls, headphones unplugged and the
 * screen turning off. Nothing is registered while Ambience is off.
 */
internal class AmbienceSignals(
    private val context: Context,
    private val onMediaChanged: (Boolean) -> Unit,
    private val onCallChanged: (Boolean) -> Unit,
    private val onBecomingNoisy: () -> Unit,
    private val onScreenOff: () -> Unit,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var listening = false
    private var screenOffWatched = false

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) = evaluate(configs)
    }

    private val modeListener: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        AudioManager.OnModeChangedListener { mode -> onCallChanged(mode.isCallMode()) }
    } else {
        null
    }

    @Suppress("DEPRECATION")
    private val phoneListener: PhoneStateListener? = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        object : PhoneStateListener() {
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                onCallChanged(state != TelephonyManager.CALL_STATE_IDLE)
            }
        }
    } else {
        null
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) onBecomingNoisy()
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) onScreenOff()
        }
    }

    fun start(watchScreenOff: Boolean) {
        if (!listening) {
            listening = true
            audioManager.registerAudioPlaybackCallback(playbackCallback, mainHandler)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.addOnModeChangedListener(
                    ContextCompat.getMainExecutor(context),
                    modeListener as AudioManager.OnModeChangedListener,
                )
            } else {
                listenToCalls(PhoneStateListener.LISTEN_CALL_STATE)
            }
            ContextCompat.registerReceiver(
                context,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            evaluate(audioManager.activePlaybackConfigurations)
            onCallChanged(audioManager.mode.isCallMode())
        }
        setScreenOffWatched(watchScreenOff)
    }

    fun setScreenOffWatched(watched: Boolean) {
        if (!listening || watched == screenOffWatched) return
        screenOffWatched = watched
        if (watched) {
            ContextCompat.registerReceiver(
                context,
                screenReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        } else {
            runCatching { context.unregisterReceiver(screenReceiver) }
        }
    }

    fun stop() {
        if (!listening) return
        setScreenOffWatched(false)
        listening = false
        audioManager.unregisterAudioPlaybackCallback(playbackCallback)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager.removeOnModeChangedListener(modeListener as AudioManager.OnModeChangedListener)
        } else {
            listenToCalls(PhoneStateListener.LISTEN_NONE)
        }
        runCatching { context.unregisterReceiver(noisyReceiver) }
        onMediaChanged(false)
        onCallChanged(false)
    }

    @Suppress("DEPRECATION")
    private fun listenToCalls(events: Int) {
        val telephony = context.getSystemService(TelephonyManager::class.java) ?: return
        runCatching { telephony.listen(phoneListener, events) }
    }

    // Ambience's own players are tagged as sonification, so they never count as media.
    private fun evaluate(configs: List<AudioPlaybackConfiguration>) {
        val media = configs.any { config ->
            val attributes = config.audioAttributes
            (attributes.usage == AudioAttributes.USAGE_MEDIA || attributes.usage == AudioAttributes.USAGE_GAME) &&
                attributes.contentType != AudioAttributes.CONTENT_TYPE_SONIFICATION
        }
        onMediaChanged(media)
    }

    private fun Int.isCallMode(): Boolean =
        this == AudioManager.MODE_IN_CALL || this == AudioManager.MODE_IN_COMMUNICATION || this == AudioManager.MODE_RINGTONE
}

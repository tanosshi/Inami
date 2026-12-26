package com.tanos.inami.playback

import android.app.ActivityManager
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * Goes on with the current song when headphones, a speaker or a car connect. Android only allows music to start from
 * the background while the playback service still counts as in the foreground, so later connections are left alone.
 */
internal class PlayOnHeadphones(
    context: Context,
    private val isPaused: () -> Boolean,
    private val play: () -> Unit,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val known = mutableSetOf<Int>()
    private var enabled = false
    private var primed = false
    private val resume = Runnable { if (enabled && mayPlay()) play() }

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            val fresh = addedDevices.filter { known.add(it.id) }
            // The first call lists what was connected all along.
            if (!primed) {
                primed = true
                return
            }
            if (fresh.none { it.isSink && it.type in LISTENING_DEVICES }) return
            handler.removeCallbacks(resume)
            handler.postDelayed(resume, ROUTE_SETTLE_MS)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            removedDevices.forEach { known.remove(it.id) }
        }
    }

    fun setEnabled(on: Boolean) {
        if (on == enabled) return
        enabled = on
        if (on) {
            primed = false
            known.clear()
            audioManager.registerAudioDeviceCallback(callback, handler)
        } else {
            audioManager.unregisterAudioDeviceCallback(callback)
            handler.removeCallbacks(resume)
        }
    }

    private fun mayPlay(): Boolean = mayPlayOnConnect(
        paused = isPaused(),
        audioMode = audioManager.mode,
        otherSoundPlaying = audioManager.isMusicActive,
        processImportance = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState).importance,
    )

    private companion object {
        /** Bluetooth reports the device before sound is routed to it; starting earlier would use the phone's speaker. */
        const val ROUTE_SETTLE_MS = 1_000L

        val LISTENING_DEVICES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_HEARING_AID,
        )
    }
}

internal fun mayPlayOnConnect(
    paused: Boolean,
    audioMode: Int,
    otherSoundPlaying: Boolean,
    processImportance: Int,
): Boolean = paused &&
    audioMode == AudioManager.MODE_NORMAL &&
    !otherSoundPlaying &&
    processImportance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE

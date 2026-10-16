package com.tanos.inami.playback.external

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AndroidUsbDriverState(
    val active: Boolean = false,
    val deviceName: String? = null,
    val mixerRateHz: Int? = null,
    val reason: String? = null,
)

@Singleton
class AndroidUsbDriver @Inject constructor(@ApplicationContext context: Context) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val mutableState = MutableStateFlow(AndroidUsbDriverState())
    val state: StateFlow<AndroidUsbDriverState> = mutableState.asStateFlow()
    private var preferredOn: AudioDeviceInfo? = null

    @Synchronized
    fun prepare(sampleRateHz: Int, channelCount: Int, reason: String?): Boolean {
        val device = usbOutput()
        if (device == null) {
            release()
            return false
        }
        val name = device.productName?.toString()?.takeIf(String::isNotBlank) ?: "USB DAC"
        val matched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { preferMixerRate(device, sampleRateHz, channelCount) }
                .onFailure { Log.w(TAG, "Preferred mixer attributes failed", it) }
                .getOrDefault(false)
        } else {
            false
        }
        mutableState.value = AndroidUsbDriverState(
            active = true,
            deviceName = name,
            mixerRateHz = sampleRateHz.takeIf { matched },
            reason = reason,
        )
        return matched
    }

    fun awaitUsbOutput(timeoutMs: Long): Boolean {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (true) {
            if (usbOutput() != null) return true
            if (System.nanoTime() >= deadline) return false
            Thread.sleep(POLL_MS)
        }
    }

    @Synchronized
    fun release() {
        val device = preferredOn
        preferredOn = null
        if (device != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { audioManager.clearPreferredMixerAttributes(MEDIA_ATTRIBUTES, device) }
        }
        if (mutableState.value.active) mutableState.value = AndroidUsbDriverState()
    }

    private fun usbOutput(): AudioDeviceInfo? = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun preferMixerRate(device: AudioDeviceInfo, sampleRateHz: Int, channelCount: Int): Boolean {
        val mask = if (channelCount == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val encodingPreference = listOf(
            AudioFormat.ENCODING_PCM_16BIT,
            AudioFormat.ENCODING_PCM_24BIT_PACKED,
            AudioFormat.ENCODING_PCM_32BIT,
            AudioFormat.ENCODING_PCM_FLOAT,
        )
        // Bit-perfect mixer behavior needs the track's exact encoding; the default behavior at the source rate
        // avoids resampling on every device that supports preferred mixer attributes, which Android 14 requires.
        val chosen = audioManager.getSupportedMixerAttributes(device)
            .filter {
                it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT &&
                    it.format.sampleRate == sampleRateHz &&
                    it.format.channelMask == mask
            }
            .maxByOrNull { encodingPreference.indexOf(it.format.encoding) }
            ?: run {
                if (preferredOn == device) audioManager.clearPreferredMixerAttributes(MEDIA_ATTRIBUTES, device)
                preferredOn = null
                return false
            }
        val current = audioManager.getPreferredMixerAttributes(MEDIA_ATTRIBUTES, device)
        if (current != chosen && !audioManager.setPreferredMixerAttributes(MEDIA_ATTRIBUTES, device, chosen)) {
            return false
        }
        preferredOn = device
        return true
    }

    private companion object {
        const val TAG = "AndroidUsbDriver"
        const val POLL_MS = 50L
        val MEDIA_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }
}

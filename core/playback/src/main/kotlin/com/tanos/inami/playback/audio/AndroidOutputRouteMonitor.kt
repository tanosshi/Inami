package com.tanos.inami.playback.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AndroidOutputKind { SPEAKER, BLUETOOTH, WIRED, USB, OTHER }

data class AndroidOutputRoute(
    val name: String = "Phone speaker",
    val kind: AndroidOutputKind = AndroidOutputKind.SPEAKER,
    /** Rate Android's mixer runs this output at; tracks resampled to it skip the mixer's resampler. */
    val mixerRateHz: Int = DEFAULT_MIXER_RATE_HZ,
)

data class AndroidAudioPath(
    val route: AndroidOutputRoute = AndroidOutputRoute(),
    val sourceRateHz: Int? = null,
    val deliveredRateHz: Int? = null,
    val channelCount: Int? = null,
) {
    val resampling: Boolean get() = sourceRateHz != null && deliveredRateHz != null && sourceRateHz != deliveredRateHz
}

// Route and mixer rate, so playback resamples once with libsoxr instead of in the mixer.
@Singleton
class AndroidOutputRouteMonitor @Inject constructor(
    @ApplicationContext context: Context,
    @ApplicationScope scope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) ioDispatcher: CoroutineDispatcher,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val mutablePath = MutableStateFlow(AndroidAudioPath(route = resolveRoute()))
    val path: StateFlow<AndroidAudioPath> = mutablePath.asStateFlow()

    // Route lookup is a binder call; Bluetooth profile bursts collapse into one refresh off main.
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            refreshRequests.trySend(Unit)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            refreshRequests.trySend(Unit)
        }
    }

    init {
        scope.launch(ioDispatcher) {
            for (request in refreshRequests) refresh()
        }
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    }

    fun refresh() {
        val route = resolveRoute()
        mutablePath.update { it.copy(route = route) }
    }

    fun reportStream(sourceRateHz: Int?, deliveredRateHz: Int?, channelCount: Int?) {
        mutablePath.update {
            it.copy(sourceRateHz = sourceRateHz, deliveredRateHz = deliveredRateHz, channelCount = channelCount)
        }
    }

    private fun resolveRoute(): AndroidOutputRoute {
        val device = routedDevice() ?: return AndroidOutputRoute(mixerRateHz = primaryMixerRate())
        val kind = device.kind()
        // The music stream's output thread rate is the one that matters: SSC/LDAC Bluetooth outputs
        // often run at 96 kHz while the primary (speaker) mixer stays at 48 kHz.
        val rate = musicOutputRate()
            ?: device.sampleRates.singleOrNull()?.takeIf { it > 0 }
            ?: primaryMixerRate()
        val name = device.productName?.toString()?.takeIf(String::isNotBlank) ?: kind.defaultName()
        return AndroidOutputRoute(name, kind, rate)
    }

    private fun routedDevice(): AudioDeviceInfo? {
        if (Build.VERSION.SDK_INT >= 33) {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            audioManager.getAudioDevicesForAttributes(attributes).firstOrNull()?.let { return it }
        }
        // Older releases: media follows the most recently connected external device class.
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.isSink }
            .minByOrNull { it.kind().ordinalPriority() }
    }

    @Suppress("DEPRECATION")
    private fun musicOutputRate(): Int? =
        runCatching { AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC) }
            .getOrNull()
            ?.takeIf { it in 8_000..768_000 }

    private fun primaryMixerRate(): Int =
        audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()?.takeIf { it > 0 }
            ?: DEFAULT_MIXER_RATE_HZ

    private fun AudioDeviceInfo.kind(): AndroidOutputKind = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> AndroidOutputKind.SPEAKER
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER, TYPE_BLE_BROADCAST, AudioDeviceInfo.TYPE_HEARING_AID ->
            AndroidOutputKind.BLUETOOTH
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_LINE_ANALOG ->
            AndroidOutputKind.WIRED
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY ->
            AndroidOutputKind.USB
        else -> AndroidOutputKind.OTHER
    }

    private fun AndroidOutputKind.ordinalPriority(): Int = when (this) {
        AndroidOutputKind.USB -> 0
        AndroidOutputKind.WIRED -> 1
        AndroidOutputKind.BLUETOOTH -> 2
        AndroidOutputKind.OTHER -> 3
        AndroidOutputKind.SPEAKER -> 4
    }

    private fun AndroidOutputKind.defaultName(): String = when (this) {
        AndroidOutputKind.SPEAKER -> "Phone speaker"
        AndroidOutputKind.BLUETOOTH -> "Bluetooth audio"
        AndroidOutputKind.WIRED -> "Wired headphones"
        AndroidOutputKind.USB -> "USB audio"
        AndroidOutputKind.OTHER -> "Audio output"
    }

    private companion object {
        // AudioDeviceInfo constants added after minSdk 26.
        const val TYPE_BLE_HEADSET = 26
        const val TYPE_BLE_SPEAKER = 27
        const val TYPE_BLE_BROADCAST = 30
    }
}

private const val DEFAULT_MIXER_RATE_HZ = 48_000

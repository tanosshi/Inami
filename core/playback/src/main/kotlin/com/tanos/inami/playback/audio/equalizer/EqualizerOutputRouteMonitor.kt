package com.tanos.inami.playback.audio.equalizer

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.tanos.inami.model.EqualizerAssignmentTargetType
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EqualizerOutputRoute(
    val label: String = "Device speaker",
    val assignmentKeys: List<Pair<EqualizerAssignmentTargetType, String>> = emptyList(),
)

@Singleton
class EqualizerOutputRouteMonitor @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val _route = MutableStateFlow(readRoute())
    val route: StateFlow<EqualizerOutputRoute> = _route.asStateFlow()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }

    init {
        runCatching { audioManager?.registerAudioDeviceCallback(callback, null) }
    }

    private fun refresh() {
        _route.value = readRoute()
    }

    private fun readRoute(): EqualizerOutputRoute {
        val device = runCatching {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                ?.maxByOrNull(::routePriority)
        }.getOrNull() ?: return EqualizerOutputRoute()
        val product = device.productName?.toString()?.trim().orEmpty().ifBlank { typeLabel(device.type) }
        val stableProduct = product.lowercase(Locale.US).replace(Regex("""\s+"""), " ").take(80)
        val specificType = when (device.type) {
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> EqualizerAssignmentTargetType.USB_DAC
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER ->
                EqualizerAssignmentTargetType.BLUETOOTH_DEVICE
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> EqualizerAssignmentTargetType.HEADPHONES
            else -> EqualizerAssignmentTargetType.OUTPUT_DEVICE
        }
        val specificKey = "${specificType.name.lowercase()}:$stableProduct"
        val genericKey = "output:${device.type}:$stableProduct"
        return EqualizerOutputRoute(
            label = product,
            assignmentKeys = buildList {
                if (specificType != EqualizerAssignmentTargetType.OUTPUT_DEVICE) add(specificType to specificKey)
                add(EqualizerAssignmentTargetType.OUTPUT_DEVICE to genericKey)
            },
        )
    }

    private fun routePriority(device: AudioDeviceInfo): Int = when (device.type) {
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> 50
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> 40
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> 30
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 10
        else -> 20
    }

    private fun typeLabel(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB audio"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth audio"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headphones"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Device speaker"
        else -> "Audio output"
    }
}

package com.tanos.inami.feature.shell.device

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import com.tanos.inami.externalaudio.UsbDriverInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class FormatSupport(
    val label: String,
    val decoder: Boolean,
    val hardware: Boolean,
    /** Decoded by Inami's own engine instead of a platform codec. */
    val inamiEngine: Boolean,
    val offload: Boolean,
    /** The current output takes this format untouched (Dolby and DTS passthrough). */
    val passthrough: Boolean,
    val maxSampleRate: Int?,
    val maxChannels: Int?,
    val surround: Boolean,
)

enum class OutputKind { SPEAKER, WIRED, BLUETOOTH, USB, HDMI, OTHER }

data class OutputDevice(
    val name: String,
    val kind: OutputKind,
    val maxSampleRate: Int?,
    val maxChannels: Int?,
    val floatOutput: Boolean,
    val surroundFormats: List<String>,
    val bitPerfect: Boolean,
)

data class AudioFacts(
    val mixerRateHz: Int?,
    val framesPerBuffer: Int?,
    val lowLatency: Boolean,
    val proAudio: Boolean,
    val spatialAudio: SpatialAudio,
    val usbDriverVersion: String?,
)

enum class SpatialAudio { UNSUPPORTED, AVAILABLE, ON }

data class DeviceFacts(
    val model: String,
    val android: String,
    val chipset: String?,
    val abis: String,
    val cores: Int,
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val lowRamDevice: Boolean,
    val mediaPerformanceClass: Int?,
)

/**
 * Reads what this phone can play: platform decoders, offload and passthrough, connected outputs and their limits.
 * Every call is a binder or codec-list query, so callers run it off the main thread.
 */
@Singleton
class DeviceCapabilitiesProbe @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val musicAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    fun formats(): List<FormatSupport> {
        val decoders = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filterNot { it.isEncoder } }
            .getOrDefault(emptyList())
        return PROBED_FORMATS.map { format ->
            if (format.inamiEngine) {
                return@map FormatSupport(
                    label = format.label,
                    decoder = true,
                    hardware = false,
                    inamiEngine = true,
                    offload = false,
                    passthrough = false,
                    maxSampleRate = null,
                    maxChannels = null,
                    surround = format.surround,
                )
            }
            val matching = decoders.filter { info -> info.supportedTypes.any { it.equals(format.mime, ignoreCase = true) } }
            val capabilities = matching.mapNotNull { info ->
                runCatching { info.getCapabilitiesForType(format.mime).audioCapabilities }.getOrNull()
            }
            FormatSupport(
                label = format.label,
                decoder = matching.isNotEmpty(),
                hardware = matching.any(::isHardware),
                inamiEngine = false,
                offload = format.encoding?.let(::offloadSupported) ?: false,
                passthrough = format.surround && format.encoding?.let(::directSupported) == true,
                maxSampleRate = capabilities.flatMap { it.supportedSampleRateRanges.toList() }.maxOfOrNull { it.upper },
                maxChannels = capabilities.maxOfOrNull { it.maxInputChannelCount },
                surround = format.surround,
            )
        }
    }

    fun outputs(): List<OutputDevice> = runCatching {
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.isSink && it.type !in HIDDEN_OUTPUT_TYPES }
            .map { device ->
                OutputDevice(
                    name = device.productName?.toString()?.takeIf(String::isNotBlank) ?: kindOf(device).defaultName(),
                    kind = kindOf(device),
                    maxSampleRate = device.sampleRates.maxOrNull(),
                    maxChannels = device.channelCounts.maxOrNull(),
                    floatOutput = device.encodings.isEmpty() || AudioFormat.ENCODING_PCM_FLOAT in device.encodings,
                    surroundFormats = device.encodings.toList().mapNotNull(::surroundLabel).distinct(),
                    bitPerfect = bitPerfect(device),
                )
            }
            .distinctBy { it.name to it.kind }
            .sortedBy { it.kind.ordinal }
    }.getOrDefault(emptyList())

    fun audioFacts(mixerRateHz: Int?): AudioFacts {
        val packageManager = context.packageManager
        return AudioFacts(
            mixerRateHz = mixerRateHz
                ?: audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull(),
            framesPerBuffer = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull(),
            lowLatency = packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY),
            proAudio = packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO),
            spatialAudio = spatialAudio(),
            usbDriverVersion = runCatching { UsbDriverInfo.version }.getOrNull(),
        )
    }

    fun deviceFacts(): DeviceFacts {
        val activityManager = context.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL)
                .filter { it.isNotBlank() && it != Build.UNKNOWN }
                .joinToString(" ")
                .takeIf(String::isNotBlank)
        } else {
            null
        }
        val chipset = soc ?: Build.HARDWARE.takeIf(String::isNotBlank)
        return DeviceFacts(
            model = listOf(Build.MANUFACTURER.replaceFirstChar(Char::uppercase), Build.MODEL).distinct().joinToString(" "),
            android = "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}",
            chipset = chipset,
            abis = Build.SUPPORTED_ABIS.joinToString(", "),
            cores = Runtime.getRuntime().availableProcessors(),
            totalRamBytes = memory.totalMem,
            availableRamBytes = memory.availMem,
            lowRamDevice = activityManager.isLowRamDevice,
            mediaPerformanceClass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Build.VERSION.MEDIA_PERFORMANCE_CLASS.takeIf { it > 0 }
            } else {
                null
            },
        )
    }

    private fun isHardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isHardwareAccelerated
        } else {
            val name = info.name.lowercase()
            !name.startsWith("omx.google.") && !name.startsWith("c2.android.")
        }

    private fun offloadSupported(encoding: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching { AudioManager.isOffloadedPlaybackSupported(stereo(encoding), musicAttributes) }.getOrDefault(false)
    }

    private fun directSupported(encoding: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return runCatching {
            AudioManager.getDirectPlaybackSupport(stereo(encoding), musicAttributes) != AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED
        }.getOrDefault(false)
    }

    private fun stereo(encoding: Int): AudioFormat = AudioFormat.Builder()
        .setEncoding(encoding)
        .setSampleRate(48_000)
        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
        .build()

    private fun bitPerfect(device: AudioDeviceInfo): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        return runCatching {
            audioManager.getSupportedMixerAttributes(device).any {
                it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
            }
        }.getOrDefault(false)
    }

    private fun spatialAudio(): SpatialAudio {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S_V2) return SpatialAudio.UNSUPPORTED
        return runCatching {
            val spatializer = audioManager.spatializer
            when {
                spatializer.immersiveAudioLevel == android.media.Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE ->
                    SpatialAudio.UNSUPPORTED
                spatializer.isEnabled && spatializer.isAvailable -> SpatialAudio.ON
                else -> SpatialAudio.AVAILABLE
            }
        }.getOrDefault(SpatialAudio.UNSUPPORTED)
    }

    private fun kindOf(device: AudioDeviceInfo): OutputKind = when (device.type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> OutputKind.SPEAKER
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_LINE_ANALOG ->
            OutputKind.WIRED
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_HEARING_AID,
        TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER, TYPE_BLE_BROADCAST -> OutputKind.BLUETOOTH
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> OutputKind.USB
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, TYPE_HDMI_EARC -> OutputKind.HDMI
        else -> OutputKind.OTHER
    }

    private fun surroundLabel(encoding: Int): String? = when (encoding) {
        AudioFormat.ENCODING_AC3 -> "Dolby Digital"
        AudioFormat.ENCODING_E_AC3 -> "Dolby Digital Plus"
        AudioFormat.ENCODING_E_AC3_JOC -> "Dolby Atmos"
        AudioFormat.ENCODING_AC4 -> "Dolby AC-4"
        AudioFormat.ENCODING_DOLBY_TRUEHD -> "Dolby TrueHD"
        AudioFormat.ENCODING_DTS -> "DTS"
        AudioFormat.ENCODING_DTS_HD -> "DTS-HD"
        else -> null
    }

    private data class ProbedFormat(
        val label: String,
        val mime: String,
        val encoding: Int?,
        val surround: Boolean = false,
        val inamiEngine: Boolean = false,
    )

    private companion object {
        const val TYPE_BLE_HEADSET = 26
        const val TYPE_BLE_SPEAKER = 27
        const val TYPE_BLE_BROADCAST = 30
        const val TYPE_HDMI_EARC = 29

        val HIDDEN_OUTPUT_TYPES = setOf(
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
            AudioDeviceInfo.TYPE_TELEPHONY,
            AudioDeviceInfo.TYPE_FM,
            AudioDeviceInfo.TYPE_REMOTE_SUBMIX,
            AudioDeviceInfo.TYPE_BUS,
        )

        val PROBED_FORMATS = listOf(
            ProbedFormat("FLAC", "audio/flac", null),
            ProbedFormat("ALAC", "audio/alac", null),
            ProbedFormat("MP3", "audio/mpeg", AudioFormat.ENCODING_MP3),
            ProbedFormat("AAC", "audio/mp4a-latm", AudioFormat.ENCODING_AAC_LC),
            ProbedFormat("Opus", "audio/opus", AudioFormat.ENCODING_OPUS),
            ProbedFormat("Ogg Vorbis", "audio/vorbis", null),
            ProbedFormat("WAV", "audio/raw", AudioFormat.ENCODING_PCM_16BIT),
            ProbedFormat("DSD", "audio/dsd", null, inamiEngine = true),
            ProbedFormat("Dolby Digital", "audio/ac3", AudioFormat.ENCODING_AC3, surround = true),
            ProbedFormat("Dolby Digital Plus", "audio/eac3", AudioFormat.ENCODING_E_AC3, surround = true),
            ProbedFormat("Dolby Atmos", "audio/eac3-joc", AudioFormat.ENCODING_E_AC3_JOC, surround = true),
            ProbedFormat("Dolby AC-4", "audio/ac4", AudioFormat.ENCODING_AC4, surround = true),
            ProbedFormat("DTS", "audio/vnd.dts", AudioFormat.ENCODING_DTS, surround = true),
            ProbedFormat("DTS-HD", "audio/vnd.dts.hd", AudioFormat.ENCODING_DTS_HD, surround = true),
        )
    }
}

internal fun OutputKind.defaultName(): String = when (this) {
    OutputKind.SPEAKER -> "Phone speaker"
    OutputKind.WIRED -> "Wired headphones"
    OutputKind.BLUETOOTH -> "Bluetooth audio"
    OutputKind.USB -> "USB audio"
    OutputKind.HDMI -> "HDMI"
    OutputKind.OTHER -> "Audio output"
}

package com.tanos.inami.externalaudio

import com.tanos.inami.model.DsdPcmRate

data class DacSupportProfile(
    val deviceName: String,
    /** False until USB access is granted and the silent probe has run; nothing is ruled out before then. */
    val checked: Boolean,
    val directUnavailableReason: String?,
    val nativeRates: Map<Int, Int>,
    /** False when neither descriptors nor the probe list rates; the engine then verifies each rate on open. */
    val ratesKnown: Boolean,
    val maxBitDepth: Int,
    val dopDsdRates: Set<Int>,
    val maxRateHz: Int?,
    val nativeDsdAlternate: Boolean,
) {
    val directAvailable: Boolean get() = directUnavailableReason == null

    fun runsNatively(rateHz: Int): Boolean = when {
        maxRateHz != null && rateHz > maxRateHz -> false
        !checked || !ratesKnown -> true
        else -> rateHz in nativeRates
    }

    fun rateUnavailableReason(rateHz: Int): String? = when {
        maxRateHz != null && rateHz > maxRateHz -> "Above the ${rateLabel(maxRateHz)} limit"
        runsNatively(rateHz) -> null
        else -> "$deviceName can't run ${rateLabel(rateHz)}"
    }

    val resamplingEverNeeded: Boolean
        get() = !checked || !ratesKnown || COMMON_SOURCE_RATES.any { !runsNatively(it) }

    fun dopAvailable(dsdRateHz: Int): Boolean = !checked || dsdRateHz in dopDsdRates

    val dopUnavailableReason: String?
        get() = when {
            !checked -> null
            dopDsdRates.isEmpty() -> "$deviceName has no 24-bit format at 176.4 kHz for DoP"
            else -> null
        }

    val bitPerfectLimit: String?
        get() = when {
            !checked || maxBitDepth == 0 -> null
            maxBitDepth < 24 -> "$deviceName takes at most $maxBitDepth-bit, so deeper files are reduced with dither"
            else -> null
        }

    fun effectivePreferredRate(saved: Int?): Int? = saved?.takeIf(::runsNatively)

    fun effectiveDsdPcmRate(saved: DsdPcmRate): DsdPcmRate {
        if (runsNatively(saved.rateHz)) return saved
        val native = DsdPcmRate.entries.filter { runsNatively(it.rateHz) }
        return native.lastOrNull { it.rateHz < saved.rateHz } ?: native.firstOrNull() ?: saved
    }

    companion object {
        val COMMON_SOURCE_RATES = listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000)
        val DOP_DSD_RATES = listOf(Dsd.DSD64_RATE_HZ, Dsd.DSD128_RATE_HZ, Dsd.DSD256_RATE_HZ)

        fun notChecked(deviceName: String = "The DAC", maxRateHz: Int? = null) = DacSupportProfile(
            deviceName = deviceName,
            checked = false,
            directUnavailableReason = null,
            nativeRates = emptyMap(),
            ratesKnown = false,
            maxBitDepth = 0,
            dopDsdRates = emptySet(),
            maxRateHz = maxRateHz,
            nativeDsdAlternate = false,
        )

        fun from(device: UsbAudioDeviceInfo?, maxRateHz: Int? = null): DacSupportProfile {
            if (device == null) return notChecked(maxRateHz = maxRateHz)
            val name = device.displayName
            val capabilities = device.capabilities
            if (!device.hasPermission || capabilities == null) {
                return if (device.supportLevel == UsbAudioSupportLevel.UNSUPPORTED) {
                    notChecked(name, maxRateHz).copy(
                        checked = true,
                        directUnavailableReason = "$name can't be used directly",
                    )
                } else {
                    notChecked(name, maxRateHz)
                }
            }
            val verified = device.supportLevel in VERIFIED_LEVELS
            // Android's HAL holding the DAC is a temporary state, never a verdict on the device.
            if (device.error == ExternalAudioError.DeviceBusy) return notChecked(name, maxRateHz)
            val probed = capabilities.alternateProbes.isNotEmpty()
            if (!verified && !probed) {
                return notChecked(name, maxRateHz).copy(
                    checked = device.supportLevel == UsbAudioSupportLevel.UNSUPPORTED,
                    directUnavailableReason = when (device.supportLevel) {
                        UsbAudioSupportLevel.UNSUPPORTED -> "$name can't be used directly"
                        else -> null
                    },
                )
            }
            val stereo = capabilities.formats.filter { it.channelCount == 2 }
            val candidates = (UsbOutputPlanner.STANDARD_RATES_HZ + DOP_DSD_RATES.map(Dsd::dopRateHz)).distinct()
            val ratesKnown = stereo.any { UsbOutputPlanner.supportedRates(capabilities, it) != null }
            val nativeRates = candidates.mapNotNull { rate ->
                UsbOutputPlanner.nativeBitDepth(capabilities, channelCount = 2, rateHz = rate)?.let { rate to it }
            }.toMap()
            val dopRates = DOP_DSD_RATES.filter { dsd ->
                val carrier = Dsd.dopRateHz(dsd)
                (nativeRates[carrier] ?: 0) >= 24 || (!ratesKnown && stereo.any { it.bitDepth >= 24 })
            }.toSet()
            return DacSupportProfile(
                deviceName = name,
                checked = true,
                directUnavailableReason = if (verified) null else "$name failed the silent check",
                nativeRates = nativeRates,
                ratesKnown = ratesKnown,
                maxBitDepth = stereo.maxOfOrNull { it.bitDepth } ?: capabilities.formats.maxOfOrNull { it.bitDepth } ?: 0,
                dopDsdRates = dopRates,
                maxRateHz = maxRateHz,
                nativeDsdAlternate = capabilities.hasNativeDsdAlternate,
            )
        }

        fun rateLabel(rateHz: Int): String {
            val khz = rateHz / 1_000.0
            return if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else "$khz kHz"
        }

        private val VERIFIED_LEVELS = setOf(
            UsbAudioSupportLevel.PROBE_WORKS,
            UsbAudioSupportLevel.DIRECT_PCM_EXPERIMENTAL,
            UsbAudioSupportLevel.DIRECT_PCM_VALIDATED,
            UsbAudioSupportLevel.HARDWARE_VOLUME_VALIDATED,
        )
    }
}

package com.tanos.inami.model

import kotlinx.serialization.Serializable

const val BUILTIN_FLAT_EQUALIZER_ID = "builtin:flat"
const val MAX_EQUALIZER_BANDS = 64

@Serializable
enum class EqualizerUiMode { SIMPLE, ADVANCED }

@Serializable
enum class ListeningLabSize { COLLAPSED, COMPACT, EXPANDED }

@Serializable
enum class SpectrumPosition { PRE_EQ, POST_EQ }

@Serializable
data class EqualizerAppSettings(
    val enabled: Boolean = false,
    val activePresetId: String = BUILTIN_FLAT_EQUALIZER_ID,
    val uiMode: EqualizerUiMode = EqualizerUiMode.SIMPLE,
    val analyzerEnabled: Boolean = true,
    val analyzerPosition: SpectrumPosition = SpectrumPosition.POST_EQ,
    val levelMatchEnabled: Boolean = true,
    val assignmentAutomationEnabled: Boolean = true,
    val listeningLabSize: ListeningLabSize = ListeningLabSize.COLLAPSED,
)

@Serializable
enum class EqualizerFilterType {
    PEAK,
    LOW_SHELF,
    HIGH_SHELF,
    LOW_PASS,
    HIGH_PASS,
    BAND_PASS_SKIRT,
    BAND_PASS_PEAK,
    NOTCH,
    ALL_PASS,
    TILT,
}

@Serializable
enum class EqualizerChannelTarget { ALL, LEFT, RIGHT, MID, SIDE }

@Serializable
enum class EqualizerBandwidthMode { Q, OCTAVES }

@Serializable
enum class BandQBehavior { AUTOMATIC_FROM_SPACING, MANUAL }

@Serializable
enum class EqualizerBandLayoutMode {
    FIVE_BAND,
    TEN_BAND,
    FIFTEEN_BAND,
    TWENTY_BAND,
    THIRTY_ONE_BAND,
    CUSTOM,
}

@Serializable
enum class EqualizerBandSpacing { LOGARITHMIC, OCTAVE, THIRD_OCTAVE, CUSTOM }

@Serializable
data class EqualizerBandLayout(
    val mode: EqualizerBandLayoutMode = EqualizerBandLayoutMode.CUSTOM,
    val preferredBandCount: Int = 10,
    val minimumFrequencyHz: Double = 20.0,
    val maximumFrequencyHz: Double = 20_000.0,
    val spacing: EqualizerBandSpacing = EqualizerBandSpacing.CUSTOM,
)

@Serializable
enum class LimiterMode { SAMPLE_PEAK }

@Serializable
data class EqualizerBand(
    val id: String,
    val enabled: Boolean = true,
    val type: EqualizerFilterType = EqualizerFilterType.PEAK,
    val frequencyHz: Double = 1_000.0,
    val gainDb: Double = 0.0,
    val q: Double = 1.0,
    val bandwidthOctaves: Double? = null,
    val bandwidthMode: EqualizerBandwidthMode = EqualizerBandwidthMode.Q,
    val shelfSlope: Double = 1.0,
    val order: Int = 2,
    val channelTarget: EqualizerChannelTarget = EqualizerChannelTarget.ALL,
    val qBehavior: BandQBehavior = BandQBehavior.MANUAL,
    val generatedByLayout: Boolean = false,
    val layoutPosition: Int? = null,
    val label: String? = null,
    val generatedBySimpleMode: Boolean = false,
)

@Serializable
data class PreampConfig(
    val userPreampDb: Double = 0.0,
    val autoHeadroomEnabled: Boolean = true,
    val safetyMarginDb: Double = 0.3,
)

@Serializable
data class LimiterConfig(
    val enabled: Boolean = false,
    val mode: LimiterMode = LimiterMode.SAMPLE_PEAK,
    val thresholdDb: Double = -0.5,
    val releaseMs: Double = 100.0,
)

@Serializable
data class StereoWidthConfig(
    val enabled: Boolean = false,
    val sideGainDb: Double = 0.0,
    val bassMonoBelowHz: Double? = null,
)

@Serializable
data class SimpleToneConfig(
    val enabled: Boolean = false,
    val toneX: Double = 0.0,
    val toneY: Double = 0.0,
    val bassImpact: Double = 0.0,
    val vocalPresence: Double = 0.0,
    val air: Double = 0.0,
)

@Serializable
data class EqualizerPreset(
    val formatVersion: Int = 1,
    val id: String,
    val name: String,
    val description: String? = null,
    val iconKey: String? = null,
    val colorArgb: Long? = null,
    val preamp: PreampConfig = PreampConfig(),
    val limiter: LimiterConfig = LimiterConfig(),
    val width: StereoWidthConfig = StereoWidthConfig(),
    val simpleLayer: SimpleToneConfig = SimpleToneConfig(),
    val bandLayout: EqualizerBandLayout? = null,
    val bands: List<EqualizerBand> = emptyList(),
)

@Serializable
enum class EqualizerPresetSource {
    USER,
    IMPORTED_APO,
    IMPORTED_REW,
    IMPORTED_AUTOEQ,
    IMPORTED_WAVELET,
    IMPORTED_GENERIC,
    IMPORTED_EASY_EFFECTS,
    IMPORTED_INAMI,
    FORKED_BUILTIN,
}

@Serializable
enum class EqualizerAssignmentTargetType {
    OUTPUT_DEVICE,
    HEADPHONES,
    BLUETOOTH_DEVICE,
    USB_DAC,
    ALBUM,
    ARTIST,
}

@Serializable
data class EqualizerAssignment(
    val id: String,
    val targetType: EqualizerAssignmentTargetType,
    val targetKey: String,
    val presetId: String,
    val configurationSnapshot: EqualizerPreset? = null,
    val sourcePresetId: String? = null,
    val sourcePresetNameAtCopyTime: String? = null,
    val copiedAtEpochMs: Long = 0L,
    val enabled: Boolean = true,
    val priority: Int = 0,
)

fun EqualizerPreset.validated(sampleRate: Int = 48_000): EqualizerPreset {
    val modelFrequencyLimit = 40_000.0
    @Suppress("UNUSED_VARIABLE")
    val activeNyquist = sampleRate.coerceAtLeast(1) * 0.49
    return copy(
        formatVersion = formatVersion.coerceAtLeast(1),
        id = id.take(100).ifBlank { BUILTIN_FLAT_EQUALIZER_ID },
        name = name.take(100).ifBlank { "Untitled" },
        description = description?.take(500),
        preamp = preamp.copy(
            userPreampDb = preamp.userPreampDb.finiteOr(0.0).coerceIn(-24.0, 12.0),
            safetyMarginDb = preamp.safetyMarginDb.finiteOr(0.3).coerceIn(0.0, 6.0),
        ),
        limiter = limiter.copy(
            thresholdDb = limiter.thresholdDb.finiteOr(-0.5).coerceIn(-24.0, 0.0),
            releaseMs = limiter.releaseMs.finiteOr(100.0).coerceIn(10.0, 2_000.0),
        ),
        width = width.copy(
            sideGainDb = width.sideGainDb.finiteOr(0.0).coerceIn(-24.0, 12.0),
            bassMonoBelowHz = width.bassMonoBelowHz?.finiteOr(120.0)?.coerceIn(20.0, 500.0),
        ),
        simpleLayer = simpleLayer.copy(
            toneX = simpleLayer.toneX.finiteOr(0.0).coerceIn(-1.0, 1.0),
            toneY = simpleLayer.toneY.finiteOr(0.0).coerceIn(-1.0, 1.0),
            bassImpact = simpleLayer.bassImpact.finiteOr(0.0).coerceIn(-1.0, 1.0),
            vocalPresence = simpleLayer.vocalPresence.finiteOr(0.0).coerceIn(-1.0, 1.0),
            air = simpleLayer.air.finiteOr(0.0).coerceIn(-1.0, 1.0),
        ),
        bandLayout = bandLayout?.copy(
            preferredBandCount = bandLayout.preferredBandCount.coerceIn(1, MAX_EQUALIZER_BANDS),
            minimumFrequencyHz = bandLayout.minimumFrequencyHz.finiteOr(20.0).coerceIn(10.0, modelFrequencyLimit),
            maximumFrequencyHz = bandLayout.maximumFrequencyHz.finiteOr(modelFrequencyLimit).coerceIn(10.0, modelFrequencyLimit),
        ),
        bands = bands.take(MAX_EQUALIZER_BANDS).mapIndexed { index, band ->
            band.copy(
                id = band.id.take(100).ifBlank { "band-$index" },
                frequencyHz = band.frequencyHz.finiteOr(1_000.0).coerceIn(10.0, modelFrequencyLimit),
                gainDb = band.gainDb.finiteOr(0.0).coerceIn(-24.0, 24.0),
                q = band.q.finiteOr(1.0).coerceIn(0.05, 50.0),
                bandwidthOctaves = band.bandwidthOctaves?.finiteOr(1.0)?.coerceIn(0.05, 10.0),
                shelfSlope = band.shelfSlope.finiteOr(1.0).coerceIn(0.1, 1.0),
                order = band.order.takeIf { it in setOf(2, 4, 6, 8) } ?: 2,
                label = band.label?.take(100),
            )
        },
    )
}

private fun Double.finiteOr(default: Double): Double = if (isFinite()) this else default

object BuiltInEqualizerPresets {
    val flat = EqualizerPreset(
        id = BUILTIN_FLAT_EQUALIZER_ID,
        name = "Flat",
        description = "No tonal changes",
    )

    val all: List<EqualizerPreset> = listOf(
        flat,
        preset("bass-lift", "Bass Lift", "Adds controlled low-end weight", band(90.0, 3.0, 0.75, EqualizerFilterType.LOW_SHELF)),
        preset(
            "warm",
            "Warm",
            "Softens the top end and adds body",
            band(180.0, 2.0, 0.8, EqualizerFilterType.LOW_SHELF),
            band(7_500.0, -1.5, 0.8, EqualizerFilterType.HIGH_SHELF),
        ),
        preset("vocal-focus", "Vocal Focus", "Brings speech and vocals forward", band(2_400.0, 2.5, 1.0)),
        preset(
            "clarity",
            "Clarity",
            "Reduces muddiness and adds definition",
            band(320.0, -2.0, 1.1),
            band(4_200.0, 2.0, 0.9),
        ),
        preset("bright", "Bright", "Adds restrained high-frequency energy", band(8_000.0, 2.0, 0.8, EqualizerFilterType.HIGH_SHELF)),
        preset(
            "late-night",
            "Late Night",
            "Keeps bass and treble controlled at low volume",
            band(90.0, -2.5, 0.75, EqualizerFilterType.LOW_SHELF),
            band(7_000.0, -2.0, 0.8, EqualizerFilterType.HIGH_SHELF),
            limiter = LimiterConfig(enabled = true, thresholdDb = -1.0, releaseMs = 180.0),
        ),
        preset("soft-treble", "Soft Treble", "Tames sharp upper frequencies", band(7_000.0, -2.5, 0.8, EqualizerFilterType.HIGH_SHELF)),
        preset(
            "podcast-voice",
            "Podcast Voice",
            "Reduces rumble and improves speech presence",
            band(90.0, 0.0, 0.707, EqualizerFilterType.HIGH_PASS),
            band(2_800.0, 2.5, 1.0),
        ),
    )

    fun find(id: String): EqualizerPreset? = all.firstOrNull { it.id == id }

    private fun preset(
        id: String,
        name: String,
        description: String,
        vararg bands: EqualizerBand,
        limiter: LimiterConfig = LimiterConfig(),
    ) = EqualizerPreset(
        id = "builtin:$id",
        name = name,
        description = description,
        limiter = limiter,
        bands = bands.toList(),
    )

    private fun band(
        frequencyHz: Double,
        gainDb: Double,
        q: Double,
        type: EqualizerFilterType = EqualizerFilterType.PEAK,
    ) = EqualizerBand(
        id = "builtin-$frequencyHz-$type",
        type = type,
        frequencyHz = frequencyHz,
        gainDb = gainDb,
        q = q,
    )
}

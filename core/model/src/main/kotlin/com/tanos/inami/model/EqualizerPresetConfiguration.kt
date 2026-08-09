package com.tanos.inami.model

data class EqualizerBandConfiguration(
    val enabled: Boolean,
    val type: EqualizerFilterType,
    val frequencyHz: Double,
    val gainDb: Double,
    val q: Double,
    val bandwidthOctaves: Double?,
    val bandwidthMode: EqualizerBandwidthMode,
    val shelfSlope: Double,
    val order: Int,
    val channelTarget: EqualizerChannelTarget,
)

data class EqualizerPresetConfiguration(
    val preamp: PreampConfig,
    val limiter: LimiterConfig,
    val width: StereoWidthConfig,
    val simpleLayer: SimpleToneConfig,
    val bands: List<EqualizerBandConfiguration>,
)

fun EqualizerPreset.configuration(): EqualizerPresetConfiguration = EqualizerPresetConfiguration(
    preamp = preamp,
    limiter = limiter,
    width = width,
    simpleLayer = simpleLayer,
    bands = bands.map { band ->
        EqualizerBandConfiguration(
            enabled = band.enabled,
            type = band.type,
            frequencyHz = band.frequencyHz,
            gainDb = band.gainDb,
            q = band.q,
            bandwidthOctaves = band.bandwidthOctaves,
            bandwidthMode = band.bandwidthMode,
            shelfSlope = band.shelfSlope,
            order = band.order,
            channelTarget = band.channelTarget,
        )
    },
)

fun EqualizerPreset.hasSameConfigurationAs(other: EqualizerPreset): Boolean =
    configuration() == other.configuration()

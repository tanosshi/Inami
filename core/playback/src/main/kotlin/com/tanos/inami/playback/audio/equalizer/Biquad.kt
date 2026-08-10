package com.tanos.inami.playback.audio.equalizer

import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerBandwidthMode
import com.tanos.inami.model.EqualizerFilterType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

data class BiquadCoefficients(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double,
) {
    val isFinite: Boolean
        get() = b0.isFinite() && b1.isFinite() && b2.isFinite() && a1.isFinite() && a2.isFinite()

    val isIdentity: Boolean
        get() = abs(b0 - 1.0) <= IDENTITY_EPSILON &&
            abs(b1 - a1) <= IDENTITY_EPSILON &&
            abs(b2 - a2) <= IDENTITY_EPSILON

    fun magnitudeDb(frequencyHz: Double, sampleRate: Int): Double {
        if (!isFinite || sampleRate <= 0 || frequencyHz <= 0.0) return MIN_RESPONSE_DB
        val omega = 2.0 * PI * frequencyHz.coerceAtMost(sampleRate * 0.49) / sampleRate
        val cos1 = cos(omega)
        val sin1 = sin(omega)
        val cos2 = cos(2.0 * omega)
        val sin2 = sin(2.0 * omega)
        val numeratorReal = b0 + b1 * cos1 + b2 * cos2
        val numeratorImaginary = -(b1 * sin1 + b2 * sin2)
        val denominatorReal = 1.0 + a1 * cos1 + a2 * cos2
        val denominatorImaginary = -(a1 * sin1 + a2 * sin2)
        val denominatorMagnitudeSquared =
            denominatorReal * denominatorReal + denominatorImaginary * denominatorImaginary
        if (!denominatorMagnitudeSquared.isFinite() || denominatorMagnitudeSquared <= 1e-24) {
            return MIN_RESPONSE_DB
        }
        val numeratorMagnitudeSquared =
            numeratorReal * numeratorReal + numeratorImaginary * numeratorImaginary
        val magnitude = sqrt((numeratorMagnitudeSquared / denominatorMagnitudeSquared).coerceAtLeast(0.0))
        return (20.0 * log10(magnitude.coerceAtLeast(1e-12)))
            .takeIf(Double::isFinite)
            ?.coerceAtLeast(MIN_RESPONSE_DB)
            ?: MIN_RESPONSE_DB
    }

    companion object {
        const val MIN_RESPONSE_DB = -240.0
        private const val IDENTITY_EPSILON = 1e-12
        val UNITY = BiquadCoefficients(1.0, 0.0, 0.0, 0.0, 0.0)
    }
}

internal class BiquadState {
    private var z1 = 0.0
    private var z2 = 0.0

    fun process(input: Double, coefficients: BiquadCoefficients): Double {
        val output = coefficients.b0 * input + z1
        z1 = coefficients.b1 * input - coefficients.a1 * output + z2
        z2 = coefficients.b2 * input - coefficients.a2 * output
        if (output.isFinite() && z1.isFinite() && z2.isFinite()) return output
        reset()
        return 0.0
    }

    fun reset() {
        z1 = 0.0
        z2 = 0.0
    }
}

object FilterCoefficientFactory {
    fun create(band: EqualizerBand, sampleRate: Int): List<BiquadCoefficients> {
        if (!band.enabled || sampleRate <= 0) return emptyList()
        val safeBand = band.copy(
            frequencyHz = band.frequencyHz.takeIf(Double::isFinite)
                ?.coerceIn(10.0, sampleRate * 0.49) ?: 1_000.0,
            gainDb = band.gainDb.takeIf(Double::isFinite)?.coerceIn(-24.0, 24.0) ?: 0.0,
            q = band.q.takeIf(Double::isFinite)?.coerceIn(0.05, 50.0) ?: 1.0,
            bandwidthOctaves = band.bandwidthOctaves?.takeIf(Double::isFinite)?.coerceIn(0.05, 10.0),
            shelfSlope = band.shelfSlope.takeIf(Double::isFinite)?.coerceIn(0.1, 1.0) ?: 1.0,
        )
        if (safeBand.type == EqualizerFilterType.TILT) {
            val halfGain = safeBand.gainDb / 2.0
            return listOf(
                createSingle(safeBand.copy(type = EqualizerFilterType.LOW_SHELF, gainDb = -halfGain), sampleRate),
                createSingle(safeBand.copy(type = EqualizerFilterType.HIGH_SHELF, gainDb = halfGain), sampleRate),
            ).filter(BiquadCoefficients::isFinite)
        }
        if (safeBand.type in setOf(EqualizerFilterType.LOW_PASS, EqualizerFilterType.HIGH_PASS)) {
            return butterworthQ(safeBand.order).map { q ->
                createSingle(safeBand.copy(q = q, bandwidthMode = EqualizerBandwidthMode.Q), sampleRate)
            }.filter(BiquadCoefficients::isFinite)
        }
        return listOf(createSingle(safeBand, sampleRate)).filter(BiquadCoefficients::isFinite)
    }

    private fun createSingle(band: EqualizerBand, sampleRate: Int): BiquadCoefficients {
        val omega = 2.0 * PI * band.frequencyHz / sampleRate
        val sinOmega = sin(omega)
        val cosOmega = cos(omega)
        val amplitude = 10.0.pow(band.gainDb / 40.0)
        val alphaQ = when (band.bandwidthMode) {
            EqualizerBandwidthMode.Q -> sinOmega / (2.0 * band.q)
            EqualizerBandwidthMode.OCTAVES -> {
                val bandwidth = band.bandwidthOctaves ?: 1.0
                val ratio = if (kotlin.math.abs(sinOmega) < 1e-12) 1.0 else omega / sinOmega
                sinOmega * sinh(ln(2.0) / 2.0 * bandwidth * ratio)
            }
        }
        val rootTerm = ((amplitude + 1.0 / amplitude) * (1.0 / band.shelfSlope - 1.0) + 2.0)
            .coerceAtLeast(0.0)
        val shelfAlpha = sinOmega / 2.0 * sqrt(rootTerm)
        val twoRootAAlpha = 2.0 * sqrt(amplitude) * shelfAlpha

        val raw = when (band.type) {
            EqualizerFilterType.LOW_PASS -> Raw(
                (1.0 - cosOmega) / 2.0,
                1.0 - cosOmega,
                (1.0 - cosOmega) / 2.0,
                1.0 + alphaQ,
                -2.0 * cosOmega,
                1.0 - alphaQ,
            )
            EqualizerFilterType.HIGH_PASS -> Raw(
                (1.0 + cosOmega) / 2.0,
                -(1.0 + cosOmega),
                (1.0 + cosOmega) / 2.0,
                1.0 + alphaQ,
                -2.0 * cosOmega,
                1.0 - alphaQ,
            )
            EqualizerFilterType.BAND_PASS_SKIRT -> Raw(
                sinOmega / 2.0,
                0.0,
                -sinOmega / 2.0,
                1.0 + alphaQ,
                -2.0 * cosOmega,
                1.0 - alphaQ,
            )
            EqualizerFilterType.BAND_PASS_PEAK -> Raw(
                alphaQ,
                0.0,
                -alphaQ,
                1.0 + alphaQ,
                -2.0 * cosOmega,
                1.0 - alphaQ,
            )
            EqualizerFilterType.NOTCH -> Raw(
                1.0,
                -2.0 * cosOmega,
                1.0,
                1.0 + alphaQ,
                -2.0 * cosOmega,
                1.0 - alphaQ,
            )
            EqualizerFilterType.ALL_PASS -> Raw(
                1.0 - alphaQ,
                -2.0 * cosOmega,
                1.0 + alphaQ,
                1.0 + alphaQ,
                -2.0 * cosOmega,
                1.0 - alphaQ,
            )
            EqualizerFilterType.PEAK -> Raw(
                1.0 + alphaQ * amplitude,
                -2.0 * cosOmega,
                1.0 - alphaQ * amplitude,
                1.0 + alphaQ / amplitude,
                -2.0 * cosOmega,
                1.0 - alphaQ / amplitude,
            )
            EqualizerFilterType.LOW_SHELF -> Raw(
                amplitude * ((amplitude + 1.0) - (amplitude - 1.0) * cosOmega + twoRootAAlpha),
                2.0 * amplitude * ((amplitude - 1.0) - (amplitude + 1.0) * cosOmega),
                amplitude * ((amplitude + 1.0) - (amplitude - 1.0) * cosOmega - twoRootAAlpha),
                (amplitude + 1.0) + (amplitude - 1.0) * cosOmega + twoRootAAlpha,
                -2.0 * ((amplitude - 1.0) + (amplitude + 1.0) * cosOmega),
                (amplitude + 1.0) + (amplitude - 1.0) * cosOmega - twoRootAAlpha,
            )
            EqualizerFilterType.HIGH_SHELF -> Raw(
                amplitude * ((amplitude + 1.0) + (amplitude - 1.0) * cosOmega + twoRootAAlpha),
                -2.0 * amplitude * ((amplitude - 1.0) + (amplitude + 1.0) * cosOmega),
                amplitude * ((amplitude + 1.0) + (amplitude - 1.0) * cosOmega - twoRootAAlpha),
                (amplitude + 1.0) - (amplitude - 1.0) * cosOmega + twoRootAAlpha,
                2.0 * ((amplitude - 1.0) - (amplitude + 1.0) * cosOmega),
                (amplitude + 1.0) - (amplitude - 1.0) * cosOmega - twoRootAAlpha,
            )
            EqualizerFilterType.TILT -> return BiquadCoefficients.UNITY
        }
        return raw.normalized()
    }

    private fun butterworthQ(order: Int): List<Double> = when (order) {
        4 -> listOf(0.54119610, 1.30656296)
        6 -> listOf(0.51763809, 0.70710678, 1.93185165)
        8 -> listOf(0.50979558, 0.60134489, 0.89997622, 2.56291545)
        else -> listOf(0.70710678)
    }

    private data class Raw(
        val b0: Double,
        val b1: Double,
        val b2: Double,
        val a0: Double,
        val a1: Double,
        val a2: Double,
    ) {
        fun normalized(): BiquadCoefficients {
            if (!a0.isFinite() || kotlin.math.abs(a0) < 1e-15) return BiquadCoefficients.UNITY
            return BiquadCoefficients(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
                .takeIf(BiquadCoefficients::isFinite)
                ?: BiquadCoefficients.UNITY
        }
    }
}

fun bandwidthOctavesToQ(bandwidthOctaves: Double, frequencyHz: Double, sampleRate: Int): Double {
    if (sampleRate <= 0 || frequencyHz <= 0.0 || !bandwidthOctaves.isFinite()) return 1.0
    val omega = 2.0 * PI * frequencyHz.coerceAtMost(sampleRate * 0.49) / sampleRate
    val sinOmega = sin(omega)
    if (kotlin.math.abs(sinOmega) < 1e-12) return 1.0
    return (1.0 / (2.0 * sinh(ln(2.0) / 2.0 * bandwidthOctaves * omega / sinOmega)))
        .takeIf(Double::isFinite)
        ?.coerceIn(0.05, 50.0)
        ?: 1.0
}

fun qToBandwidthOctaves(q: Double, frequencyHz: Double, sampleRate: Int): Double {
    if (sampleRate <= 0 || frequencyHz <= 0.0 || !q.isFinite() || q <= 0.0) return 1.0
    val omega = 2.0 * PI * frequencyHz.coerceAtMost(sampleRate * 0.49) / sampleRate
    val sinOmega = sin(omega)
    if (kotlin.math.abs(omega) < 1e-12) return 1.0
    val asinh = ln(1.0 / (2.0 * q) + sqrt(1.0 + 1.0 / (4.0 * q * q)))
    return (2.0 / ln(2.0) * sinOmega / omega * asinh)
        .takeIf(Double::isFinite)
        ?.coerceIn(0.05, 10.0)
        ?: 1.0
}

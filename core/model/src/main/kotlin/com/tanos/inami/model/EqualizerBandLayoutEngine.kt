package com.tanos.inami.model

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sqrt

data class EqualizerCurvePoint(
    val frequencyHz: Double,
    val gainDb: Double,
)

data class EqualizerBandLayoutRequest(
    val mode: EqualizerBandLayoutMode,
    val bandCount: Int,
    val minimumFrequencyHz: Double = 20.0,
    val maximumFrequencyHz: Double = 20_000.0,
    val spacing: EqualizerBandSpacing = EqualizerBandSpacing.LOGARITHMIC,
    val preserveCurrentCurve: Boolean = true,
)

data class EqualizerBandLayoutResult(
    val preset: EqualizerPreset,
    val rmsErrorDb: Double?,
    val maximumErrorDb: Double?,
    val warnings: List<String> = emptyList(),
)

data class EqualizerCurveFitResult(
    val bands: List<EqualizerBand>,
    val rmsErrorDb: Double,
    val maximumErrorDb: Double,
)

object EqualizerBandLayouts {
    private val five = doubleArrayOf(60.0, 250.0, 1_000.0, 4_000.0, 16_000.0)
    private val ten = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1_000.0, 2_000.0, 4_000.0, 8_000.0, 16_000.0)
    private val fifteen = doubleArrayOf(
        25.0, 40.0, 63.0, 100.0, 160.0, 250.0, 400.0, 630.0,
        1_000.0, 1_600.0, 2_500.0, 4_000.0, 6_300.0, 10_000.0, 16_000.0,
    )
    private val thirtyOne = doubleArrayOf(
        20.0, 25.0, 31.5, 40.0, 50.0, 63.0, 80.0, 100.0, 125.0, 160.0,
        200.0, 250.0, 315.0, 400.0, 500.0, 630.0, 800.0, 1_000.0, 1_250.0,
        1_600.0, 2_000.0, 2_500.0, 3_150.0, 4_000.0, 5_000.0, 6_300.0,
        8_000.0, 10_000.0, 12_500.0, 16_000.0, 20_000.0,
    )

    fun frequencies(request: EqualizerBandLayoutRequest): List<Double> = when (request.mode) {
        EqualizerBandLayoutMode.FIVE_BAND -> five.toList()
        EqualizerBandLayoutMode.TEN_BAND -> ten.toList()
        EqualizerBandLayoutMode.FIFTEEN_BAND -> fifteen.toList()
        EqualizerBandLayoutMode.TWENTY_BAND -> logarithmic(20, 20.0, 20_000.0)
        EqualizerBandLayoutMode.THIRTY_ONE_BAND -> thirtyOne.toList()
        EqualizerBandLayoutMode.CUSTOM -> logarithmic(
            request.bandCount.coerceIn(3, 31),
            request.minimumFrequencyHz.coerceAtLeast(10.0),
            request.maximumFrequencyHz.coerceAtMost(40_000.0),
        )
    }

    fun layout(request: EqualizerBandLayoutRequest, frequencies: List<Double>): EqualizerBandLayout =
        EqualizerBandLayout(
            mode = request.mode,
            preferredBandCount = frequencies.size,
            minimumFrequencyHz = frequencies.firstOrNull() ?: 20.0,
            maximumFrequencyHz = frequencies.lastOrNull() ?: 20_000.0,
            spacing = when (request.mode) {
                EqualizerBandLayoutMode.THIRTY_ONE_BAND -> EqualizerBandSpacing.THIRD_OCTAVE
                EqualizerBandLayoutMode.FIVE_BAND,
                EqualizerBandLayoutMode.TEN_BAND,
                EqualizerBandLayoutMode.FIFTEEN_BAND -> EqualizerBandSpacing.OCTAVE
                EqualizerBandLayoutMode.TWENTY_BAND -> EqualizerBandSpacing.LOGARITHMIC
                EqualizerBandLayoutMode.CUSTOM -> request.spacing
            },
        )

    fun infer(bands: List<EqualizerBand>): EqualizerBandLayout {
        val frequencies = bands
            .filter(EqualizerBand::isSimpleCompatible)
            .sortedBy(EqualizerBand::frequencyHz)
            .map(EqualizerBand::frequencyHz)
        val candidates = listOf(
            EqualizerBandLayoutMode.FIVE_BAND to five.toList(),
            EqualizerBandLayoutMode.TEN_BAND to ten.toList(),
            EqualizerBandLayoutMode.FIFTEEN_BAND to fifteen.toList(),
            EqualizerBandLayoutMode.TWENTY_BAND to logarithmic(20, 20.0, 20_000.0),
            EqualizerBandLayoutMode.THIRTY_ONE_BAND to thirtyOne.toList(),
        )
        val named = candidates.firstOrNull { (_, expected) -> frequencies.matches(expected) }
        return if (named != null) {
            layout(
                EqualizerBandLayoutRequest(named.first, named.second.size),
                named.second,
            )
        } else {
            EqualizerBandLayout(
                mode = EqualizerBandLayoutMode.CUSTOM,
                preferredBandCount = frequencies.size.coerceAtLeast(1),
                minimumFrequencyHz = frequencies.firstOrNull() ?: 20.0,
                maximumFrequencyHz = frequencies.lastOrNull() ?: 20_000.0,
                spacing = EqualizerBandSpacing.CUSTOM,
            )
        }
    }

    fun logarithmic(count: Int, minimumHz: Double, maximumHz: Double): List<Double> {
        val safeCount = count.coerceAtLeast(2)
        val minimum = minimumHz.coerceAtLeast(10.0)
        val maximum = maximumHz.coerceAtLeast(minimum * 1.01)
        return List(safeCount) { index ->
            minimum * (maximum / minimum).pow(index.toDouble() / (safeCount - 1).toDouble())
        }
    }

    private fun List<Double>.matches(other: List<Double>): Boolean = size == other.size &&
        zip(other).all { (actual, expected) -> abs(log2(actual / expected)) <= 1.0 / 96.0 }
}

object EqualizerAutomaticQ {
    fun apply(bands: List<EqualizerBand>): List<EqualizerBand> {
        val sorted = bands.sortedBy(EqualizerBand::frequencyHz)
        val automatic = sorted.filter {
            it.qBehavior == BandQBehavior.AUTOMATIC_FROM_SPACING && it.isSimpleCompatible()
        }
        if (automatic.size < 2) return sorted
        val qById = automatic.mapIndexed { index, band -> band.id to qAt(automatic, index) }.toMap()
        return sorted.map { band -> qById[band.id]?.let { band.copy(q = it) } ?: band }
    }

    private fun qAt(sorted: List<EqualizerBand>, index: Int): Double {
        val center = sorted[index].frequencyHz.coerceAtLeast(10.0)
        val lower: Double
        val upper: Double
        when (index) {
            0 -> {
                val ratio = (sorted[1].frequencyHz / center).coerceAtLeast(1.0001)
                lower = center / sqrt(ratio)
                upper = sqrt(center * sorted[1].frequencyHz)
            }
            sorted.lastIndex -> {
                val previous = sorted[index - 1].frequencyHz.coerceAtLeast(10.0)
                val ratio = (center / previous).coerceAtLeast(1.0001)
                lower = sqrt(previous * center)
                upper = center * sqrt(ratio)
            }
            else -> {
                lower = sqrt(sorted[index - 1].frequencyHz * center)
                upper = sqrt(center * sorted[index + 1].frequencyHz)
            }
        }
        val bandwidth = log2((upper / lower).coerceAtLeast(1.0001))
        val power = 2.0.pow(bandwidth)
        return (sqrt(power) / (power - 1.0).coerceAtLeast(1e-6)).coerceIn(0.1, 12.0)
    }
}

object EqualizerCurveFitter {
    fun samplePreset(
        preset: EqualizerPreset,
        pointCount: Int = 512,
        includePreamp: Boolean = false,
    ): List<EqualizerCurvePoint> = EqualizerBandLayouts.logarithmic(pointCount, 20.0, 20_000.0).map { frequency ->
        EqualizerCurvePoint(
            frequencyHz = frequency,
            gainDb = responseDb(preset.bands, frequency) + if (includePreamp) preset.preamp.userPreampDb else 0.0,
        )
    }

    fun fit(
        target: List<EqualizerCurvePoint>,
        desiredCenters: List<Double>,
        idFactory: (Int) -> String,
        gainBounds: ClosedFloatingPointRange<Double> = -24.0..24.0,
    ): EqualizerCurveFitResult {
        val safeTarget = target
            .filter { it.frequencyHz.isFinite() && it.frequencyHz > 0.0 && it.gainDb.isFinite() }
            .sortedBy(EqualizerCurvePoint::frequencyHz)
        if (safeTarget.isEmpty() || desiredCenters.isEmpty()) return EqualizerCurveFitResult(emptyList(), 0.0, 0.0)
        var bands = EqualizerAutomaticQ.apply(desiredCenters.sorted().mapIndexed { index, frequency ->
            EqualizerBand(
                id = idFactory(index),
                type = EqualizerFilterType.PEAK,
                frequencyHz = frequency,
                gainDb = interpolate(safeTarget, frequency).coerceIn(gainBounds),
                qBehavior = BandQBehavior.AUTOMATIC_FROM_SPACING,
                generatedByLayout = true,
                layoutPosition = index,
                generatedBySimpleMode = true,
                label = "Band ${index + 1}",
            )
        })
        var bestError = error(safeTarget, bands)
        for (step in listOf(1.0, 0.5, 0.25, 0.1)) {
            repeat(10) {
                val beforeSweep = bestError.first
                for (index in bands.indices) {
                    val original = bands[index]
                    for (direction in listOf(-1.0, 1.0)) {
                        val candidateBand = original.copy(gainDb = (original.gainDb + direction * step).coerceIn(gainBounds))
                        val candidate = bands.toMutableList().also { it[index] = candidateBand }
                        val candidateError = error(safeTarget, candidate)
                        if (candidateError.first < bestError.first) {
                            bands = candidate
                            bestError = candidateError
                        }
                    }
                }
                if (beforeSweep - bestError.first < 0.02) return@repeat
            }
        }
        return EqualizerCurveFitResult(bands, bestError.first, bestError.second)
    }

    fun applyLayout(
        preset: EqualizerPreset,
        request: EqualizerBandLayoutRequest,
        idFactory: (Int) -> String,
    ): EqualizerBandLayoutResult {
        val frequencies = EqualizerBandLayouts.frequencies(request)
        val editable = preset.bands.filter(EqualizerBand::isSimpleCompatible)
        val locked = preset.bands.filterNot(EqualizerBand::isSimpleCompatible)
        val target = if (request.preserveCurrentCurve && editable.isNotEmpty()) {
            samplePreset(preset.copy(preamp = PreampConfig(), bands = editable))
        } else {
            frequencies.map { EqualizerCurvePoint(it, 0.0) }
        }
        val fit = fit(target, frequencies, idFactory)
        val warnings = buildList {
            if (locked.isNotEmpty()) add("${locked.size} advanced filters remain active.")
            if (fit.maximumErrorDb > 2.0) add("Curve conversion changed the response by up to ${formatCompact(fit.maximumErrorDb)} dB.")
        }
        return EqualizerBandLayoutResult(
            preset = preset.copy(
                bandLayout = EqualizerBandLayouts.layout(request, frequencies),
                bands = (fit.bands + locked).sortedBy(EqualizerBand::frequencyHz),
            ),
            rmsErrorDb = fit.rmsErrorDb,
            maximumErrorDb = fit.maximumErrorDb,
            warnings = warnings,
        )
    }

    fun fitDrawnCurve(
        preset: EqualizerPreset,
        target: List<EqualizerCurvePoint>,
    ): EqualizerBandLayoutResult {
        val editable = preset.bands.filter(EqualizerBand::isSimpleCompatible).sortedBy(EqualizerBand::frequencyHz)
        if (editable.isEmpty()) return EqualizerBandLayoutResult(preset, null, null, listOf("No graphic bands are available."))
        val locked = preset.bands.filterNot(EqualizerBand::isSimpleCompatible)
        val adjustedTarget = target.map { point ->
            point.copy(gainDb = point.gainDb - responseDb(locked, point.frequencyHz))
        }
        val ids = editable.map(EqualizerBand::id)
        val fit = fit(
            target = adjustedTarget,
            desiredCenters = editable.map(EqualizerBand::frequencyHz),
            idFactory = { index -> ids[index] },
        )
        return EqualizerBandLayoutResult(
            preset = preset.copy(bands = (fit.bands + locked).sortedBy(EqualizerBand::frequencyHz)),
            rmsErrorDb = fit.rmsErrorDb,
            maximumErrorDb = fit.maximumErrorDb,
            warnings = if (fit.maximumErrorDb > 2.0) {
                listOf("Curve drawing differs by up to ${formatCompact(fit.maximumErrorDb)} dB.")
            } else {
                emptyList()
            },
        )
    }

    fun responseDb(bands: List<EqualizerBand>, frequencyHz: Double): Double = bands
        .asSequence()
        .filter(EqualizerBand::enabled)
        .sumOf { band -> approximateBandResponse(band, frequencyHz) }

    private fun approximateBandResponse(band: EqualizerBand, frequencyHz: Double): Double {
        val octaveDistance = log2(frequencyHz.coerceAtLeast(1.0) / band.frequencyHz.coerceAtLeast(1.0))
        val q = band.q.coerceIn(0.05, 50.0)
        val bell = 1.0 / (1.0 + (octaveDistance * q * 2.0).pow(2.0))
        return when (band.type) {
            EqualizerFilterType.PEAK -> band.gainDb * bell
            EqualizerFilterType.LOW_SHELF -> band.gainDb / (1.0 + 2.0.pow(octaveDistance * 4.0 / band.shelfSlope.coerceAtLeast(0.1)))
            EqualizerFilterType.HIGH_SHELF -> band.gainDb / (1.0 + 2.0.pow(-octaveDistance * 4.0 / band.shelfSlope.coerceAtLeast(0.1)))
            EqualizerFilterType.NOTCH -> -24.0 * bell
            EqualizerFilterType.TILT -> band.gainDb * octaveDistance.coerceIn(-1.0, 1.0)
            else -> 0.0
        }
    }

    private fun error(target: List<EqualizerCurvePoint>, bands: List<EqualizerBand>): Pair<Double, Double> {
        var squared = 0.0
        var maximum = 0.0
        target.forEach { point ->
            val difference = responseDb(bands, point.frequencyHz) - point.gainDb
            squared += difference * difference
            maximum = maxOf(maximum, abs(difference))
        }
        return sqrt(squared / target.size.coerceAtLeast(1)) to maximum
    }

    private fun interpolate(points: List<EqualizerCurvePoint>, frequencyHz: Double): Double {
        if (frequencyHz <= points.first().frequencyHz) return points.first().gainDb
        if (frequencyHz >= points.last().frequencyHz) return points.last().gainDb
        val upperIndex = points.indexOfFirst { it.frequencyHz >= frequencyHz }.coerceAtLeast(1)
        val lower = points[upperIndex - 1]
        val upper = points[upperIndex]
        val fraction = ln(frequencyHz / lower.frequencyHz) / ln(upper.frequencyHz / lower.frequencyHz)
        return lower.gainDb + (upper.gainDb - lower.gainDb) * fraction
    }
}

fun EqualizerPreset.withResolvedEditorMetadata(idFactory: (Int) -> String): EqualizerPreset {
    val normalizedBands = bands.map { band ->
        if (band.generatedBySimpleMode && band.qBehavior == BandQBehavior.MANUAL) {
            band.copy(qBehavior = BandQBehavior.AUTOMATIC_FROM_SPACING)
        } else {
            band
        }
    }
    if (normalizedBands.any(EqualizerBand::isSimpleCompatible)) {
        return copy(
            formatVersion = maxOf(formatVersion, 2),
            bandLayout = bandLayout ?: EqualizerBandLayouts.infer(normalizedBands),
            bands = EqualizerAutomaticQ.apply(normalizedBands),
        )
    }
    val request = EqualizerBandLayoutRequest(EqualizerBandLayoutMode.TEN_BAND, 10)
    return EqualizerCurveFitter.applyLayout(
        copy(formatVersion = maxOf(formatVersion, 2), bands = normalizedBands),
        request,
        idFactory,
    ).preset
}

fun EqualizerBand.isSimpleCompatible(): Boolean =
    type == EqualizerFilterType.PEAK && channelTarget == EqualizerChannelTarget.ALL

fun EqualizerFilterType.supportsGainControl(): Boolean = when (this) {
    EqualizerFilterType.PEAK,
    EqualizerFilterType.LOW_SHELF,
    EqualizerFilterType.HIGH_SHELF,
    EqualizerFilterType.TILT -> true
    else -> false
}

fun formatFrequency(frequencyHz: Double): String {
    val safe = frequencyHz.takeIf(Double::isFinite)?.coerceAtLeast(0.0) ?: 0.0
    return if (safe < 1_000.0) {
        "${formatCompact(safe)} Hz"
    } else {
        "${formatCompact(safe / 1_000.0, 2)} kHz"
    }
}

fun formatGain(gainDb: Double): String {
    val normalized = if (abs(gainDb) < 0.0005) 0.0 else gainDb
    val prefix = if (normalized > 0.0) "+" else ""
    return "$prefix${String.format(java.util.Locale.ROOT, "%.1f", normalized)} dB"
}

fun parseFrequencyInput(value: String): Double? {
    val normalized = value.trim().lowercase().replace(',', '.').replace(" ", "")
    val multiplier = if (normalized.endsWith("khz") || normalized.endsWith("k")) 1_000.0 else 1.0
    val number = normalized.removeSuffix("khz").removeSuffix("hz").removeSuffix("k").toDoubleOrNull() ?: return null
    return (number * multiplier).takeIf { it.isFinite() && it in 10.0..40_000.0 }
}

fun parseGainInput(value: String): Double? = value.trim().lowercase().replace(',', '.')
    .removeSuffix("db").trim().toDoubleOrNull()?.takeIf { it.isFinite() && it in -24.0..24.0 }

private fun formatCompact(value: Double, decimals: Int = 1): String {
    val rounded = String.format(java.util.Locale.ROOT, "%.${decimals}f", value)
    return rounded.trimEnd('0').trimEnd('.')
}

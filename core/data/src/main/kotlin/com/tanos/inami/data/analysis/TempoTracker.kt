package com.tanos.inami.data.analysis

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

internal data class TempoConsensus(val bpm: Float, val confidence: Float)

/**
 * Song tempo from several slices voting together.
 *
 * The onset envelope runs at a fixed [ENVELOPE_RATE_HZ] whatever the sample rate, on overlapping [SMOOTHING_HOPS]
 * windows, so where a beat falls against the frame grid does not matter: 512-sample frames read a song 12 ms later
 * (one MP3 decoder delay) as another tempo. Onsets are taken per band, because a sustained bass line hides the hats
 * and snare in full-band energy. Every slice scores the whole BPM range and the scores are summed, so a tempo the
 * slices share outranks one slice's strongest guess, and disagreement shows up as lower confidence.
 */
internal object TempoTracker {
    const val ENVELOPE_RATE_HZ = 200.0
    const val MIN_BPM = 60f
    const val MAX_BPM = 200f
    private const val BPM_STEP = 0.25f
    private const val SMOOTHING_HOPS = 4
    private const val LOCAL_MEAN_SECONDS = 0.5f
    private const val MIN_SECONDS = 4f
    private const val EPSILON = 1e-9
    private const val LOW_BAND_HZ = 200.0
    private const val HIGH_BAND_HZ = 3_000.0
    private const val PRIOR_CENTER_BPM = 120.0
    private const val PRIOR_WIDTH = 0.45
    private const val HARMONIC_WEIGHT = 0.5f
    private const val TIE_RATIO = 0.9f
    private const val METRICAL_TOLERANCE = 0.03f
    private val OCTAVE_RATIOS = floatArrayOf(2f, 0.5f)
    private val BINS = ((MAX_BPM - MIN_BPM) / BPM_STEP).roundToInt() + 1

    fun hopFrames(sampleRate: Int): Int = (sampleRate / ENVELOPE_RATE_HZ).roundToInt().coerceAtLeast(1)

    /** Per-hop energy of a mono downmix in three bands: below [LOW_BAND_HZ], up to [HIGH_BAND_HZ], and above. */
    class Envelope(sampleRate: Int) {
        private val hopFrames = hopFrames(sampleRate)
        val rate: Float = sampleRate.toFloat() / hopFrames
        private val lowCoefficient = onePole(LOW_BAND_HZ, sampleRate)
        private val highCoefficient = onePole(HIGH_BAND_HZ, sampleRate)
        private var lowState = 0.0
        private var highState = 0.0
        private var lowSum = 0.0
        private var midSum = 0.0
        private var highSum = 0.0
        private var fill = 0
        private val low = Sink()
        private val mid = Sink()
        private val high = Sink()

        val hops: Int get() = low.size

        fun accept(samples: ShortArray, count: Int, channels: Int, from: Int = 0) {
            val scale = 1.0 / (32_768.0 * channels)
            val end = from + count
            var index = from
            while (index + channels <= end) {
                var mixed: Int
                if (channels == 2) {
                    mixed = samples[index] + samples[index + 1]
                } else {
                    mixed = 0
                    for (channel in 0 until channels) mixed += samples[index + channel]
                }
                index += channels
                val value = mixed * scale
                lowState += lowCoefficient * (value - lowState)
                highState += highCoefficient * (value - highState)
                val middle = highState - lowState
                val top = value - highState
                lowSum += lowState * lowState
                midSum += middle * middle
                highSum += top * top
                if (++fill == hopFrames) {
                    low.add((lowSum / hopFrames).toFloat())
                    mid.add((midSum / hopFrames).toFloat())
                    high.add((highSum / hopFrames).toFloat())
                    lowSum = 0.0
                    midSum = 0.0
                    highSum = 0.0
                    fill = 0
                }
            }
        }

        internal fun bands(): List<FloatArray> = listOf(low.toArray(), mid.toArray(), high.toArray())

        private fun onePole(cutoffHz: Double, sampleRate: Int): Double =
            1.0 - exp(-2.0 * PI * cutoffHz / sampleRate)
    }

    fun estimate(envelopes: List<Envelope>): TempoConsensus {
        val curves = envelopes.mapNotNull { envelope -> tempoCurve(onsetStrength(envelope.bands(), envelope.rate), envelope.rate) }
        return vote(curves)
    }

    private fun vote(curves: List<FloatArray>): TempoConsensus {
        if (curves.isEmpty()) return TempoConsensus(0f, 0f)
        val total = FloatArray(BINS)
        for (curve in curves) for (bin in 0 until BINS) total[bin] += curve[bin]
        var strongest = 0
        for (bin in 1 until BINS) if (total[bin] > total[strongest]) strongest = bin
        val mean = total.average().toFloat()
        if (mean <= 0f || total[strongest] <= 0f) return TempoConsensus(0f, 0f)
        // nudged by a few milliseconds could swap levels. Ties go to the level nearest the prior centre instead.
        var peak = strongest
        var rivalScore = 0f
        for (ratio in OCTAVE_RATIOS) {
            val rival = peakNear(total, bpmOf(strongest.toFloat()) * ratio) ?: continue
            if (total[rival] > rivalScore) rivalScore = total[rival]
            if (total[rival] >= TIE_RATIO * total[strongest] && priorDistance(rival) < priorDistance(peak)) peak = rival
        }
        val offset = if (peak in 1 until BINS - 1) {
            val left = total[peak - 1]
            val center = total[peak]
            val right = total[peak + 1]
            val denominator = left - 2f * center + right
            if (denominator == 0f) 0f else (0.5f * (left - right) / denominator).coerceIn(-0.5f, 0.5f)
        } else {
            0f
        }
        val margin = ((total[strongest] - rivalScore) / (total[strongest] * (1f - TIE_RATIO).coerceAtLeast(0.01f))).coerceIn(0f, 1f)
        val confidence = ((total[peak] / mean - 1f) / 4f).coerceIn(0f, 1f) * (0.5f + 0.5f * margin)
        return TempoConsensus(bpmOf(peak + offset), confidence)
    }

    fun beatPhaseSeconds(envelope: Envelope, bpm: Float): Float {
        if (bpm <= 0f) return 0f
        val onsets = onsetStrength(envelope.bands(), envelope.rate)
        val period = 60f * envelope.rate / bpm
        if (onsets.isEmpty() || period < 1f) return 0f
        var bestPhase = 0
        var bestScore = -1f
        for (phase in 0 until period.toInt().coerceAtLeast(1)) {
            var score = 0f
            var beat = phase.toFloat()
            while (beat < onsets.size) {
                score += onsets[beat.roundToInt().coerceAtMost(onsets.lastIndex)]
                beat += period
            }
            if (score > bestScore) {
                bestScore = score
                bestPhase = phase
            }
        }
        return (bestPhase + SMOOTHING_HOPS / 2f + 0.5f) / envelope.rate
    }

    private fun bpmOf(bin: Float): Float = MIN_BPM + bin * BPM_STEP

    private fun priorDistance(bin: Int): Double = kotlin.math.abs(ln(bpmOf(bin.toFloat()) / PRIOR_CENTER_BPM))

    private fun peakNear(total: FloatArray, bpm: Float): Int? {
        if (bpm < MIN_BPM || bpm > MAX_BPM) return null
        val from = (((bpm * (1f - METRICAL_TOLERANCE)) - MIN_BPM) / BPM_STEP).toInt().coerceIn(0, BINS - 1)
        val to = (((bpm * (1f + METRICAL_TOLERANCE)) - MIN_BPM) / BPM_STEP).toInt().coerceIn(0, BINS - 1)
        var best = from
        for (bin in from..to) if (total[bin] > total[best]) best = bin
        val left = if (best > 0) total[best - 1] else 0f
        val right = if (best < BINS - 1) total[best + 1] else 0f
        return best.takeIf { total[it] >= left && total[it] >= right }
    }

    fun onsetStrength(bands: List<FloatArray>, envelopeRate: Float): FloatArray {
        val length = bands.minOf { it.size } - SMOOTHING_HOPS
        if (length < 2) return FloatArray(0)
        val onsets = FloatArray(length)
        val radius = (envelopeRate * LOCAL_MEAN_SECONDS / 2f).roundToInt().coerceAtLeast(1)
        val logEnergy = FloatArray(length + 1)
        val flux = FloatArray(length)
        val prefix = DoubleArray(length + 1)
        for (hops in bands) {
            var window = 0.0
            for (index in 0 until length + SMOOTHING_HOPS) {
                window += hops[index]
                if (index >= SMOOTHING_HOPS) window -= hops[index - SMOOTHING_HOPS]
                if (index >= SMOOTHING_HOPS - 1) {
                    logEnergy[index - SMOOTHING_HOPS + 1] = ln(window.coerceAtLeast(0.0) / SMOOTHING_HOPS + EPSILON).toFloat()
                }
            }
            for (index in 0 until length) flux[index] = (logEnergy[index + 1] - logEnergy[index]).coerceAtLeast(0f)
            for (index in 0 until length) prefix[index + 1] = prefix[index] + flux[index]
            for (index in 0 until length) {
                val from = (index - radius).coerceAtLeast(0)
                val to = (index + radius + 1).coerceAtMost(length)
                val localMean = (prefix[to] - prefix[from]) / (to - from)
                onsets[index] += (flux[index] - localMean).toFloat().coerceAtLeast(0f)
            }
        }
        return onsets
    }

    fun tempoCurve(onsets: FloatArray, envelopeRate: Float): FloatArray? {
        if (onsets.size < envelopeRate * MIN_SECONDS) return null
        val longestLag = 2f * 60f * envelopeRate / MIN_BPM
        val maxLag = (longestLag.toInt() + 2).coerceAtMost(onsets.size - 1)
        val correlation = FloatArray(maxLag + 1)
        for (lag in 1..maxLag) {
            var sum = 0.0
            for (index in lag until onsets.size) sum += onsets[index] * onsets[index - lag]
            correlation[lag] = (sum / (onsets.size - lag)).toFloat()
        }
        fun at(lag: Float): Float {
            if (lag >= maxLag) return 0f
            val low = lag.toInt()
            val fraction = lag - low
            return correlation[low] * (1f - fraction) + correlation[low + 1] * fraction
        }
        val curve = FloatArray(BINS)
        var sum = 0.0
        for (bin in 0 until BINS) {
            val bpm = MIN_BPM + bin * BPM_STEP
            val lag = 60f * envelopeRate / bpm
            val prior = exp(-0.5 * squared(ln(bpm / PRIOR_CENTER_BPM) / PRIOR_WIDTH)).toFloat()
            val score = ((at(lag) + HARMONIC_WEIGHT * at(2f * lag)) * prior).coerceAtLeast(0f)
            curve[bin] = score
            sum += score
        }
        val mean = (sum / BINS).toFloat()
        if (mean <= 0f) return null
        for (bin in 0 until BINS) curve[bin] /= mean
        return curve
    }

    private class Sink {
        private var values = FloatArray(1_024)
        var size = 0
            private set

        fun add(value: Float) {
            if (size == values.size) values = values.copyOf(size * 2)
            values[size++] = value
        }

        fun toArray(): FloatArray = values.copyOf(size)
    }

    private fun squared(value: Double): Double = value * value
}

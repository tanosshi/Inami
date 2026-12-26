package com.tanos.inami.provider.scrapers.recognition

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.zip.CRC32
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin

/**
 * The loudest points of a recording in time and frequency, in the format Shazam matches. The sound can't be rebuilt
 * from it. Audio goes in as it is heard ([add]), so [encode] can be asked for at any moment while listening goes on.
 *
 * Adapted from Metrolist's ShazamSignatureGenerator (GPL-3.0). Not thread-safe.
 */
internal class AudioFingerprint {
    private class Peak(val pass: Int, val magnitude: Int, val bin: Int)

    private val samples = DoubleArray(FFT_SIZE)
    private var samplePosition = 0
    private val pending = ShortArray(HOP)
    private var pendingCount = 0

    private val real = DoubleArray(FFT_SIZE)
    private val imaginary = DoubleArray(FFT_SIZE)
    private val spectra = Array(HISTORY) { DoubleArray(BINS) }
    private val spreads = Array(HISTORY) { DoubleArray(BINS) }
    private var passes = 0
    private val bands = Array(BAND_COUNT) { ArrayList<Peak>() }

    var sampleCount = 0
        private set

    val durationMs: Long get() = sampleCount * 1_000L / SAMPLE_RATE

    /** Takes 16-bit mono sound at [SAMPLE_RATE]. */
    fun add(pcm: ShortArray, count: Int = pcm.size) {
        for (index in 0 until count) {
            pending[pendingCount++] = pcm[index]
            if (pendingCount == HOP) {
                pendingCount = 0
                addHop()
            }
        }
    }

    private fun addHop() {
        for (sample in pending) {
            samples[samplePosition] = sample.toDouble()
            samplePosition = (samplePosition + 1) and (FFT_SIZE - 1)
        }
        sampleCount += HOP
        val slot = passes and HISTORY_MASK
        transform(spectra[slot])
        spread(slot)
        passes++
        if (passes > PEAK_DELAY) findPeaks()
    }

    private fun transform(output: DoubleArray) {
        for (index in 0 until FFT_SIZE) {
            real[BIT_REVERSED[index]] = samples[(samplePosition + index) and (FFT_SIZE - 1)] * WINDOW[index]
        }
        imaginary.fill(0.0)
        var length = 2
        while (length <= FFT_SIZE) {
            val half = length / 2
            val step = FFT_SIZE / length
            var start = 0
            while (start < FFT_SIZE) {
                for (offset in 0 until half) {
                    val even = start + offset
                    val odd = even + half
                    val cosine = COSINES[offset * step]
                    val sine = SINES[offset * step]
                    val oddReal = real[odd] * cosine - imaginary[odd] * sine
                    val oddImaginary = real[odd] * sine + imaginary[odd] * cosine
                    real[odd] = real[even] - oddReal
                    imaginary[odd] = imaginary[even] - oddImaginary
                    real[even] += oddReal
                    imaginary[even] += oddImaginary
                }
                start += length
            }
            length *= 2
        }
        for (bin in output.indices) {
            output[bin] = max((real[bin] * real[bin] + imaginary[bin] * imaginary[bin]) / POWER_SCALE, MIN_POWER)
        }
    }

    /** Widens every spectrum over its neighbours in frequency and time; a peak has to stand out from that. */
    private fun spread(slot: Int) {
        val current = spreads[slot]
        spectra[slot].copyInto(current)
        for (bin in 0 until BINS - 2) current[bin] = max(current[bin], max(current[bin + 1], current[bin + 2]))
        val previous = spreads[(slot - 1) and HISTORY_MASK]
        val third = spreads[(slot - 3) and HISTORY_MASK]
        val sixth = spreads[(slot - 6) and HISTORY_MASK]
        for (bin in 0 until BINS) {
            previous[bin] = max(previous[bin], current[bin])
            third[bin] = max(third[bin], previous[bin])
            sixth[bin] = max(sixth[bin], third[bin])
        }
    }

    private fun findPeaks() {
        val spectrum = spectra[(passes - PEAK_DELAY) and HISTORY_MASK]
        val around = spreads[(passes - PEAK_DELAY - 3) and HISTORY_MASK]
        for (bin in FIRST_BIN until BINS - 8) {
            val power = spectrum[bin]
            if (power < MIN_PEAK_POWER || power < around[bin]) continue
            if (NEIGHBOUR_BINS.any { power <= around[bin + it] }) continue
            if (NEIGHBOUR_PASSES.any { power <= spreads[(passes + it) and HISTORY_MASK][bin - 1] }) continue

            val magnitude = magnitudeOf(power)
            val before = magnitudeOf(spectrum[bin - 1])
            val after = magnitudeOf(spectrum[bin + 1])
            val exactBin = bin * 64.0 + (after - before) * 32 / (magnitude * 2 - before - after)
            val band = bandOf(exactBin * SAMPLE_RATE / 2.0 / 1024.0 / 64.0) ?: continue
            bands[band] += Peak(passes - PEAK_DELAY, magnitude.toInt(), exactBin.toInt())
        }
    }

    private fun magnitudeOf(power: Double): Double = ln(max(MIN_PEAK_POWER, power)) * 1477.3 + 6144

    private fun bandOf(hertz: Double): Int? = when {
        hertz < 250.0 -> null
        hertz < 520.0 -> 0
        hertz < 1450.0 -> 1
        hertz < 3500.0 -> 2
        hertz <= 5500.0 -> 3
        else -> null
    }

    /** Everything heard so far as the data URI Shazam takes. */
    fun encode(): String {
        val encodedBands = bands.mapIndexedNotNull { band, peaks -> peaks.takeIf { it.isNotEmpty() }?.let { band to encodeBand(it) } }
        val contentSize = encodedBands.sumOf { (_, bytes) -> 8 + paddedSize(bytes.size) }
        val buffer = ByteBuffer.allocate(HEADER_SIZE + 8 + contentSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(0xcafe2580.toInt()).putInt(0).putInt(contentSize + 8).putInt(0x94119c00.toInt())
        buffer.putInt(0).putInt(0).putInt(0).putInt(SAMPLE_RATE_ID shl 27).putInt(0).putInt(0)
        buffer.putInt((sampleCount + SAMPLE_RATE * 0.24).toInt()).putInt((15 shl 19) + 0x40000)
        buffer.putInt(0x40000000).putInt(contentSize + 8)
        for ((band, bytes) in encodedBands) {
            buffer.putInt(0x60030040 + band).putInt(bytes.size).put(bytes)
            buffer.position(buffer.position() + paddedSize(bytes.size) - bytes.size)
        }
        val checksum = CRC32().apply { update(buffer.array(), 8, buffer.capacity() - 8) }
        buffer.putInt(4, checksum.value.toInt())
        return URI_PREFIX + Base64.getEncoder().encodeToString(buffer.array())
    }

    private fun encodeBand(peaks: List<Peak>): ByteArray {
        // A peak takes 5 bytes, and 5 more when its distance to the one before doesn't fit in a byte.
        val buffer = ByteBuffer.allocate(peaks.size * 10).order(ByteOrder.LITTLE_ENDIAN)
        var previous = 0
        for (peak in peaks) {
            if (peak.pass - previous >= 255) {
                buffer.put(0xff.toByte()).putInt(peak.pass)
                previous = peak.pass
            }
            buffer.put((peak.pass - previous).toByte()).putShort(peak.magnitude.toShort()).putShort(peak.bin.toShort())
            previous = peak.pass
        }
        return buffer.array().copyOf(buffer.position())
    }

    private fun paddedSize(size: Int): Int = (size + 3) / 4 * 4

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val SAMPLE_RATE_ID = 3
        private const val HOP = 128
        private const val FFT_SIZE = 2_048
        private const val BINS = FFT_SIZE / 2 + 1
        private const val HISTORY = 256
        private const val HISTORY_MASK = HISTORY - 1
        private const val PEAK_DELAY = 46
        private const val FIRST_BIN = 10
        private const val BAND_COUNT = 4
        private const val HEADER_SIZE = 48
        private const val POWER_SCALE = 131_072.0
        private const val MIN_POWER = 1e-10
        private const val MIN_PEAK_POWER = 1.0 / 64.0
        private const val URI_PREFIX = "data:audio/vnd.shazam.sig;base64,"

        private val NEIGHBOUR_BINS = intArrayOf(-10, -7, -4, -3, 1, 2, 5, 8)
        private val NEIGHBOUR_PASSES = intArrayOf(-53, -45, 165, 172, 179, 186, 193, 200, 214, 221, 228, 235, 242, 249)

        private val WINDOW = DoubleArray(FFT_SIZE) { 0.5 * (1.0 - cos(2.0 * PI * (it + 1) / (FFT_SIZE + 1))) }
        private val COSINES = DoubleArray(FFT_SIZE / 2) { cos(-2.0 * PI * it / FFT_SIZE) }
        private val SINES = DoubleArray(FFT_SIZE / 2) { sin(-2.0 * PI * it / FFT_SIZE) }
        private val BIT_REVERSED = IntArray(FFT_SIZE) { Integer.reverse(it) ushr (Integer.numberOfLeadingZeros(FFT_SIZE) + 1) }
    }
}

package com.tanos.inami.externalaudio.lab

import com.tanos.inami.externalaudio.UsbPcmEncoding
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Test signals and the checks on what reached the DAC. Samples are left-justified 32-bit integers throughout. */
internal object LabAudio {
    const val TONE_HZ = 997.0
    private const val TONE_LEVEL = 0.5
    private const val DOP_IDLE = 0x6969
    private const val MINIMUM_SNR_DB = 80.0

    /** Noise whose samples are never near zero, so silence the engine adds can be told apart from audio. */
    fun noise(random: Random, frames: Int, channels: Int, encoding: UsbPcmEncoding): IntArray {
        val mask = if (encoding.significantBits == 32) -1 else -1 shl (32 - encoding.significantBits)
        return IntArray(frames * channels) {
            val magnitude = random.nextInt(1 shl 26, 1_900_000_000)
            (if (random.nextBoolean()) magnitude else -magnitude) and mask
        }
    }

    fun tone(frames: Int, channels: Int, rateHz: Int, encoding: UsbPcmEncoding): IntArray {
        val mask = if (encoding.significantBits == 32) -1 else -1 shl (32 - encoding.significantBits)
        return IntArray(frames * channels) { index ->
            (sin(2 * PI * TONE_HZ * (index / channels) / rateHz) * TONE_LEVEL * Int.MAX_VALUE).toInt() and mask
        }
    }

    fun dop(random: Random, frames: Int, channels: Int): IntArray {
        val samples = IntArray(frames * channels)
        for (frame in 0 until frames) {
            val marker = if (frame % 2 == 0) 0x05 else 0xFA
            for (channel in 0 until channels) {
                var payload = random.nextInt(0x10000)
                if (payload == DOP_IDLE) payload = 0x6968
                samples[frame * channels + channel] = (marker shl 24) or (payload shl 8)
            }
        }
        return samples
    }

    fun encode(samples: IntArray, encoding: UsbPcmEncoding): ByteBuffer {
        val out = ByteBuffer.allocateDirect(samples.size * encoding.bytesPerSample).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in samples) {
            when (encoding) {
                UsbPcmEncoding.PCM_16 -> out.putShort((sample shr 16).toShort())
                UsbPcmEncoding.PCM_24 -> out.put((sample shr 8).toByte()).put((sample shr 16).toByte()).put((sample shr 24).toByte())
                UsbPcmEncoding.PCM_32 -> out.putInt(sample)
                UsbPcmEncoding.PCM_FLOAT -> out.putFloat((sample shr 8) / 8_388_608f)
            }
        }
        out.flip()
        return out
    }

    fun withoutSilence(samples: IntArray, channels: Int): IntArray =
        keepFrames(samples, channels) { frame -> (0 until channels).any { samples[frame * channels + it] != 0 } }

    /** [tolerance] is in left-justified units; zero demands bit-perfect delivery. */
    fun compare(received: IntArray, expected: IntArray, channels: Int, tolerance: Long): String? {
        val common = minOf(received.size, expected.size)
        val first = (0 until common).firstOrNull { abs(received[it].toLong() - expected[it]) > tolerance }
        if (first != null) {
            val swapped = channels == 2 && (0 until minOf(common, 200) step 2).all {
                abs(received[it].toLong() - expected[it + 1]) <= tolerance && abs(received[it + 1].toLong() - expected[it]) <= tolerance
            }
            val hint = if (swapped) " (left and right are swapped)" else ""
            return "sample differs at frame ${first / channels}, channel ${first % channels}: " +
                "sent ${hex(expected[first])}, DAC got ${hex(received[first])}$hint"
        }
        if (received.size != expected.size) return "DAC got ${received.size / channels} frames, ${expected.size / channels} were sent"
        return null
    }

    /** Plain rounding never misses by more than half an LSB; dither does so often. */
    fun lacksDither(received: IntArray, expected: IntArray, targetBits: Int): Boolean {
        if (received.size != expected.size) return false
        val halfStep = 1L shl (31 - targetBits)
        return received.indices.none { abs(received[it].toLong() - expected[it]) > halfStep }
    }

    /** After a seek the DAC may keep the start of the old song, but must then get the new one from its first sample. */
    fun compareSeek(received: IntArray, before: IntArray, after: IntArray, channels: Int, tolerance: Long): String? {
        if (received.size < after.size) return "DAC got ${received.size / channels} frames, ${after.size / channels} were sent after the seek"
        val split = received.size - after.size
        compare(received.copyOfRange(split, received.size), after, channels, tolerance)?.let { return "after seek: $it" }
        if (split > before.size) return "DAC got more audio before the seek than was sent"
        return compare(received.copyOf(split), before.copyOf(split), channels, tolerance)?.let { "before seek: $it" }
    }

    fun dopProblems(received: IntArray, expected: IntArray, channels: Int): List<String> = buildList {
        // Closing the stream cancels transfers holding only idle DSD, so a break there ends a stream that is over anyway.
        val lastAudio = received.indexOfLast { payload(it) != DOP_IDLE } / channels
        var previous = -1
        for (frame in 0..lastAudio) {
            val marker = received[frame * channels] ushr 24
            val broken = (marker != 0x05 && marker != 0xFA) || marker == previous ||
                (1 until channels).any { received[frame * channels + it] ushr 24 != marker }
            if (broken) {
                add("DoP marker breaks at frame $frame: ${hex(received[frame * channels])}")
                break
            }
            previous = marker
        }
        val audio = keepFrames(received, channels) { frame ->
            (0 until channels).any { payload(received[frame * channels + it]) != DOP_IDLE }
        }
        val sent = IntArray(expected.size) { payload(expected[it]) }
        compare(IntArray(audio.size) { payload(audio[it]) }, sent, channels, 0)?.let { add("DSD data: $it") }
    }

    /** Fits the test tone at the rate the DAC runs; a wrong pitch, dropout or repeat all show up as noise. */
    fun toneProblem(received: IntArray, channels: Int, rateHz: Int, expectedFrames: Long): String? {
        val audio = trimSilence(received, channels)
        val frames = audio.size / channels
        if (abs(frames - expectedFrames) > rateHz / 100) return "DAC got $frames frames of tone, expected about $expectedFrames"
        val from = frames / 4
        val to = frames * 3 / 4
        for (channel in 0 until channels) {
            var ss = 0.0
            var cc = 0.0
            var sc = 0.0
            var xs = 0.0
            var xc = 0.0
            var energy = 0.0
            for (frame in from until to) {
                val phase = 2 * PI * TONE_HZ * frame / rateHz
                val s = sin(phase)
                val c = cos(phase)
                val x = audio[frame * channels + channel] / 2_147_483_648.0
                ss += s * s
                cc += c * c
                sc += s * c
                xs += x * s
                xc += x * c
                energy += x * x
            }
            val determinant = ss * cc - sc * sc
            val a = (xs * cc - xc * sc) / determinant
            val b = (xc * ss - xs * sc) / determinant
            val signal = a * xs + b * xc
            val snr = 10 * log10(signal / maxOf(energy - signal, 1e-20))
            val level = sqrt(a * a + b * b)
            if (snr < MINIMUM_SNR_DB) return "channel $channel: tone is only %.1f dB above noise".format(snr)
            if (abs(20 * log10(level / TONE_LEVEL)) > 0.1) return "channel $channel: tone level is %.4f, sent %.4f".format(level, TONE_LEVEL)
        }
        return null
    }

    /** One tone per channel, so a dropped, swapped or misplaced channel shows at the DAC. */
    fun channelTones(frames: Int, channels: Int, rateHz: Int, encoding: UsbPcmEncoding): IntArray {
        val mask = if (encoding.significantBits == 32) -1 else -1 shl (32 - encoding.significantBits)
        return IntArray(frames * channels) { index ->
            (sin(2 * PI * channelTone(index % channels) * (index / channels) / rateHz) * TONE_LEVEL * Int.MAX_VALUE).toInt() and mask
        }
    }

    fun mixProblem(received: IntArray, outputs: Int, sources: Int, rateHz: Int, expectedFrames: Long): String? {
        val audio = trimSilence(received, outputs)
        val frames = audio.size / outputs
        if (abs(frames - expectedFrames) > rateHz / 100) return "DAC got $frames frames of mixed tones, expected about $expectedFrames"
        val from = frames / 4
        val length = frames / 2
        for (output in 0 until outputs) {
            for (source in 0 until sources) {
                var s = 0.0
                var c = 0.0
                for (index in 0 until length) {
                    val window = 1 - cos(2 * PI * index / length)
                    val phase = 2 * PI * channelTone(source) * index / rateHz
                    val x = audio[(from + index) * outputs + output] / 2_147_483_648.0 * window
                    s += x * sin(phase)
                    c += x * cos(phase)
                }
                val gain = 2 * sqrt(s * s + c * c) / length / TONE_LEVEL
                val wanted = foldGain(sources, source, output)
                if (abs(gain - wanted) > 0.003) {
                    return "channel ${source + 1} of $sources reaches output ${output + 1} at %.3f, expected %.3f".format(gain, wanted)
                }
            }
        }
        return null
    }

    /** What each source channel must contribute, written down per speaker rather than taken from the engine. */
    fun foldGain(sources: Int, source: Int, output: Int): Double {
        if (output > 1) return 0.0
        if (sources == 1) return 1.0
        val speakers = LAYOUTS.getValue(sources).split(' ')
        fun raw(speaker: String, right: Boolean): Double = when (speaker) {
            "FL" -> if (right) 0.0 else 1.0
            "FR" -> if (right) 1.0 else 0.0
            "FC" -> sqrt(0.5)
            "BC" -> 0.5
            "BL", "SL" -> if (right) 0.0 else sqrt(0.5)
            "BR", "SR" -> if (right) sqrt(0.5) else 0.0
            else -> 0.0
        }
        return raw(speakers[source], output == 1) / speakers.sumOf { raw(it, false) }
    }

    private val LAYOUTS = mapOf(
        2 to "FL FR",
        3 to "FL FR FC",
        4 to "FL FR BL BR",
        5 to "FL FR FC BL BR",
        6 to "FL FR FC LFE BL BR",
        7 to "FL FR FC LFE BC SL SR",
        8 to "FL FR FC LFE BL BR SL SR",
    )

    private fun channelTone(channel: Int): Double = 500.0 + 310.0 * channel

    private fun payload(sample: Int): Int = (sample shr 8) and 0xffff

    private fun hex(value: Int): String = "%08x".format(value)

    private inline fun keepFrames(samples: IntArray, channels: Int, keep: (Int) -> Boolean): IntArray {
        val out = IntArray(samples.size)
        var size = 0
        for (frame in 0 until samples.size / channels) {
            if (!keep(frame)) continue
            for (channel in 0 until channels) out[size++] = samples[frame * channels + channel]
        }
        return out.copyOf(size)
    }

    private fun trimSilence(samples: IntArray, channels: Int): IntArray {
        // Dither leaves a few LSBs around the tone, so silence is a level here rather than exact zero.
        val threshold = Int.MAX_VALUE / 1_000
        val first = samples.indexOfFirst { abs(it.toLong()) > threshold }
        if (first < 0) return IntArray(0)
        val last = samples.indexOfLast { abs(it.toLong()) > threshold }
        return samples.copyOfRange(first / channels * channels, (last / channels + 1) * channels)
    }
}

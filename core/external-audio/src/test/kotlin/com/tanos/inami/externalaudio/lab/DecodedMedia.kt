package com.tanos.inami.externalaudio.lab

import com.tanos.inami.externalaudio.UsbOutputPlan
import com.tanos.inami.externalaudio.UsbPcmEncoding
import com.tanos.inami.externalaudio.UsbPcmRequest
import com.tanos.inami.model.UsbBufferProfile
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10

/** A real song decoded by the app's own FFmpeg library (tools/dac-lab/media): sample rate, channels, start frame, then float PCM. */
internal class DecodedMedia(val name: String, val rateHz: Int, val channels: Int, private val samples: FloatArray) {
    private val frames = samples.size / channels
    val durationMs: Long = frames * 1_000L / rateHz

    private val peak = samples.maxOfOrNull(::abs) ?: 0f

    /** A clip of near-silence proves nothing about what a DAC received. */
    val audible: Boolean get() = peak > 2e-3f

    fun buffer(): ByteBuffer = ByteBuffer.allocateDirect(samples.size * 4).order(ByteOrder.LITTLE_ENDIAN).also {
        samples.forEach(it::putFloat)
        it.flip()
    }

    fun problem(received: IntArray, outputs: Int, bits: Int, plan: UsbOutputPlan): String? {
        val got = FloatArray(received.size) { received[it] / 2_147_483_648f }
        val wanted = if (outputs == channels) samples else folded(outputs)
        val gotFrames = got.size / outputs
        if (plan.resampling) return levelProblem(got, wanted, outputs, plan)
        val start = firstSound(wanted, outputs) ?: return "the decoded file is silent"
        val heard = firstSound(got, outputs) ?: return "the DAC got silence"
        // Dither and rounding on a narrower DAC, plus float arithmetic on a wide one.
        val tolerance = 2.6f / (1 shl (minOf(bits, 22) - 1))
        val offset = (-8..8).map { heard - start + it }.firstOrNull { matches(got, wanted, outputs, it, 0, minOf(frames, start + 2_000), tolerance) }
            ?: return "the DAC's audio does not match the decoded song"
        if (frames + offset > gotFrames) return "the last ${frames + offset - gotFrames} frames of the song never arrived"
        return if (matches(got, wanted, outputs, offset, 0, frames, tolerance)) null else "the DAC's audio differs later in the song"
    }

    private fun folded(outputs: Int): FloatArray {
        val gains = Array(outputs) { output -> DoubleArray(channels) { LabAudio.foldGain(channels, it, output) } }
        return FloatArray(frames * outputs) { index ->
            val gain = gains[index % outputs]
            (0 until channels).sumOf { samples[index / outputs * channels + it] * gain[it] }.toFloat()
        }
    }

    private fun matches(got: FloatArray, wanted: FloatArray, outputs: Int, offset: Int, from: Int, to: Int, tolerance: Float): Boolean {
        for (frame in from until to) {
            for (output in 0 until outputs) {
                val index = (frame + offset) * outputs + output
                val value = if (index in got.indices) got[index] else 0f
                if (abs(value - wanted[frame * outputs + output].coerceIn(-1f, 1f)) > tolerance) return false
            }
        }
        return true
    }

    private fun levelProblem(got: FloatArray, wanted: FloatArray, outputs: Int, plan: UsbOutputPlan): String? {
        for (output in 0 until outputs) {
            val sent = energy(wanted, outputs, output) / rateHz
            val heard = energy(got, outputs, output) / plan.outputRateHz
            if (sent < 1e-9 && heard < 1e-9) continue
            val difference = 10 * log10(heard / sent)
            if (abs(difference) > 0.3) return "output ${output + 1} is %.2f dB off after resampling".format(difference)
        }
        return null
    }

    private fun energy(audio: FloatArray, outputs: Int, output: Int): Double =
        (output until audio.size step outputs).sumOf { audio[it].toDouble() * audio[it] }

    private fun firstSound(audio: FloatArray, outputs: Int): Int? {
        val threshold = peak / 20
        return audio.indexOfFirst { abs(it) > threshold }.takeIf { it >= 0 }?.div(outputs)
    }

    companion object {
        fun load(directory: File): List<DecodedMedia> = directory.listFiles { file -> file.extension == "pcm" }.orEmpty().sorted().map { file ->
            val data = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            val rate = data.getInt()
            val channels = data.getInt()
            data.getInt() // where in the song this part starts
            DecodedMedia(file.nameWithoutExtension, rate, channels, FloatArray(data.remaining() / 4 / channels * channels) { data.getFloat() })
        }

        private val allRates = listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000)

        private fun dac(channels: Int, bytes: Int, bits: Int, rates: List<Int> = allRates, highSpeed: Boolean = true) = DacSpec(
            vendorId = 0x1209, productId = 0x2000 + channels * 16 + bytes, highSpeed = highSpeed, uac2 = highSpeed,
            sync = if (highSpeed) DacSync.ASYNC_EXPLICIT else DacSync.ADAPTIVE, interval = 1, channels = channels,
            alternates = listOf(DacAlternate(1, bytes, bits)), rates = rates, dualCrystal = false, driftPpm = 0, fault = null,
        )

        /** A cheap dongle, common stereo DACs, a 44.1 kHz-only DAC, surround receivers and audio interfaces. */
        private val dacs = listOf(
            dac(2, 2, 16, listOf(44_100, 48_000), highSpeed = false),
            dac(2, 3, 24),
            dac(2, 4, 32),
            dac(2, 3, 24, listOf(44_100)),
            dac(4, 4, 24),
            dac(6, 3, 24, listOf(48_000)),
            dac(8, 4, 24, listOf(44_100, 48_000)),
            dac(20, 4, 24, listOf(44_100, 48_000)),
        )

        fun cases(media: List<DecodedMedia>): List<Pair<LabCase, DecodedMedia>> = media.flatMapIndexed { index, song ->
            dacs.mapIndexed { number, spec ->
                val track = UsbPcmRequest(song.rateHz, song.channels, UsbPcmEncoding.PCM_FLOAT)
                LabCase(index * 100 + number, spec, Scenario.STEADY, listOf(track), UsbBufferProfile.BALANCED) to song
            }
        }
    }
}

package com.tanos.inami.playback.audio

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Shortens silent stretches of more than about a second to a second, at whatever bit depth the song has.
 *
 * Media3 has a silence processor of its own, but it only handles 16-bit sound and already cuts pauses of a tenth of a
 * second at -30 dB, which breaks the rhythm of music. Here only true silence counts, short pauses stay as they are, and
 * music passes through without being copied.
 *
 * The sink behind this one sees one unbroken stream. [sinkTimeUs] and [mediaPositionUs] translate between its clock and
 * the song's: the position jumps where the silence begins, so the seek bar and the lyrics are right when sound returns.
 */
internal class SilenceSkipper(private val nanoTime: () -> Long = System::nanoTime) {
    var enabled = false

    /** When the first frame [process] returned last is due, on the sink's clock. */
    var outputTimeUs = 0L
        private set

    private var encoding = C.ENCODING_INVALID
    private var bytesPerSample = 0
    private var frameBytes = 0
    private var sampleRateHz = 0
    private var keptFrames = 0
    private var leadFrames = 0
    private var spliceFrames = 0
    private var blockFrames = 0

    /** Silent frames since the last sound, counted no further than [keptFrames]. */
    private var silentFrames = 0

    /** The newest silence, held back because it belongs right before the next sound. */
    private var held = ByteArray(0)
    private var heldFrames = 0
    private var splice = ByteArray(0)
    private var dropping = false
    private val quantizer = PcmSampleQuantizer()

    private var output: ByteBuffer = ByteBuffer.allocateDirect(0)
    private var copying = false
    private var emittedFrames = 0

    private var skippedInEarlierFormatsUs = 0L
    private var skippedFrames = 0L
    private val skips = ArrayDeque<Skip>()
    private var appliedUs = 0L
    private var reportedUs = 0L
    private var lastReportNanos = 0L

    /** From [startsAtUs] on the sink's clock, the song is [totalUs] further than the sink. */
    private class Skip(val startsAtUs: Long, var totalUs: Long)

    private val skippedUs: Long get() = skippedInEarlierFormatsUs + durationUs(skippedFrames)

    fun configure(encoding: Int, channelCount: Int, sampleRateHz: Int) {
        dropHeld()
        skippedInEarlierFormatsUs = skippedUs
        skippedFrames = 0
        val previousKept = keptFrames
        this.encoding = encoding
        this.sampleRateHz = sampleRateHz
        bytesPerSample = pcmBytesPerSample(encoding)
        frameBytes = bytesPerSample * channelCount
        keptFrames = framesOf(KEPT_SILENCE_US)
        leadFrames = framesOf(LEAD_US)
        spliceFrames = framesOf(SPLICE_US)
        blockFrames = framesOf(BLOCK_US)
        silentFrames = if (previousKept == 0) 0 else (silentFrames.toLong() * keptFrames / previousKept).toInt()
        val heldBytes = (leadFrames + blockFrames) * frameBytes
        if (held.size != heldBytes) held = ByteArray(heldBytes)
        if (splice.size != spliceFrames * frameBytes) splice = ByteArray(spliceFrames * frameBytes)
        quantizer.configure(channelCount)
    }

    /** Returns [input] itself unless silence was held back or left out; the result is valid until the next call. */
    fun process(input: ByteBuffer, mediaTimeUs: Long): ByteBuffer {
        outputTimeUs = mediaTimeUs - skippedUs - durationUs(heldFrames.toLong())
        copying = false
        emittedFrames = 0
        if (!enabled && heldFrames == 0) {
            silentFrames = 0
            return input
        }
        val source = input.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val start = source.position()
        val frames = source.remaining() / frameBytes
        var frame = 0
        while (frame < frames) {
            val end = minOf(frame + blockFrames, frames)
            val sound = if (enabled) source.firstSound(start, frame, end) else frame
            if (sound > frame) {
                val kept = (keptFrames - silentFrames).coerceIn(0, sound - frame)
                emit(source, start, frame, frame + kept)
                hold(source, start, frame + kept, sound)
                silentFrames = minOf(silentFrames + sound - frame, keptFrames)
            }
            if (sound < end) {
                releaseHeld(source, start)
                emit(source, start, sound, end)
                silentFrames = if (enabled) end - 1 - source.lastSound(start, sound, end) else 0
            }
            frame = end
        }
        if (!copying) return input
        output.flip()
        return output
    }

    /** The song is over, so silence that waits for a next sound is left out. */
    fun endOfStream() = dropHeld()

    fun flush() {
        silentFrames = 0
        heldFrames = 0
        dropping = false
        emittedFrames = 0
        skippedInEarlierFormatsUs = 0
        skippedFrames = 0
        skips.clear()
        appliedUs = 0
        reportedUs = 0
    }

    fun sinkTimeUs(mediaTimeUs: Long): Long = mediaTimeUs - skippedUs

    fun mediaPositionUs(sinkPositionUs: Long): Long {
        while (skips.size > 1 && sinkPositionUs >= skips[1].startsAtUs) skips.removeFirst()
        skips.firstOrNull()?.let { if (sinkPositionUs >= it.startsAtUs) appliedUs = it.totalUs }
        return sinkPositionUs + appliedUs
    }

    /** Whether the position jumped since the last call. A jump that still grows is reported twice a second. */
    fun takeJump(): Boolean {
        if (appliedUs == reportedUs) return false
        val now = nanoTime()
        if (dropping && reportedUs != 0L && now - lastReportNanos < REPORT_INTERVAL_NANOS) return false
        reportedUs = appliedUs
        lastReportNanos = now
        return true
    }

    /** Makes a jump the playhead didn't reach count now. Returns whether there was one. */
    fun applyPendingJump(): Boolean {
        val last = skips.lastOrNull() ?: return false
        if (last.totalUs == appliedUs) return false
        skips.clear()
        skips += Skip(Long.MIN_VALUE, last.totalUs)
        return true
    }

    private fun emit(source: ByteBuffer, start: Int, from: Int, to: Int) {
        if (from == to) return
        if (copying) output.putFrames(source, start, from, to)
        emittedFrames += to - from
    }

    private fun hold(source: ByteBuffer, start: Int, from: Int, to: Int) {
        if (from == to) return
        startCopying(source, start)
        source.position(start + from * frameBytes)
        source.get(held, heldFrames * frameBytes, (to - from) * frameBytes)
        heldFrames += to - from
        val extra = heldFrames - leadFrames
        if (extra <= 0) return
        if (!dropping) {
            held.copyInto(splice, 0, 0, splice.size)
            dropping = true
            openSkip()
        }
        held.copyInto(held, 0, extra * frameBytes, heldFrames * frameBytes)
        heldFrames = leadFrames
        countSkipped(extra)
    }

    private fun releaseHeld(source: ByteBuffer, start: Int) {
        if (heldFrames == 0) return
        startCopying(source, start)
        if (dropping) blendSplice()
        output.put(held, 0, heldFrames * frameBytes)
        emittedFrames += heldFrames
        heldFrames = 0
        dropping = false
    }

    private fun dropHeld() {
        if (heldFrames > 0) {
            if (!dropping) openSkip()
            countSkipped(heldFrames)
            heldFrames = 0
        }
        dropping = false
    }

    /** The jump lands where the silence began. The player may stop asking for a position shortly before the very end. */
    private fun openSkip() {
        val endOfOutputUs = outputTimeUs + durationUs(emittedFrames.toLong())
        skips += Skip(endOfOutputUs - KEPT_SILENCE_US, skippedUs)
    }

    private fun countSkipped(frames: Int) {
        skippedFrames += frames
        skips.last().totalUs = skippedUs
    }

    /** Fades from the noise that would have followed into the noise that does, so the cut can't click. */
    private fun blendSplice() {
        val before = ByteBuffer.wrap(splice).order(ByteOrder.LITTLE_ENDIAN)
        val after = ByteBuffer.wrap(held).order(ByteOrder.LITTLE_ENDIAN)
        val target = ByteBuffer.wrap(held).order(ByteOrder.LITTLE_ENDIAN)
        val channels = frameBytes / bytesPerSample
        for (frame in 0 until spliceFrames) {
            val share = (frame + 1f) / (spliceFrames + 1f)
            for (channel in 0 until channels) {
                val from = before.readNormalizedSample(encoding)
                val to = after.readNormalizedSample(encoding)
                if (from == to) {
                    target.position(target.position() + bytesPerSample)
                } else {
                    quantizer.write(target, from + (to - from) * share, encoding, channel)
                }
            }
        }
    }

    private fun startCopying(source: ByteBuffer, start: Int) {
        if (copying) return
        val needed = held.size + source.capacity()
        if (output.capacity() < needed) output = ByteBuffer.allocateDirect(needed).order(ByteOrder.LITTLE_ENDIAN)
        output.clear()
        output.putFrames(source, start, 0, emittedFrames)
        copying = true
    }

    private fun ByteBuffer.putFrames(source: ByteBuffer, start: Int, from: Int, to: Int) {
        val limit = source.limit()
        source.position(start + from * frameBytes)
        source.limit(start + to * frameBytes)
        put(source)
        source.limit(limit)
    }

    private fun ByteBuffer.firstSound(start: Int, from: Int, to: Int): Int {
        for (index in start + from * frameBytes until start + to * frameBytes step bytesPerSample) {
            if (isSound(index)) return (index - start) / frameBytes
        }
        return to
    }

    /** [from] is known to be sound. */
    private fun ByteBuffer.lastSound(start: Int, from: Int, to: Int): Int {
        var index = start + to * frameBytes - bytesPerSample
        while (index > start + from * frameBytes) {
            if (isSound(index)) return (index - start) / frameBytes
            index -= bytesPerSample
        }
        return from
    }

    private fun ByteBuffer.isSound(index: Int): Boolean = when (encoding) {
        C.ENCODING_PCM_16BIT -> abs(getShort(index).toInt()) > SILENCE_16_BIT
        C.ENCODING_PCM_24BIT -> {
            val sample = (get(index + 2).toInt() shl 16) or
                ((get(index + 1).toInt() and 0xFF) shl 8) or
                (get(index).toInt() and 0xFF)
            abs(sample) > SILENCE_24_BIT
        }
        C.ENCODING_PCM_32BIT -> abs(getInt(index).toLong()) > SILENCE_32_BIT
        else -> abs(getFloat(index)) > SILENCE
    }

    private fun framesOf(durationUs: Long): Int = (durationUs * sampleRateHz / C.MICROS_PER_SECOND).toInt()

    private fun durationUs(frames: Long): Long = if (frames == 0L) 0L else frames * C.MICROS_PER_SECOND / sampleRateHz

    internal companion object {
        const val KEPT_SILENCE_US = 1_000_000L

        /** Kept right before a sound, so a soft attack isn't cut. */
        const val LEAD_US = 100_000L
        private const val SPLICE_US = 10_000L

        /** Longer input is looked at in pieces, so silence between two sounds of one buffer is found as well. */
        private const val BLOCK_US = 50_000L
        private const val REPORT_INTERVAL_NANOS = 500_000_000L

        /** -60 dB: too quiet to hear next to music, and still above the dither of a digital recording. */
        private const val SILENCE = 0.001f
        private const val SILENCE_16_BIT = 32
        private const val SILENCE_24_BIT = 8_388
        private const val SILENCE_32_BIT = 2_147_483L
    }
}

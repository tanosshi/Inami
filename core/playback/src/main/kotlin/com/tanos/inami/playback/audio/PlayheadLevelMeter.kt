package com.tanos.inami.playback.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

/** Receives live pipeline data from [DspAudioSink]. */
internal interface PipelineReporter {
    val levelsObserved: Boolean
    fun onDecodedFormat(pcmEncoding: Int)
    fun onDsp()
    fun onLevels(peaks: FloatArray, rms: FloatArray, channels: Int, clippedSamples: Long)
}

/**
 * Measures peak and RMS in short blocks as audio is written, then releases each block only once
 * the sink's playhead reaches its timestamp. Written audio runs a buffer ahead of what is heard;
 * holding blocks until then keeps the meters in step with the sound. Storage is preallocated so the
 * audio thread never allocates while measuring.
 */
internal class PlayheadLevelMeter {
    private val timestamps = LongArray(CAPACITY)
    private val peaks = Array(CAPACITY) { FloatArray(MAX_CHANNELS) }
    private val rms = Array(CAPACITY) { FloatArray(MAX_CHANNELS) }
    private val clips = LongArray(CAPACITY)
    private val outPeaks = FloatArray(MAX_CHANNELS)
    private val outRms = FloatArray(MAX_CHANNELS)
    private var head = 0
    private var size = 0
    private var channels = 2
    private var lastPublishNanos = 0L
    private var pendingClips = 0L
    private var pending = false

    fun clear() {
        head = 0
        size = 0
        outPeaks.fill(0f)
        outRms.fill(0f)
        pendingClips = 0
        pending = false
    }

    fun analyze(buffer: ByteBuffer, encoding: Int, channelCount: Int, sampleRate: Int, startTimeUs: Long) {
        if (sampleRate <= 0 || channelCount <= 0) return
        channels = channelCount.coerceAtMost(MAX_CHANNELS)
        val bytesPerFrame = pcmBytesPerSample(encoding) * channelCount
        val input = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val frames = input.remaining() / bytesPerFrame
        var frame = 0
        while (frame < frames) {
            val blockFrames = minOf(BLOCK_FRAMES, frames - frame)
            val slot = reserveSlot()
            val blockPeaks = peaks[slot]
            val blockRms = rms[slot]
            blockPeaks.fill(0f)
            blockRms.fill(0f)
            var blockClips = 0L
            repeat(blockFrames) {
                for (channel in 0 until channelCount) {
                    val magnitude = abs(input.readNormalizedSample(encoding))
                    if (channel < MAX_CHANNELS) {
                        if (magnitude > blockPeaks[channel]) blockPeaks[channel] = magnitude
                        blockRms[channel] += magnitude * magnitude
                    }
                    if (magnitude >= CLIP_LEVEL) blockClips++
                }
            }
            for (channel in 0 until channels) blockRms[channel] = sqrt(blockRms[channel] / blockFrames)
            timestamps[slot] = startTimeUs + frame * 1_000_000L / sampleRate
            clips[slot] = blockClips
            frame += blockFrames
        }
    }

    /** Publishes every block whose time has been reached by [positionUs], combined into one reading. */
    fun publishUpTo(positionUs: Long, reporter: PipelineReporter) {
        while (size > 0 && timestamps[head] <= positionUs) {
            for (channel in 0 until channels) {
                if (peaks[head][channel] > outPeaks[channel]) outPeaks[channel] = peaks[head][channel]
                if (rms[head][channel] > outRms[channel]) outRms[channel] = rms[head][channel]
            }
            pendingClips += clips[head]
            head = (head + 1) % CAPACITY
            size--
            pending = true
        }
        if (!pending) return
        val now = System.nanoTime()
        // Readings released between publishes are folded together so no peak is lost.
        if (now - lastPublishNanos < MIN_PUBLISH_INTERVAL_NANOS && pendingClips == 0L) return
        lastPublishNanos = now
        reporter.onLevels(outPeaks, outRms, channels, pendingClips)
        outPeaks.fill(0f)
        outRms.fill(0f)
        pendingClips = 0
        pending = false
    }

    private fun reserveSlot(): Int {
        if (size == CAPACITY) {
            head = (head + 1) % CAPACITY
            size--
        }
        val slot = (head + size) % CAPACITY
        size++
        return slot
    }

    private companion object {
        const val CAPACITY = 512
        const val MAX_CHANNELS = 8
        const val BLOCK_FRAMES = 256
        const val CLIP_LEVEL = 0.9999f
        const val MIN_PUBLISH_INTERVAL_NANOS = 15_000_000L
    }
}

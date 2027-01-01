package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Hands decoded surround to [delegate] in a layout its channel count stands for, see [ChannelLayout]. The renderer sets
 * [sourceMask] before every configure; common layouts, unknown ones and undecoded streams pass through untouched.
 */
@UnstableApi
internal class ChannelLayoutSink(delegate: AudioSink) : ForwardingAudioSink(delegate) {
    /** Speakers of the next configured stream in FFmpeg's bits, 0 when the decoder does not say. */
    var sourceMask = 0L

    private var remap: ChannelRemap? = null
    private var sampleBytes = 0
    private var float = false
    private var input = ByteArray(0)
    private var output = ByteArray(0)
    private var converted: ByteBuffer = ByteBuffer.allocateDirect(0)
    private var pendingInput: ByteBuffer? = null

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        pendingInput = null
        sampleBytes = if (MimeTypes.AUDIO_RAW == inputFormat.sampleMimeType) bytesPerSample(inputFormat.pcmEncoding) else 0
        float = inputFormat.pcmEncoding == C.ENCODING_PCM_FLOAT
        remap = if (sampleBytes == 0 || outputChannels != null) null else ChannelLayout.remapFor(sourceMask, inputFormat.channelCount)
        val format = remap?.let { inputFormat.buildUpon().setChannelCount(it.outputChannels).build() } ?: inputFormat
        super.configure(format, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val active = remap ?: return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (pendingInput !== buffer) {
            convert(active, buffer)
            pendingInput = buffer
        }
        if (!super.handleBuffer(converted, presentationTimeUs, encodedAccessUnitCount)) return false
        buffer.position(buffer.limit())
        pendingInput = null
        return true
    }

    override fun flush() {
        pendingInput = null
        super.flush()
    }

    override fun reset() {
        pendingInput = null
        super.reset()
    }

    private fun convert(active: ChannelRemap, buffer: ByteBuffer) {
        val frames = buffer.remaining() / (active.inputChannels * sampleBytes)
        val inputBytes = frames * active.inputChannels * sampleBytes
        val outputBytes = frames * active.outputChannels * sampleBytes
        if (input.size < inputBytes) input = ByteArray(inputBytes)
        if (output.size < outputBytes) output = ByteArray(outputBytes)
        if (converted.capacity() < outputBytes) converted = ByteBuffer.allocateDirect(outputBytes).order(ByteOrder.nativeOrder())
        buffer.duplicate().get(input, 0, inputBytes)
        active.remap(input, output, frames, sampleBytes, float)
        converted.clear()
        converted.put(output, 0, outputBytes).flip()
    }

    private fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }
}

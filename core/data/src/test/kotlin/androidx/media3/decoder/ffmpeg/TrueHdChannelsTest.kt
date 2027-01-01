package androidx.media3.decoder.ffmpeg

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Test

class TrueHdChannelsTest {
    private fun packet(arrangement: Int): ByteBuffer = ByteBuffer.allocate(16)
        .putInt(0x1234).putInt(0xF8726FBA.toInt()).putInt((arrangement shl 15) or (0xA shl 28)).putInt(0).apply { flip() }

    @Test
    fun countsTheChannelsOfTheFirstPresentation() {
        assertEquals(2, LayoutFfmpegDecoder.trueHdChannels(packet(0b00001)))
        assertEquals(1, LayoutFfmpegDecoder.trueHdChannels(packet(0b00010)))
        assertEquals(6, LayoutFfmpegDecoder.trueHdChannels(packet(0b01111)))
    }

    @Test
    fun packetsWithoutASyncHeaderSayNothing() {
        assertEquals(0, LayoutFfmpegDecoder.trueHdChannels(ByteBuffer.allocate(64)))
        assertEquals(0, LayoutFfmpegDecoder.trueHdChannels(ByteBuffer.allocate(3)))
    }
}

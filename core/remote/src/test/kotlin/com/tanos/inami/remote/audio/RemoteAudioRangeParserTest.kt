package com.tanos.inami.remote.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteAudioRangeParserTest {
    @Test
    fun `missing header returns full response`() {
        assertEquals(RemoteAudioRange.Full(1_000L), RemoteAudioRangeParser.parse(null, 1_000L))
    }

    @Test
    fun `bounded range returns exact partial response`() {
        assertEquals(
            RemoteAudioRange.Partial(100L, 299L, 1_000L),
            RemoteAudioRangeParser.parse("bytes=100-299", 1_000L),
        )
    }

    @Test
    fun `open ended range reaches end of file`() {
        assertEquals(
            RemoteAudioRange.Partial(900L, 999L, 1_000L),
            RemoteAudioRangeParser.parse("bytes=900-", 1_000L),
        )
    }

    @Test
    fun `suffix range returns requested tail`() {
        assertEquals(
            RemoteAudioRange.Partial(750L, 999L, 1_000L),
            RemoteAudioRangeParser.parse("bytes=-250", 1_000L),
        )
    }

    @Test
    fun `end beyond file is clamped`() {
        assertEquals(
            RemoteAudioRange.Partial(900L, 999L, 1_000L),
            RemoteAudioRangeParser.parse("bytes=900-2000", 1_000L),
        )
    }

    @Test
    fun `multiple or impossible ranges are unsatisfiable`() {
        assertTrue(RemoteAudioRangeParser.parse("bytes=0-1,4-5", 1_000L) is RemoteAudioRange.Unsatisfiable)
        assertTrue(RemoteAudioRangeParser.parse("bytes=1000-", 1_000L) is RemoteAudioRange.Unsatisfiable)
        assertTrue(RemoteAudioRangeParser.parse("bytes=40-20", 1_000L) is RemoteAudioRange.Unsatisfiable)
    }
}

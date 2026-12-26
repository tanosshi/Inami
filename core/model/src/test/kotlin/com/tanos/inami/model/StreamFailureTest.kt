package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamFailureTest {
    private fun short(reason: String) = StreamFailure("yt-dlp", reason).shortReason

    @Test
    fun `tool output becomes one plain line`() {
        assertEquals(
            "No connection",
            short("yt-dlp resolve failed: WARNING: [youtube] [Errno 7] No address associated with hostname. Retrying (1/3)...\nERROR: gone"),
        )
        assertEquals("Asked for a sign-in check", short("ERROR: [youtube] abc: Sign in to confirm you're not a bot."))
        assertEquals("Couldn't open this song", short("ERROR: [youtube] abc: something new\nmore"))
        assertEquals("Not available there", short("ERROR: [youtube] abc: Video unavailable"))
    }

    @Test
    fun `a short reason of our own is kept`() {
        assertEquals("no matching upload found", short("no matching upload found"))
    }
}

package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamUrlCacheRulesTest {

    @Test
    fun `a URL must outlive the whole song`() {
        val expiresAt = 10 * 60_000L

        assertTrue(isStreamUrlFresh(expiresAt, storedAtMillis = 0L, nowMillis = 0L, playForMs = 4 * 60_000L))
        assertFalse(isStreamUrlFresh(expiresAt, storedAtMillis = 0L, nowMillis = 6 * 60_000L, playForMs = 4 * 60_000L))
    }

    @Test
    fun `a URL without an expiry only lives a short while`() {
        assertTrue(isStreamUrlFresh(null, storedAtMillis = 0L, nowMillis = 60_000L, playForMs = 0L))
        assertFalse(isStreamUrlFresh(null, storedAtMillis = 0L, nowMillis = 60 * 60_000L, playForMs = 0L))
    }

    @Test
    fun `a soundcloud URL without an expiry is only trusted for three minutes`() {
        assertTrue(isStreamUrlFresh(null, storedAtMillis = 0L, nowMillis = 60_000L, playForMs = 0L, StreamSource.SOUNDCLOUD))
        assertFalse(isStreamUrlFresh(null, storedAtMillis = 0L, nowMillis = 5 * 60_000L, playForMs = 0L, StreamSource.SOUNDCLOUD))
    }

    @Test
    fun `a soundcloud URL older than four minutes is stale even with a long expiry`() {
        assertFalse(
            isStreamUrlFresh(
                expiresAtMillis = 60 * 60_000L,
                storedAtMillis = 0L,
                nowMillis = 5 * 60_000L,
                playForMs = 0L,
                backend = StreamSource.SOUNDCLOUD,
            ),
        )
    }

    @Test
    fun `before any network switch a stored URL is trusted`() {
        assertTrue(isStreamAddressCurrent("1.2.3.4", learned = null, generation = 0L))
    }

    @Test
    fun `a URL for another address is refused once the current one is known`() {
        val learned = LearnedStreamAddress("5.6.7.8", networkGeneration = 0L)

        assertFalse(isStreamAddressCurrent("1.2.3.4", learned, generation = 0L))
        assertTrue(isStreamAddressCurrent("5.6.7.8", learned, generation = 0L))
    }

    @Test
    fun `after a network switch every address-bound URL waits for a fresh resolve`() {
        val learned = LearnedStreamAddress("5.6.7.8", networkGeneration = 0L)

        assertFalse(isStreamAddressCurrent("5.6.7.8", learned, generation = 1L))
        assertFalse(isStreamAddressCurrent("5.6.7.8", learned = null, generation = 1L))
        assertTrue(isStreamAddressCurrent(null, learned, generation = 1L))
    }
}

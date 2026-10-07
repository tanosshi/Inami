package com.tanos.inami.data.impl

import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Test

class StreamingResolverBackendPolicyTest {
    @Test
    fun `SoundCloud tracks can use SoundCloud or yt-dlp`() {
        assertEquals(
            setOf(StreamSource.SOUNDCLOUD, StreamSource.YT_DLP),
            eligibleResolverBackends(StreamSource.SOUNDCLOUD, requestedBackend = null),
        )
    }

    @Test
    fun `YouTube tracks can use NewPipe or yt-dlp`() {
        assertEquals(
            setOf(StreamSource.NEWPIPE, StreamSource.YT_DLP),
            eligibleResolverBackends(StreamSource.NEWPIPE, requestedBackend = null),
        )
    }

    @Test
    fun `explicit prefetch backend remains strict`() {
        assertEquals(
            setOf(StreamSource.YT_DLP),
            eligibleResolverBackends(StreamSource.NEWPIPE, requestedBackend = StreamSource.YT_DLP),
        )
    }
}

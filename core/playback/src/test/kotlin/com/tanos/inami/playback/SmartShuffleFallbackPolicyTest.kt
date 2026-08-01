package com.tanos.inami.playback

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartShuffleFallbackPolicyTest {
    @Test
    fun `crossfade waits for remote readiness`() {
        assertFalse(SmartShuffleFallbackPolicy.canCrossfadeInto(isPendingRemote = true))
        assertTrue(SmartShuffleFallbackPolicy.canCrossfadeInto(isPendingRemote = false))
    }

    @Test
    fun `prepares pending remote at thirty seconds remaining`() {
        assertFalse(SmartShuffleFallbackPolicy.shouldPrepare(180_000L, 149_999L, true))
        assertTrue(SmartShuffleFallbackPolicy.shouldPrepare(180_000L, 150_000L, true))
        assertTrue(SmartShuffleFallbackPolicy.shouldPrepare(C.TIME_UNSET, 0L, true))
        assertFalse(SmartShuffleFallbackPolicy.shouldPrepare(C.TIME_UNSET, 0L, false))
    }

    @Test
    fun `deadline reserves five seconds before known boundary`() {
        assertEquals(25_000L, SmartShuffleFallbackPolicy.readinessDeadlineMs(180_000L, 150_000L))
        assertEquals(6_000L, SmartShuffleFallbackPolicy.readinessDeadlineMs(C.TIME_UNSET, 0L))
    }

    @Test
    fun `typed network failures are temporary`() {
        assertEquals(
            SmartShuffleRemoteFailureKind.TEMPORARY,
            SmartShuffleFallbackPolicy.classifyPlaybackError(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            ),
        )
    }

    @Test
    fun `resolver timeout and server error are temporary`() {
        assertEquals(
            SmartShuffleRemoteFailureKind.TEMPORARY,
            SmartShuffleFallbackPolicy.classifyResolverFailure(httpStatus = null, timedOut = true),
        )
        assertEquals(
            SmartShuffleRemoteFailureKind.TEMPORARY,
            SmartShuffleFallbackPolicy.classifyResolverFailure(httpStatus = 503, timedOut = false),
        )
    }

    @Test
    fun `resolver removal response is permanent`() {
        assertEquals(
            SmartShuffleRemoteFailureKind.PERMANENT,
            SmartShuffleFallbackPolicy.classifyResolverFailure(httpStatus = 404, timedOut = false),
        )
    }

    @Test
    fun `typed permanent and unrelated failures stay distinct`() {
        assertEquals(
            SmartShuffleRemoteFailureKind.PERMANENT,
            SmartShuffleFallbackPolicy.classifyPlaybackError(
                PlaybackException.ERROR_CODE_NOT_AVAILABLE_IN_REGION,
            ),
        )
        assertEquals(
            SmartShuffleRemoteFailureKind.NOT_ELIGIBLE,
            SmartShuffleFallbackPolicy.classifyPlaybackError(
                PlaybackException.ERROR_CODE_DECODING_FAILED,
            ),
        )
    }

    @Test
    fun `temporary remote gets one deferred retry then removal`() {
        val session = SmartShuffleFallbackSession()

        assertEquals(
            SmartShuffleRemoteDisposition.DEFER_ONCE,
            session.disposition("remote", SmartShuffleRemoteFailureKind.TEMPORARY),
        )
        assertEquals(
            SmartShuffleRemoteDisposition.REMOVE,
            session.disposition("remote", SmartShuffleRemoteFailureKind.TEMPORARY),
        )
    }

    @Test
    fun `successful remote clears temporary retry state`() {
        val session = SmartShuffleFallbackSession()
        session.disposition("remote", SmartShuffleRemoteFailureKind.TEMPORARY)

        session.resolved("remote")

        assertEquals(
            SmartShuffleRemoteDisposition.DEFER_ONCE,
            session.disposition("remote", SmartShuffleRemoteFailureKind.TEMPORARY),
        )
    }

    @Test
    fun `failed local fallback is rejected for later selection`() {
        val session = SmartShuffleFallbackSession()

        session.rejectLocal(42L)

        assertEquals(setOf(42L), session.rejectedLocalSongIds())
    }

    @Test
    fun `temporary remote is deferred behind three playable items`() {
        assertEquals(7, SmartShuffleFallbackPolicy.deferredInsertionIndex(3, 12))
        assertEquals(5, SmartShuffleFallbackPolicy.deferredInsertionIndex(3, 5))
    }
}

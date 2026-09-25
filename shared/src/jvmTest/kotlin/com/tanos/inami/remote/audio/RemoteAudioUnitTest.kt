package com.tanos.inami.remote.audio

import com.tanos.inami.remote.protocol.RemoteAudioMode
import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Test

class RemoteAudioUnitTest {
    @Test fun rangesFollowRfc9110() {
        assertEquals(RemoteAudioRange.Full(1_000L), RemoteAudioRangeParser.parse(null, 1_000L))
        assertEquals(RemoteAudioRange.Partial(10, 19, 1_000), RemoteAudioRangeParser.parse("bytes=10-19", 1_000L))
        assertEquals(RemoteAudioRange.Partial(990, 999, 1_000), RemoteAudioRangeParser.parse("bytes=990-", 1_000L))
        assertEquals(RemoteAudioRange.Partial(900, 999, 1_000), RemoteAudioRangeParser.parse("bytes=-100", 1_000L))
        assertEquals(RemoteAudioRange.Partial(0, 999, 1_000), RemoteAudioRangeParser.parse("bytes=-5000", 1_000L))
        assertEquals(RemoteAudioRange.Partial(500, 999, 1_000), RemoteAudioRangeParser.parse("bytes=500-5000", 1_000L))
        // Unparseable or multi-range headers are ignored and the whole file is served (I05).
        for (header in listOf("bytes=abc", "items=0-10", "bytes=0-1,4-5", "bytes=40-20", "bytes=--3", "bytes=+5-9", ""))
            assertEquals(header, RemoteAudioRange.Full(1_000L), RemoteAudioRangeParser.parse(header, 1_000L))
        // Only a well-formed range entirely past the end is unsatisfiable.
        assertEquals(RemoteAudioRange.Unsatisfiable(1_000L), RemoteAudioRangeParser.parse("bytes=1000-", 1_000L))
        assertEquals(RemoteAudioRange.Unsatisfiable(1_000L), RemoteAudioRangeParser.parse("bytes=-0", 1_000L))
    }

    @Test fun sessionsSurvivePausesButNotTheirMaximumAge() {
        var now = 0L
        val sessions = RemoteAudioSessionManager(clockMs = { now })
        val session = sessions.create("pc", "7", "r1", RemoteAudioMode.STREAM)
        assertTrue(RemoteAudioSessionManager.isSessionId(session.id))

        now += 20 * 60_000L // A long pause, then the player reads again.
        assertTrue(sessions.authorize(session.id) is RemoteAudioSessionAccess.Granted)
        now += 29 * 60_000L
        assertTrue(sessions.isLive(session.id))
        now += 2 * 60_000L
        assertEquals(RemoteAudioSessionAccess.Expired, sessions.authorize(session.id))
        assertEquals(RemoteAudioSessionAccess.NotFound, sessions.authorize(session.id))

        val old = sessions.create("pc", "7", "r1", RemoteAudioMode.STREAM)
        repeat(9) { now += 25 * 60_000L; assertTrue(sessions.authorize(old.id) is RemoteAudioSessionAccess.Granted) }
        now += 25 * 60_000L // Past four hours, however recently it was read.
        assertEquals(RemoteAudioSessionAccess.Expired, sessions.authorize(old.id))

        val kept = sessions.create("pc", "7", "r1", RemoteAudioMode.SAVE)
        sessions.create("laptop", "8", "r2", RemoteAudioMode.STREAM)
        now += 31 * 60_000L
        sessions.create("pc", "9", "r3", RemoteAudioMode.STREAM)
        assertEquals(2, sessions.removeExpired())
        assertFalse(sessions.isLive(kept.id))
        assertEquals(1, sessions.revokeClient("pc"))
        assertEquals(0, sessions.activeSessionCount())
    }

    @Test fun aStreamTakesTheOldestSaveSlotButASaveNeverInterruptsPlayback() {
        var capacity = 2
        val transfers = RemoteAudioTransfers { capacity }
        val save1 = Job(); val save2 = Job(); val stream1 = Job(); val stream2 = Job(); val stream3 = Job()
        assertTrue(transfers.acquire(RemoteAudioMode.SAVE, save1))
        assertTrue(transfers.acquire(RemoteAudioMode.SAVE, save2))
        assertTrue(transfers.acquire(RemoteAudioMode.STREAM, stream1))
        assertTrue(save1.isCancelled)
        assertFalse(save2.isCancelled)
        assertTrue(transfers.acquire(RemoteAudioMode.STREAM, stream2))
        assertTrue(save2.isCancelled)
        assertFalse(transfers.acquire(RemoteAudioMode.STREAM, stream3))
        assertFalse(transfers.acquire(RemoteAudioMode.SAVE, Job()))
        transfers.release(stream1)
        assertTrue(transfers.acquire(RemoteAudioMode.SAVE, Job()))
        capacity = 1
        stream2.cancel()
        assertEquals(1, transfers.activeCount())
    }
}

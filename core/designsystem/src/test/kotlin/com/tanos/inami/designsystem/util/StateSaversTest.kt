package com.tanos.inami.designsystem.util

import androidx.compose.runtime.saveable.SaverScope
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StateSaversTest {
    private val scope = SaverScope { true }

    @Test
    fun `an online song and a selection come back as they were`() {
        val track = RemoteTrack(
            sourceId = "abc",
            sourceUrl = "https://example.com/abc",
            title = "Song “one”",
            artist = "Artist",
            durationMs = 1_000,
            backend = StreamSource.entries.first(),
        )
        val saved = with(RemoteTrackSaver) { scope.save(track) }
        assertEquals(track, RemoteTrackSaver.restore(checkNotNull(saved)))
        assertNull(with(RemoteTrackSaver) { scope.save(null) })
        assertNull(RemoteTrackSaver.restore("not a song"))

        val ids = setSaver<Long>()
        assertEquals(setOf(3L, 1L), ids.restore(checkNotNull(with(ids) { scope.save(setOf(3L, 1L)) })))
    }
}

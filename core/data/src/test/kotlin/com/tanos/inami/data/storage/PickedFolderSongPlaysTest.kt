package com.tanos.inami.data.storage

import androidx.room.Room
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.PlayEventEntity
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.onlineSongId
import com.tanos.inami.model.onlineTrackKey
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Songs of picked folders have a small negative id, yet their plays count like those of any library song. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PickedFolderSongPlaysTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), InamiDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val playedAt = LocalDate.of(2026, 6, 1).atTime(12, 0).atZone(ZoneId.systemDefault()).toEpochSecond()

    @After
    fun close() = db.close()

    private suspend fun song(id: Long, title: String) = db.songDao().insert(
        SongEntity(id = id, mediaUri = "content://$id", displayName = title, title = title, artist = "Artist", album = "Album", durationMs = 200_000),
    )

    @Test
    fun `a played song is not taken for a forgotten one`() = runBlocking {
        song(PICKED, "played")
        song(PICKED - 1, "never played")
        db.playStatsDao().recordPlay(PlayEventEntity(songId = PICKED, playedAtSec = playedAt, msPlayed = 200_000, completed = true))

        val rows = db.storageSenseDao().listeningSignals().associateBy { it.title }

        assertEquals(playedAt, rows.getValue("played").lastLibraryPlaySec)
        assertNull(rows.getValue("never played").lastLibraryPlaySec)
    }

    @Test
    fun `the recap points at the library song once it is played after a stream`() = runBlocking {
        song(PICKED, "played")
        val streamed = onlineSongId(onlineTrackKey("played", "Artist"))
        db.playStatsDao().recordPlay(
            PlayEventEntity(songId = streamed, playedAtSec = playedAt, msPlayed = 200_000, completed = true, title = "played", artist = "Artist"),
        )
        db.playStatsDao().recordPlay(PlayEventEntity(songId = PICKED, playedAtSec = playedAt + 60, msPlayed = 200_000, completed = true))

        val recap = db.recapDao().topSongs(2026, 5).single()

        assertEquals(PICKED, recap.songId)
        assertEquals(2, recap.plays.toInt())
    }

    private companion object {
        const val PICKED = -1_234_567_890L
    }
}

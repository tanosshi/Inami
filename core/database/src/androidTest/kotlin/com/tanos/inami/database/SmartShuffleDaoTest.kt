package com.tanos.inami.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmartShuffleDaoTest {
    private lateinit var database: InamiDatabase

    @Before
    fun createDatabase() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            InamiDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun closeDatabase() = database.close()

    @Test
    fun candidatesUseIndexedLocalRelationshipsAndBoundedStats() = runTest {
        val firstId = database.songDao().insert(song("content://library/one/a.mp3", "A", "Artist A", "Album A"))
        val secondId = database.songDao().insert(song("content://library/one/b.mp3", "B", "Artist B", "Album B"))
        val thirdId = database.songDao().insert(song("content://library/two/c.mp3", "C", "Artist C", "Album C"))
        val genreId = database.genreDao().insert(GenreEntity(name = "Rock"))
        database.genreDao().link(SongGenreCrossRef(firstId, genreId))
        database.genreDao().link(SongGenreCrossRef(secondId, genreId))
        val playlistId = database.playlistDao().insertPlaylist(
            PlaylistEntity(name = "Pair", createdAtSec = 1),
        )
        database.playlistDao().insertMembers(
            listOf(
                PlaylistSongEntity(playlistId, firstId, 0),
                PlaylistSongEntity(playlistId, thirdId, 1),
            ),
        )
        database.playStatsDao().record(
            PlayEventEntity(songId = secondId, playedAtSec = 10, msPlayed = 180_000, completed = true),
        )
        database.playStatsDao().record(
            PlayEventEntity(songId = secondId, playedAtSec = 20, msPlayed = 8_000, completed = false),
        )

        val dao = database.smartShuffleDao()
        dao.recordTransition(firstId, secondId, completedDelta = 1, manualDelta = 0, earlySkipDelta = 0, observedAt = 1_000)
        dao.recordTransition(firstId, secondId, completedDelta = 0, manualDelta = 1, earlySkipDelta = 1, observedAt = 2_000)

        assertEquals(listOf(secondId), dao.candidateIdsBySharedGenres(firstId, 100))
        assertEquals(listOf(thirdId), dao.candidateIdsBySharedPlaylists(firstId, 80))
        val transition = dao.transitionsFrom(firstId, 60).single()
        assertEquals(1, transition.completedTransitions)
        assertEquals(1, transition.manualQueueTransitions)
        assertEquals(1, transition.earlySkipTransitions)
        assertEquals(2_000, transition.lastObservedAt)

        val projection = dao.candidateProjections(listOf(secondId)).single()
        assertEquals(1, projection.playCount)
        assertEquals(1, projection.earlySkipCount)
        assertEquals(setOf(genreId), projection.genreIdsCsv.split(',').map(String::toLong).toSet())
        assertFalse(projection.isFavourite)
    }

    @Test
    fun transitionCountsSaturateAndSongDeletionCascades() = runTest {
        val firstId = database.songDao().insert(song("content://a", "A", "Artist", "Album"))
        val secondId = database.songDao().insert(song("content://b", "B", "Artist", "Album"))
        val dao = database.smartShuffleDao()

        dao.recordTransition(
            firstId,
            secondId,
            completedDelta = Int.MAX_VALUE,
            manualDelta = Int.MAX_VALUE,
            earlySkipDelta = Int.MAX_VALUE,
            observedAt = 1,
        )
        val transition = dao.transitionsFrom(firstId, 1).single()
        assertEquals(1_000_000, transition.completedTransitions)
        assertEquals(1_000_000, transition.manualQueueTransitions)
        assertEquals(1_000_000, transition.earlySkipTransitions)

        database.songDao().purgeRecycled(listOf(secondId))
        assertEquals(emptyList<SmartShuffleTransitionEntity>(), dao.transitionsFrom(firstId, 1))
    }

    private fun song(uri: String, title: String, artist: String, album: String): SongEntity =
        SongEntity(
            mediaUri = uri,
            displayName = uri.substringAfterLast('/'),
            title = title,
            artist = artist,
            album = album,
            durationMs = 180_000,
        )
}

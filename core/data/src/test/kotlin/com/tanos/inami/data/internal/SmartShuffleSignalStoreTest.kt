package com.tanos.inami.data.internal

import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.SmartShuffleQueueItem
import com.tanos.inami.data.SmartShuffleSourceType
import com.tanos.inami.data.SmartShuffleTransitionEvent
import com.tanos.inami.data.SmartShuffleTransitionType
import com.tanos.inami.database.SmartShuffleCandidateProjection
import com.tanos.inami.database.SmartShuffleDao
import com.tanos.inami.database.SmartShuffleTransitionEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartShuffleSignalStoreTest {
    private val dao = mockk<SmartShuffleDao>()
    private val favorites = mockk<FavoritesRepository>()
    private val store = SmartShuffleSignalStore(dao, favorites)

    @Test
    fun `candidate union is bounded deduplicated and favorite aware`() = runTest {
        coEvery { dao.candidateIdsBySharedGenres(1, 100) } returns (2L..101L).toList()
        coEvery { dao.transitionsFrom(1, 60) } returns (102L..161L).map {
            SmartShuffleTransitionEntity(1, it, completedTransitions = 1, lastObservedAt = 1)
        }
        coEvery { dao.candidateIdsBySharedPlaylists(1, 80) } returns (162L..241L).toList()
        coEvery { dao.candidateIdsByArtist(1, "Artist", "", 60) } returns (242L..301L).toList()
        coEvery { dao.candidateIdsByAlbumOrFolder(1, "Album", "content://folder/", 40) } returns
            (302L..341L).toList()
        coEvery { dao.leastRecentlyPlayedCandidateIds(100) } returns (342L..441L).toList()
        coEvery { dao.maxPlayableSongId() } returns 500
        coEvery { dao.candidateIdsAtOrAfter(any(), 60) } returns (441L..500L).toList()
        coEvery { dao.candidateProjections(any()) } answers {
            firstArg<List<Long>>().map(::projection)
        }
        every { favorites.observeFavorites() } returns flowOf(setOf(2L))

        val candidates = store.candidates(seed(), randomSeed = 4)

        assertEquals(300, candidates.size)
        assertEquals(candidates.size, candidates.map { it.songId }.distinct().size)
        assertTrue(candidates.first { it.songId == 2L }.isFavourite)
        coVerify(exactly = 1) {
            dao.candidateProjections(match { it.size == 300 })
        }
    }

    @Test
    fun `transition type maps to one bounded aggregate update`() = runTest {
        coEvery { dao.recordTransition(any(), any(), any(), any(), any(), any()) } returns Unit
        coEvery { dao.trimTransitionsFrom(1, 200) } returns 0

        store.recordTransition(
            SmartShuffleTransitionEvent(
                fromLocalSongId = 1,
                toLocalSongId = 2,
                type = SmartShuffleTransitionType.EARLY_SKIP,
                observedAtEpochMs = 123,
            ),
        )

        coVerify(exactly = 1) {
            dao.recordTransition(
                fromSongId = 1,
                toSongId = 2,
                completedDelta = 0,
                manualDelta = 0,
                earlySkipDelta = 1,
                observedAt = 123,
            )
        }
        coVerify(exactly = 1) { dao.trimTransitionsFrom(1, 200) }
    }

    private fun seed() = SmartShuffleQueueItem(
        queueIndex = 0,
        stableQueueId = "local:1",
        localSongId = 1,
        sourceType = SmartShuffleSourceType.LOCAL,
        title = "Seed",
        artists = listOf("Artist"),
        albumArtist = null,
        album = "Album",
        genres = emptySet(),
        year = 2000,
        durationMs = 180_000,
        folderKey = "content://folder/",
        isPlayable = true,
        isUnavailable = false,
        wasManuallyPinned = false,
    )

    private fun projection(songId: Long) = SmartShuffleCandidateProjection(
        songId = songId,
        title = "Song $songId",
        artist = "Artist",
        albumArtist = null,
        album = "Album",
        year = 2000,
        durationMs = 180_000,
        folderKey = "content://folder/",
        isFavourite = false,
        playCount = 0,
        lastPlayedAt = null,
        earlySkipCount = 0,
        genreIdsCsv = "1,2",
        playlistIdsCsv = "3",
    )
}

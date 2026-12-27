package com.tanos.inami.data.impl

import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SongLibraryFilter
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.data.toSqlQuery
import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.SortOrder
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import com.tanos.inami.model.ReleaseYears
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicRepositoryPagingTest {

    @Test
    fun `paging query keeps filtering and ordering inside SQLite`() {
        val sql = SongPagingRequest(
            sortOrder = SortOrder.PLAY_COUNT_DESC,
            filters = setOf(SongLibraryFilter.LIKED, SongLibraryFilter.NEVER_PLAYED),
            matchAllFilters = false,
            favoriteSongIds = setOf(7L, 11L),
            excludeUnknownArtist = true,
            nowEpochSeconds = 1_725_000_000L,
        ).toSqlQuery().sql

        assertTrue(sql.contains("songs.id IN (7, 11) OR NOT EXISTS"))
        assertTrue(sql.contains("LOWER(TRIM(songs.artist)) NOT IN ('<unknown>', 'unknown artist')"))
        assertTrue(sql.contains("ORDER BY playCount DESC, songs.sortTitle ASC, songs.id ASC"))
        assertFalse(sql.contains("LIMIT"))
    }

    @Test
    fun `release years narrow the list whatever the other filters match`() {
        val sql = SongPagingRequest(
            sortOrder = SortOrder.YEAR_ASC,
            filters = setOf(SongLibraryFilter.DOWNLOADED, SongLibraryFilter.NEVER_PLAYED),
            matchAllFilters = false,
            releaseYears = ReleaseYears(decades = setOf(1990)),
        ).toSqlQuery().sql

        assertTrue(sql.contains(") AND (songs.year BETWEEN 1990 AND 1999)"))
        assertTrue(sql.contains("ORDER BY (songs.year <= 0) ASC, songs.year ASC"))
    }

    @Test
    fun `explicit batch lookup preserves requested order and chunks SQLite binds`() = runTest {
        val requestedIds = (1L..901L).toList().reversed()
        val songDao = mockk<SongDao> {
            every { observeAll() } returns flowOf(emptyList())
            coEvery { getByIds(any()) } answers {
                firstArg<List<Long>>().reversed().map(::songEntity)
            }
        }
        val repository = repository(songDao)

        val songs = repository.getSongs(requestedIds)

        assertEquals(requestedIds, songs.map { it.id })
        io.mockk.coVerify(exactly = 2) { songDao.getByIds(any()) }
    }

    private fun kotlinx.coroutines.test.TestScope.repository(songDao: SongDao) = MusicRepositoryImpl(
        songDao = songDao,
        albumDao = mockk<AlbumDao>(relaxed = true),
        artistDao = mockk<ArtistDao>(relaxed = true),
        metadataCacheDao = mockk<MetadataCacheDao>(relaxed = true),
        genreDao = mockk<GenreDao>(relaxed = true),
        settingsRepository = mockk<SettingsRepository>(relaxed = true),
        defaultDispatcher = UnconfinedTestDispatcher(testScheduler),
        applicationScope = backgroundScope,
        recyclingBinRepository = mockk(relaxed = true),
        deviceDeleteRequests = mockk(relaxed = true),
        folderIndex = mockk(relaxed = true),
    )

    private fun songEntity(id: Long) = SongEntity(
        id = id,
        mediaUri = "content://song/$id",
        displayName = "Song $id",
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000,
    )
}

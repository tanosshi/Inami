package com.tanos.inami.data.impl

import androidx.sqlite.db.SupportSQLiteQuery
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.SongListRow
import com.tanos.inami.model.SortOrder
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicRepositoryWindowTest {

    @Test
    fun `song window uses bounded database ordering and lightweight rows`() = runTest {
        val query = slot<SupportSQLiteQuery>()
        val songDao = mockk<SongDao> {
            every { observeAll() } returns flowOf(emptyList())
            every { observeVisibleWindow(capture(query)) } returns flowOf(
                listOf(
                    SongListRow(
                        id = 7,
                        title = "Track",
                        artist = "Artist",
                        album = "Album",
                        durationMs = 180_000,
                        artworkUri = null,
                    ),
                ),
            )
        }
        val repository = repository(songDao)

        val result = repository.observeSongWindow(SortOrder.TITLE_DESC, 100).first()

        assertEquals(listOf(7L), result.map { it.id })
        assertTrue(query.captured.sql.contains("ORDER BY title COLLATE NOCASE DESC, id DESC"))
        assertTrue(query.captured.sql.endsWith("LIMIT ?"))
        assertEquals(1, query.captured.argCount)
        verify(exactly = 1) { songDao.observeAll() }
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
        metadataCacheDao = mockk<MetadataCacheDao>(relaxed = true),
        genreDao = mockk<GenreDao>(relaxed = true),
        settingsRepository = mockk<SettingsRepository>(relaxed = true),
        defaultDispatcher = UnconfinedTestDispatcher(testScheduler),
        applicationScope = backgroundScope,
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

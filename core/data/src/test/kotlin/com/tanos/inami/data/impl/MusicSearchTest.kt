package com.tanos.inami.data.impl

import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.internal.LyricsSearchUtils
import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.MetadataWithSong
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.model.AppSettings
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

class MusicSearchTest {
    @Test
    fun `query terms can match across artist and title`() {
        assertTrue(matchesSongQuery("Hello", "Ichiko", "Boom", "Ichiko hello"))
    }

    @Test
    fun `query terms can be in any order and use extra whitespace`() {
        assertTrue(matchesSongQuery("Hello", "Ichiko", "Boom", "  boom   HELLO ichiko "))
    }

    @Test
    fun `every query term must match`() {
        assertFalse(matchesSongQuery("Hello", "Ichiko", "Boom", "Ichiko goodbye"))
    }

    @Test
    fun `search by lyrics combines indexed and fallback results`() = runTest {
        val songDao = mockk<SongDao>()
        val metadataCacheDao = mockk<MetadataCacheDao>()
        val genreDao = mockk<GenreDao>(relaxed = true)
        val settingsRepository = mockk<SettingsRepository>()

        every { songDao.observeAll() } returns flowOf(emptyList())
        every { settingsRepository.observeSettings() } returns flowOf(AppSettings(lyricsPreIndexEnabled = true))

        val indexedSong = songEntity(1, "Indexed track")
        val fallbackSong = songEntity(2, "Fallback track")

        coEvery { metadataCacheDao.searchByWords(listOf("hello", "world")) } returns listOf(
            com.tanos.inami.database.LyricsSearchIndexEntity(
                word = "hello",
                songId = indexedSong.id,
                lineNumber = 0,
                lineText = "hello world",
            ),
            com.tanos.inami.database.LyricsSearchIndexEntity(
                word = "world",
                songId = indexedSong.id,
                lineNumber = 0,
                lineText = "hello world",
            ),
        )
        coEvery { songDao.getById(indexedSong.id) } returns indexedSong
        coEvery { metadataCacheDao.getAllWithLyrics() } returns listOf(
            MetadataWithSong(
                song = fallbackSong,
                metadata = MetadataCacheEntity(songId = fallbackSong.id, lyrics = "hello world from the fallback path"),
            ),
        )

        val repository = MusicRepositoryImpl(
            songDao = songDao,
            albumDao = mockk<AlbumDao>(relaxed = true),
            artistDao = mockk<ArtistDao>(relaxed = true),
            metadataCacheDao = metadataCacheDao,
            genreDao = genreDao,
            settingsRepository = settingsRepository,
            defaultDispatcher = Dispatchers.Unconfined,
            applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            recyclingBinRepository = mockk(relaxed = true),
            folderIndex = mockk(relaxed = true),
        )

        val results = repository.searchByLyrics("hello world")

        assertEquals(setOf(1L, 2L), results.map { it.song.id }.toSet())
        assertTrue(results.any { it.song.id == 1L && it.matchedLyrics == listOf("hello world") })
        assertTrue(results.any { it.song.id == 2L && it.matchedLyrics.isNotEmpty() })
    }
}

private fun songEntity(id: Long, title: String) = SongEntity(
    id = id,
    mediaUri = "content://songs/$id",
    displayName = title,
    title = title,
    artist = "Artist $id",
    album = "Album $id",
    durationMs = 123_000,
)

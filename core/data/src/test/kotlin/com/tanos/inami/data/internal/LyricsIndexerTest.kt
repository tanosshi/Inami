package com.tanos.inami.data.internal

import com.tanos.inami.data.IndexState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.scan.LocalLyricsReader
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.LyricsIndexSnapshot
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsIndexerTest {

    @Test
    fun `indexes lyrics from cache or local files for all active songs`() = runTest {
        val songDao = mockk<SongDao>()
        val metadataCacheDao = mockk<MetadataCacheDao>(relaxed = true)
        val localLyricsReader = mockk<LocalLyricsReader>()
        val settingsRepository = mockk<SettingsRepository>(relaxed = true)

        val cachedSong = song(1, "file:///music/cached.mp3")
        val localSong = song(2, "file:///music/local.mp3")

        coEvery { songDao.getAllActive() } returns listOf(cachedSong, localSong)
        coEvery { metadataCacheDao.getProcessedSongIds() } returns emptyList()
        coEvery { metadataCacheDao.get(cachedSong.id) } returns MetadataCacheEntity(songId = cachedSong.id, lyrics = "Cached hello world")
        coEvery { metadataCacheDao.get(localSong.id) } returns null
        coEvery { localLyricsReader.read(localSong.mediaUri) } returns LocalLyricsReader.LocalLyrics(
            text = "Local lyrics everywhere",
            origin = LocalLyricsReader.LocalLyrics.Origin.SIDECAR,
        )

        val indexer = LyricsIndexer(
            songDao = songDao,
            metadataCacheDao = metadataCacheDao,
            localLyricsReader = localLyricsReader,
            settingsRepository = settingsRepository,
            languageDetector = com.tanos.inami.data.metadata.translation.DefaultLyricsLanguageDetector(),
            defaultDispatcher = Dispatchers.Unconfined,
            applicationScope = backgroundScope,
        )

        indexer.runIndexing(clearFirst = true)

        coVerify(exactly = 2) { metadataCacheDao.insertIndexEntries(any()) }
        coVerify(exactly = 1) { metadataCacheDao.clearLyricsIndex() }
        val completed = indexer.snapshotState() as com.tanos.inami.data.IndexState.Completed
        assertEquals(2, completed.indexedCount)
    }

    @Test
    fun `lyricless song is marked processed with hasLyrics false and no index rows`() = runTest {
        val songDao = mockk<SongDao>()
        val metadataCacheDao = mockk<MetadataCacheDao>(relaxed = true)
        val localLyricsReader = mockk<LocalLyricsReader>()
        val settingsRepository = mockk<SettingsRepository>(relaxed = true)

        val lyricless = song(1, "file:///music/silent.mp3")
        coEvery { songDao.getAllActive() } returns listOf(lyricless)
        coEvery { metadataCacheDao.getProcessedSongIds() } returns emptyList()
        coEvery { metadataCacheDao.get(lyricless.id) } returns null
        coEvery { localLyricsReader.read(lyricless.mediaUri) } returns null

        val indexer = indexer(songDao, metadataCacheDao, localLyricsReader, settingsRepository)
        indexer.runIndexing(clearFirst = false)

        coVerify(exactly = 0) { metadataCacheDao.insertIndexEntries(any()) }
        coVerify(exactly = 1) { metadataCacheDao.upsertIndexState(match { it.songId == 1L && !it.hasLyrics }) }
    }

    @Test
    fun `already processed songs are not re-resolved on a later run`() = runTest {
        val songDao = mockk<SongDao>()
        val metadataCacheDao = mockk<MetadataCacheDao>(relaxed = true)
        val localLyricsReader = mockk<LocalLyricsReader>()
        val settingsRepository = mockk<SettingsRepository>(relaxed = true)

        coEvery { songDao.getAllActive() } returns listOf(song(1, "file:///a.mp3"), song(2, "file:///b.mp3"))
        coEvery { metadataCacheDao.getProcessedSongIds() } returns listOf(1L, 2L)

        val indexer = indexer(songDao, metadataCacheDao, localLyricsReader, settingsRepository)
        indexer.runIndexing(clearFirst = false)

        coVerify(exactly = 0) { metadataCacheDao.get(any()) }
        coVerify(exactly = 0) { metadataCacheDao.insertIndexEntries(any()) }
        coVerify(exactly = 0) { metadataCacheDao.upsertIndexState(any()) }
        val completed = indexer.snapshotState() as IndexState.Completed
        assertEquals(2, completed.indexedCount)
    }

    @Test
    fun `invalidateSong clears index rows and processed marker`() = runTest {
        val metadataCacheDao = mockk<MetadataCacheDao>(relaxed = true)

        val indexer = indexer(mockk(), metadataCacheDao, mockk(), mockk(relaxed = true))
        indexer.invalidateSong(42L)

        coVerify(exactly = 1) { metadataCacheDao.clearLyricsIndexForSong(42L) }
        coVerify(exactly = 1) { metadataCacheDao.clearIndexStateForSong(42L) }
    }

    @Test
    fun `re-index clears per-song rows before inserting to stay idempotent`() = runTest {
        val songDao = mockk<SongDao>()
        val metadataCacheDao = mockk<MetadataCacheDao>(relaxed = true)
        val localLyricsReader = mockk<LocalLyricsReader>()
        val settingsRepository = mockk<SettingsRepository>(relaxed = true)

        val target = song(1, "file:///music/one.mp3")
        coEvery { songDao.getAllActive() } returns listOf(target)
        coEvery { metadataCacheDao.getProcessedSongIds() } returns emptyList()
        coEvery { metadataCacheDao.get(target.id) } returns MetadataCacheEntity(songId = target.id, lyrics = "hello world")
        coEvery { localLyricsReader.read(target.mediaUri) } returns null

        val indexer = indexer(songDao, metadataCacheDao, localLyricsReader, settingsRepository)
        indexer.runIndexing(clearFirst = false)

        coVerify(exactly = 1) { metadataCacheDao.clearLyricsIndexForSong(1L) }
        coVerify(exactly = 1) { metadataCacheDao.insertIndexEntries(any()) }
        coVerify(exactly = 1) { metadataCacheDao.upsertIndexState(match { it.songId == 1L && it.hasLyrics }) }
    }

    @Test
    fun `indexes russian lyrics with primary language ru`() = runTest {
        val songDao = mockk<SongDao>()
        val metadataCacheDao = mockk<MetadataCacheDao>(relaxed = true)
        val localLyricsReader = mockk<LocalLyricsReader>()
        val settingsRepository = mockk<SettingsRepository>(relaxed = true)

        val target = song(1, "file:///music/ru.mp3")
        coEvery { songDao.getAllActive() } returns listOf(target)
        coEvery { metadataCacheDao.getProcessedSongIds() } returns emptyList()
        coEvery { metadataCacheDao.get(target.id) } returns MetadataCacheEntity(
            songId = target.id,
            lyrics = "Подмосковные вечера ты знаешь как прекрасны эти вечера",
        )
        coEvery { localLyricsReader.read(target.mediaUri) } returns null

        indexer(songDao, metadataCacheDao, localLyricsReader, settingsRepository).runIndexing(clearFirst = false)

        coVerify(exactly = 1) {
            metadataCacheDao.upsertIndexState(
                match { it.songId == 1L && it.hasLyrics && it.primaryLanguage == "ru" && it.secondaryLanguage == null },
            )
        }
    }

    @Test
    fun `lyricless songs store null languages`() = runTest {
        val songDao = mockk<SongDao>()
        val metadataCacheDao = mockk<MetadataCacheDao>(relaxed = true)
        val localLyricsReader = mockk<LocalLyricsReader>()
        val settingsRepository = mockk<SettingsRepository>(relaxed = true)

        val lyricless = song(1, "file:///music/silent.mp3")
        coEvery { songDao.getAllActive() } returns listOf(lyricless)
        coEvery { metadataCacheDao.getProcessedSongIds() } returns emptyList()
        coEvery { metadataCacheDao.get(lyricless.id) } returns null
        coEvery { localLyricsReader.read(lyricless.mediaUri) } returns null

        indexer(songDao, metadataCacheDao, localLyricsReader, settingsRepository).runIndexing(clearFirst = false)

        coVerify(exactly = 1) {
            metadataCacheDao.upsertIndexState(
                match {
                    it.songId == 1L && !it.hasLyrics &&
                        it.primaryLanguage == null && it.secondaryLanguage == null
                },
            )
        }
    }

    @Test
    fun `re-index replaces previous language when lyrics change`() = runTest {
        val songDao = mockk<SongDao>()
        val metadataCacheDao = mockk<MetadataCacheDao>(relaxed = true)
        val localLyricsReader = mockk<LocalLyricsReader>()
        val settingsRepository = mockk<SettingsRepository>(relaxed = true)

        val target = song(1, "file:///music/switch.mp3")
        coEvery { songDao.getAllActive() } returns listOf(target)
        coEvery { metadataCacheDao.getProcessedSongIds() } returns emptyList()
        coEvery { localLyricsReader.read(target.mediaUri) } returns null

        coEvery { metadataCacheDao.get(target.id) } returns MetadataCacheEntity(
            songId = target.id,
            lyrics = "Подмосковные вечера прекрасны",
        )
        indexer(songDao, metadataCacheDao, localLyricsReader, settingsRepository).runIndexing(clearFirst = false)
        coVerify {
            metadataCacheDao.upsertIndexState(match { it.primaryLanguage == "ru" })
        }

        coEvery { metadataCacheDao.getProcessedSongIds() } returns emptyList()
        coEvery { metadataCacheDao.get(target.id) } returns MetadataCacheEntity(
            songId = target.id,
            lyrics = "月亮代表我的心 永远的爱",
        )
        indexer(songDao, metadataCacheDao, localLyricsReader, settingsRepository).runIndexing(clearFirst = false)
        coVerify {
            metadataCacheDao.upsertIndexState(match { it.primaryLanguage == "zh" && it.secondaryLanguage != "ru" })
        }
    }

    @Test
    fun `hasPendingWork reflects processed vs active counts`() = runTest {
        val songDao = mockk<SongDao>()
        val metadataCacheDao = mockk<MetadataCacheDao>()

        coEvery { songDao.activeCount() } returns 10
        coEvery { metadataCacheDao.getProcessedCount() } returns 10
        val indexer = indexer(songDao, metadataCacheDao, mockk(), mockk(relaxed = true))
        assertFalse(indexer.hasPendingWork())

        coEvery { metadataCacheDao.getProcessedCount() } returns 7
        assertTrue(indexer.hasPendingWork())
    }

    @Test
    fun `clear index resets database state and persisted snapshot`() = runTest {
        val metadataCacheDao = mockk<MetadataCacheDao>(relaxed = true)
        val settingsRepository = mockk<SettingsRepository>(relaxed = true)
        val indexer = indexer(mockk(), metadataCacheDao, mockk(), settingsRepository)

        indexer.clearIndex()

        coVerify(exactly = 1) { metadataCacheDao.clearLyricsIndex() }
        coVerify(exactly = 1) { metadataCacheDao.clearAllIndexState() }
        coVerify(exactly = 1) { settingsRepository.setLyricsIndexSnapshot(LyricsIndexSnapshot()) }
        assertEquals(IndexState.Idle, indexer.snapshotState())
    }

    private fun indexer(
        songDao: SongDao,
        metadataCacheDao: MetadataCacheDao,
        localLyricsReader: LocalLyricsReader,
        settingsRepository: SettingsRepository,
        languageDetector: com.tanos.inami.data.metadata.translation.LyricsLanguageDetector =
            com.tanos.inami.data.metadata.translation.DefaultLyricsLanguageDetector(),
    ) = LyricsIndexer(
        songDao = songDao,
        metadataCacheDao = metadataCacheDao,
        localLyricsReader = localLyricsReader,
        settingsRepository = settingsRepository,
        languageDetector = languageDetector,
        defaultDispatcher = Dispatchers.Unconfined,
        applicationScope = kotlinx.coroutines.CoroutineScope(Dispatchers.Unconfined),
    )

    private fun song(id: Long, mediaUri: String) = SongEntity(
        id = id,
        mediaUri = mediaUri,
        displayName = "Song $id",
        title = "Song $id",
        artist = "Artist $id",
        album = "Album $id",
        durationMs = 120_000,
    )
}

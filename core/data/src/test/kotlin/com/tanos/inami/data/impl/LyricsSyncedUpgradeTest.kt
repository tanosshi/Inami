package com.tanos.inami.data.impl

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LyricsIndexController
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.LyricsLookup
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.fetchers.OnlineLyricsResult
import com.tanos.inami.data.scan.LocalLyricsReader
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.TimedLyricsRow
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.EnricherBehavior
import com.tanos.inami.model.EnrichmentContext
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.Song
import com.tanos.inami.model.TranslationProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSyncedUpgradeTest {
    private val plain = "First line\nSecond line"
    private val synced = "[00:01.00]First line\n[00:04.00]Second line"

    private fun repository(
        behavior: EnricherBehavior,
        fetcher: MetadataFetcher,
        dispatcher: TestDispatcher,
        dao: MetadataCacheDao = mockk<MetadataCacheDao>(relaxed = true).also { coEvery { it.get(any()) } returns null },
    ) =
        LyricsRepositoryImpl(
            context = mockk(relaxed = true),
            dao = dao,
            songInfoDao = mockk(relaxed = true),
            fetcher = fetcher,
            settingsRepository = mockk<SettingsRepository> {
                every { observeSettings() } returns flowOf(
                    AppSettings(
                        lyricsSource = LyricsSource.PREFER_LOCAL,
                        metadataEnricherOptions = setOf(MetadataEnricherOption.LYRICS_LRCLIB),
                        enricherBehavior = behavior,
                    ),
                )
            },
            musicRepository = mockk<MusicRepository> {
                coEvery { getSong(1) } returns Song(1, "Song", "Artist", "Album", 200_000, sourceUri = "content://1")
            },
            localLyricsReader = mockk<LocalLyricsReader> {
                every { read(any(), any(), any(), any()) } returns LocalLyricsReader.LocalLyrics(plain, LocalLyricsReader.LocalLyrics.Origin.SIDECAR)
            },
            lyricsIndexController = mockk<LyricsIndexController>(relaxed = true),
            ioDispatcher = dispatcher,
        )

    private fun onlineFetcher(): MetadataFetcher = mockk(relaxed = true) {
        coEvery { lookUpLyrics(any(), any(), any(), any(), any(), any(), any(), any()) } returns
            LyricsLookup(OnlineLyricsResult(synced), conclusive = true)
        every { lyricsFitTrack(any(), any()) } returns true
    }

    @Test
    fun `plain local lyrics are replaced by synced ones found online`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val result = repository(EnricherBehavior(), onlineFetcher(), dispatcher).load(1, "Song", "Artist", "Album")

        assertTrue((result as InamiResult.Success).data is Lyrics.Synced)
    }

    @Test
    fun `with the lyrics enricher off plain lyrics stay and nothing is looked up`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fetcher = onlineFetcher()
        val behavior = EnricherBehavior(contexts = EnrichmentContext.entries.toSet() - EnrichmentContext.LYRICS)
        val result = repository(behavior, fetcher, dispatcher).load(1, "Song", "Artist", "Album")

        assertTrue((result as InamiResult.Success).data is Lyrics.Plain)
        coVerify(exactly = 0) { fetcher.lookUpLyrics(any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a search that found nothing with every source answering is not repeated on the next play`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val stored = mutableListOf<MetadataCacheEntity>()
        val dao = mockk<MetadataCacheDao>(relaxed = true)
        coEvery { dao.get(any()) } answers { stored.lastOrNull() }
        coEvery { dao.upsert(capture(stored)) } returns Unit
        val fetcher = mockk<MetadataFetcher>(relaxed = true) {
            coEvery { lookUpLyrics(any(), any(), any(), any(), any(), any(), any(), any()) } returns LyricsLookup(null, conclusive = true)
        }
        val repository = repository(EnricherBehavior(), fetcher, dispatcher, dao)

        repository.load(1, "Song", "Artist", "Album")
        repository.load(1, "Song", "Artist", "Album")

        coVerify(exactly = 1) { fetcher.lookUpLyrics(any(), any(), any(), any(), any(), any(), any(), any()) }
        assertNotNull(stored.last().lyricsMissAtEpochMs)
    }

    @Test
    fun `screens asking for the same song at once share one search`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fetcher = onlineFetcher()
        val repository = repository(EnricherBehavior(), fetcher, dispatcher)

        val results = List(3) { async { repository.load(1, "Song", "Artist", "Album") } }.awaitAll()

        assertTrue(results.all { (it as InamiResult.Success).data is Lyrics.Synced })
        coVerify(exactly = 1) { fetcher.lookUpLyrics(any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a miss while a source was failing is asked again`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val stored = mutableListOf<MetadataCacheEntity>()
        val dao = mockk<MetadataCacheDao>(relaxed = true)
        coEvery { dao.get(any()) } answers { stored.lastOrNull() }
        coEvery { dao.upsert(capture(stored)) } returns Unit
        val fetcher = mockk<MetadataFetcher>(relaxed = true) {
            coEvery { lookUpLyrics(any(), any(), any(), any(), any(), any(), any(), any()) } returns LyricsLookup(null, conclusive = false)
        }
        val repository = repository(EnricherBehavior(), fetcher, dispatcher, dao)

        repository.load(1, "Song", "Artist", "Album")
        repository.load(1, "Song", "Artist", "Album")

        coVerify(exactly = 2) { fetcher.lookUpLyrics(any(), any(), any(), any(), any(), any(), any(), any()) }
        assertNull(stored.lastOrNull()?.lyricsMissAtEpochMs)
    }

    @Test
    fun `translated lines are timed word by word like the original`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cached = MetadataCacheEntity(
            songId = 1,
            lyrics = synced,
            translatedLyrics = "[00:01.00]Erste Zeile hier\n[00:04.00]Zweite Zeile",
            translatedLang = "de",
            translationProvider = TranslationProvider.GOOGLE_GTX.name,
        )
        val dao = mockk<MetadataCacheDao>(relaxed = true) { every { observe(1) } returns flowOf(cached) }

        val lyrics = repository(EnricherBehavior(), onlineFetcher(), dispatcher, dao).observeTranslation(1).first()?.lyrics

        val line = (lyrics as Lyrics.Synced).lines.first()
        assertEquals("Erste Zeile hier", line.words.joinToString("") { it.text })
        assertEquals(3, line.words.size)
        assertTrue(line.words.last().endMs <= 4_000)
    }

    @Test
    fun `a sample song needs enough sung lines`() = runTest {
        fun timed(count: Int, text: (Int) -> String) = List(count) { "[00:%02d.00]%s".format(it + 1, text(it)) }.joinToString("\n")
        val dao = mockk<MetadataCacheDao>(relaxed = true) {
            coEvery { randomTimedLyrics(any(), any()) } returns listOf(
                TimedLyricsRow(1, "Quiet", "Artist", "Album", timed(12) { if (it < 3) "line $it" else "" }),
                TimedLyricsRow(2, "Full", "Artist", "Album", timed(12) { "line $it" }),
            )
        }
        val repository = repository(EnricherBehavior(), onlineFetcher(), StandardTestDispatcher(testScheduler), dao)

        val sample = repository.randomSyncedSample(minLines = 12)

        assertEquals("Full", sample?.title)
        assertEquals(12, sample?.lines?.size)
        coEvery { dao.randomTimedLyrics(any(), any()) } returns emptyList()
        assertNull(repository.randomSyncedSample(minLines = 12))
    }

    @Test
    fun `lyrics the person wrote are never looked up again or replaced`() = runTest {
        val own = MetadataCacheEntity(songId = 1, lyrics = "[00:02.00]mine", lyricsOrigin = "EDITED")
        val dao = mockk<MetadataCacheDao>(relaxed = true) { coEvery { get(1) } returns own }
        val fetcher = onlineFetcher()

        val result = repository(EnricherBehavior(), fetcher, StandardTestDispatcher(testScheduler), dao).load(1, "Song", "Artist", "Album")

        assertEquals("mine", ((result as InamiResult.Success).data as Lyrics.Synced).lines.single().text)
        coVerify(exactly = 0) { fetcher.lookUpLyrics(any(), any(), any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.upsert(any()) }
    }
}

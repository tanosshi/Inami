package com.tanos.inami.provider.youtube.data.impl

import com.tanos.inami.data.AiMusicBlocklist
import com.tanos.inami.data.AiMusicBlockedException
import com.tanos.inami.data.OnlineLookup
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SourceHealthGate
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.AiArtist
import com.tanos.inami.model.AiMusicFilter
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.network.StreamExtractor
import com.tanos.inami.provider.youtube.data.internal.FoundUpload
import com.tanos.inami.provider.youtube.data.internal.FoundUploads
import com.tanos.inami.provider.youtube.data.internal.ReleasedSong
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.Optional
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WantedSongTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var searches = 0

    private fun song(id: String, title: String, explicit: Boolean) = RemoteTrack(
        sourceId = id, sourceUrl = "https://www.youtube.com/watch?v=$id", title = title, artist = "KATSEYE",
        durationMs = 132_000L, backend = StreamSource.NEWPIPE, explicit = explicit,
        youtubeInfo = YouTubeMusicResultInfo(videoId = id, resultType = "song"),
    )

    private val original = song("tcUdXrMbTJs", "PINKY UP", explicit = true)
    private val cleanEdit = song("pSvsH1MTMsU", "PINKY UP (Clean Edit)", explicit = false)
    private var catalog = listOf(original, cleanEdit)
    private var catalogLength: Long? = 132_000L
    private var albumSong: RemoteTrack? = null

    private val youtube = object : StreamExtractor {
        override val backend = StreamSource.NEWPIPE
        override suspend fun search(query: String, limit: Int) = unmarked()
        override suspend fun searchSongs(query: String, limit: Int) = unmarked().also { searches++ }
        override suspend fun resolve(track: RemoteTrack) = error("not needed")

        // Search rows don't carry the explicit mark; only the catalog answer does.
        private fun unmarked() = catalog.map { it.copy(explicit = false) }
    }

    private val lookup = OnlineLookup.spec("PINKY UP", "KATSEYE").let { spec ->
        RemoteTrack(sourceId = spec.id, sourceUrl = spec.uri, title = spec.title, artist = spec.artist, backend = StreamSource.NEWPIPE)
    }

    private fun repository(filter: AiMusicFilter, file: File, nowMs: () -> Long = { 1_000L }, validSinceMs: Long = 0L) = StreamingRepositoryImpl(
        extractors = setOf(youtube),
        artistSearchService = mockk(relaxed = true),
        settingsRepository = mockk<SettingsRepository>(relaxed = true) {
            every { observeSettings() } returns flowOf(AppSettings(streamingEnabled = true, hideExplicitSongs = true))
        },
        sourceHealth = SourceHealthGate.None,
        soulseekRepository = Optional.empty(),
        soulseekEngine = Optional.empty(),
        itunesLookup = mockk { io.mockk.coEvery { releasedSong(any(), any()) } answers { catalogLength?.let { ReleasedSong(it, "Album") } } },
        albumCatalogLookup = mockk(relaxed = true),
        metadataFetcher = mockk(relaxed = true),
        searchMetadata = mockk(relaxed = true),
        invidiousClient = mockk(relaxed = true),
        directClient = mockk(relaxed = true),
        youTubeHealth = mockk(relaxed = true),
        poTokenMinter = mockk(relaxed = true),
        urlCache = mockk(relaxed = true),
        sponsorSegments = mockk(relaxed = true),
        lyricsRepository = mockk(relaxed = true),
        spotifySongMatches = mockk(relaxed = true),
        aiMusicBlocklist = mockk<AiMusicBlocklist> {
            every { this@mockk.filter } returns MutableStateFlow(filter)
            io.mockk.coEvery { current() } returns filter
        },
        youtubeMusic = {
            object : YouTubeMusicRepository by mockk<YouTubeMusicRepository>() {
                override suspend fun catalogSongs(query: String) = Result.success(catalog)
                override suspend fun songOnAlbum(title: String, artist: String, album: String, durationMs: Long) = Result.success(albumSong)
            }
        },
        foundUploads = FoundUploads(file, Dispatchers.IO, nowMs, validSinceMs),
        applicationScope = scope,
        ioDispatcher = Dispatchers.IO,
    )

    private val hidesExplicit get() = AiMusicFilter(emptyList(), hidesExplicit = true)

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `an explicit song that was tapped is found while search still hides it`() = runBlocking {
        val repository = repository(hidesExplicit, folder.newFile())
        val found = repository.playableTrack(lookup).getOrThrow()
        assertEquals("tcUdXrMbTJs", found?.sourceId)
        assertEquals("PINKY UP", found?.title)
        assertTrue(repository.searchSongs("KATSEYE PINKY UP", 10).none { it.sourceId == "tcUdXrMbTJs" })
    }

    @Test
    fun `a found song is not searched for again after a restart until it is old`() = runBlocking {
        val file = folder.newFile()
        repository(hidesExplicit, file).playableTrack(lookup).getOrThrow()
        assertEquals("tcUdXrMbTJs", repository(hidesExplicit, file).playableTrack(lookup).getOrThrow()?.sourceId)
        assertEquals(1, searches)
        val monthLater = { 32L * 24 * 60 * 60 * 1_000 }
        repository(hidesExplicit, file, monthLater).playableTrack(lookup).getOrThrow()
        assertEquals(2, searches)
    }

    @Test
    fun `an upload whose length could not be checked is not remembered`() = runBlocking {
        catalog = listOf(original.copy(sourceId = "fan", sourceUrl = "https://www.youtube.com/watch?v=fan", youtubeInfo = null))
        catalogLength = null
        val file = folder.newFile()
        assertEquals("fan", repository(hidesExplicit, file).playableTrack(lookup).getOrThrow()?.sourceId)
        assertEquals("", file.readText())
        catalogLength = 132_000L
        repository(hidesExplicit, file).playableTrack(lookup).getOrThrow()
        assertTrue(file.readText().contains("fan"))
    }

    private fun onlyFan(durationMs: Long) = listOf(
        original.copy(sourceId = "fan", sourceUrl = "https://www.youtube.com/watch?v=fan", durationMs = durationMs,
            youtubeInfo = YouTubeMusicResultInfo(videoId = "fan"),
        ),
    )

    @Test
    fun `an upload of another length plays at the first tap, the same one each time, and says so`() = runBlocking {
        catalog = onlyFan(200_000L)
        val file = folder.newFile()
        val repository = repository(hidesExplicit, file)
        repeat(3) {
            val played = repository.playableTrack(lookup).getOrThrow()
            assertEquals("fan", played?.sourceId)
            assertEquals(132_000L, played?.durationMs)
        }
        val kept = FoundUploads(file, Dispatchers.IO, { 1_000L }).get(lookup.sourceUrl)
        assertEquals("“PINKY UP” plays from a 3:20 upload. The released song is 2:12.", kept?.notice("PINKY UP"))
    }

    @Test
    fun `the song on its album's page beats an upload of another length`() = runBlocking {
        catalog = onlyFan(200_000L)
        albumSong = original.copy(sourceId = "onAlbum")
        val file = folder.newFile()
        assertEquals("onAlbum", repository(hidesExplicit, file).playableTrack(lookup).getOrThrow()?.sourceId)
        assertNull(FoundUploads(file, Dispatchers.IO, { 1_000L }).get(lookup.sourceUrl)?.notice("PINKY UP"))
        assertNull(FoundUpload(original).notice("PINKY UP"))
    }

    @Test
    fun `an app update searches again`() = runBlocking {
        val file = folder.newFile()
        repository(hidesExplicit, file).playableTrack(lookup).getOrThrow()
        repository(hidesExplicit, file, validSinceMs = file.lastModified() + 1_000L).playableTrack(lookup).getOrThrow()
        assertEquals(2, searches)
    }

    @Test
    fun `a listed AI artist stays blocked and says so`() = runBlocking {
        val repository = repository(AiMusicFilter(listOf(AiArtist("Velvet Machine", null))), folder.newFile())
        val result = repository.prefetchToSpec(lookup.copy(artist = "Velvet Machine")) as com.tanos.inami.common.InamiResult.Error
        assertTrue("${result.throwable}", result.throwable is AiMusicBlockedException)
        assertNull(repository.playableTrack(lookup.copy(artist = "Velvet Machine")).getOrNull())
    }
}

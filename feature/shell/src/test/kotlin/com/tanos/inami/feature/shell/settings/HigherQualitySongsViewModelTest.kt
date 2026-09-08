package com.tanos.inami.feature.shell.settings

import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.feature.shell.MainDispatcherRule
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.Song
import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekSearchItem
import dagger.Lazy
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HigherQualitySongsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `quality scan flags lossy files and ignores lossless files`() {
        assertTrue(song(1, "content://music/song.mp3", "audio/mpeg", 320_000).needsHigherQualityDownload())
        assertFalse(song(2, "content://music/song.flac", "audio/flac", 900_000).needsHigherQualityDownload())
    }

    @Test
    fun `upgrade selection accepts only a lossless ranked match`() {
        val original = song(1, "content://music/song.mp3", "audio/mpeg", 320_000)
        val mp3 = soulseekItem("Artist - Title.mp3")
        val flac = soulseekItem("Artist - Title.flac")

        assertNull(selectSoulseekUpgrade(original, SoulseekRanked("query", listOf(mp3), mp3)))
        assertEquals(flac, selectSoulseekUpgrade(original, SoulseekRanked("query", listOf(flac), flac)))
    }

    @Test
    fun `successful resolve enriches replacement before recycling original`() = runTest {
        val original = song(1, "content://music/original.mp3", "audio/mpeg", 320_000)
        val replacement = song(2, "content://downloads/replacement.flac", "audio/flac", 900_000)
        val songs = MutableStateFlow(listOf(original))
        val soulseek = mockk<SoulseekRepository> {
            every { savedUsername() } returns "listener"
            coEvery { rankMatches(any(), any(), true) } returns rankedFlac()
            coEvery { download(any(), any()) } coAnswers {
                songs.value = listOf(original, replacement)
                SoulseekDownloadResult(
                    ok = true,
                    localFile = replacement.sourceUri,
                    receivedBytes = 10_000_000,
                    message = null,
                )
            }
        }
        val metadata = mockk<MetadataRepository>(relaxed = true) {
            coEvery { enrich(any(), any(), any(), any(), any(), any(), any()) } returns
                (mockk<com.tanos.inami.data.metadata.MetadataResult>(relaxed = true) to
                    emptyList<com.tanos.inami.data.metadata.MetadataDiff>())
        }
        val recycling = mockk<RecyclingBinRepository>(relaxed = true)
        val viewModel = viewModel(
            songs = songs,
            soulseek = soulseek,
            metadata = metadata,
            recycling = recycling,
            replacement = replacement,
        )

        viewModel.scan()
        withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(2_000) { viewModel.state.first { it.hasScanned } }
        }
        viewModel.resolveSongs()
        val complete = withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(2_000) {
                viewModel.state.first { it.replacements.singleOrNull()?.id == replacement.id }
            }
        }

        assertTrue(complete.candidates.isEmpty())
        coVerify(exactly = 1) {
            metadata.enrich(
                songId = replacement.id,
                input = match { it.title == original.title && it.artist == original.artist },
                batchCompleted = 0,
                batchTotal = 1,
                options = setOf(MetadataEnricherOption.TAGS_MUSICBRAINZ),
                customProviderCategories = null,
                onProgress = any(),
            )
        }
        coVerify(exactly = 1) { recycling.recycle(listOf(original.id)) }
    }

    @Test
    fun `missing Soulseek match is reported and removed`() = runTest {
        val original = song(1, "content://music/original.mp3", "audio/mpeg", 320_000)
        val songs = MutableStateFlow(listOf(original))
        val soulseek = mockk<SoulseekRepository> {
            every { savedUsername() } returns "listener"
            coEvery { rankMatches(any(), any(), true) } returns SoulseekRanked("query", emptyList(), null)
        }
        val recycling = mockk<RecyclingBinRepository>(relaxed = true)
        val viewModel = viewModel(
            songs = songs,
            soulseek = soulseek,
            recycling = recycling,
        )

        viewModel.scan()
        withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(2_000) { viewModel.state.first { it.hasScanned } }
        }
        viewModel.resolveSongs()
        val complete = withContext(Dispatchers.Default.limitedParallelism(1)) {
            withTimeout(2_000) {
                viewModel.state.first { it.hasScanned && !it.isResolving && it.candidates.isEmpty() }
            }
        }

        assertEquals("Song not found on Soulseek", complete.message)
        coVerify(exactly = 0) { soulseek.download(any(), any()) }
        coVerify(exactly = 0) { recycling.recycle(any()) }
    }

    private fun viewModel(
        songs: MutableStateFlow<List<Song>>,
        soulseek: SoulseekRepository,
        metadata: MetadataRepository = mockk(relaxed = true),
        recycling: RecyclingBinRepository = mockk(relaxed = true),
        replacement: Song? = null,
    ): HigherQualitySongsViewModel {
        val music = mockk<MusicRepository> {
            every { observeSongs(any<com.tanos.inami.model.SortOrder>()) } returns songs
            if (replacement != null) {
                every { observeSong(replacement.id) } returns flowOf(replacement)
            }
        }
        val settings = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(
                AppSettings(
                    soulseekSearchEnabled = true,
                    downloadTreeUri = "content://downloads",
                    metadataEnricherOptions = setOf(MetadataEnricherOption.TAGS_MUSICBRAINZ),
                ),
            )
        }
        return HigherQualitySongsViewModel(
            musicRepository = music,
            settingsRepository = settings,
            metadataRepository = metadata,
            recyclingBinRepository = recycling,
            soulseekRepository = object : Lazy<SoulseekRepository> {
                override fun get(): SoulseekRepository = soulseek
            },
        )
    }

    private fun song(
        id: Long,
        sourceUri: String,
        mimeType: String,
        bitrate: Int,
    ) = Song(
        id = id,
        title = "Title",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000,
        sourceUri = sourceUri,
        mimeType = mimeType,
        bitrate = bitrate,
    )

    private fun rankedFlac(): SoulseekRanked {
        val item = soulseekItem("Artist - Title.flac")
        return SoulseekRanked("Artist Title", listOf(item), item)
    }

    private fun soulseekItem(fileName: String) = SoulseekSearchItem(
        username = "peer",
        fileName = fileName,
        sizeBytes = 10_000_000,
        bitrateKbps = 900,
        durationSeconds = 180,
        freeUploadSlot = true,
    )
}

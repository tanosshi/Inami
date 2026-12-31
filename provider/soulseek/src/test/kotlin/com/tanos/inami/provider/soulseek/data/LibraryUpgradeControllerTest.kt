package com.tanos.inami.provider.soulseek.data

import android.util.Log
import com.tanos.inami.data.metadata.MetadataDiff
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.Song
import com.tanos.inami.model.SortOrder
import com.tanos.inami.model.SoulseekAccess
import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SoulseekStanding
import dagger.Lazy
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.LibraryUpgradeBlocker
import com.tanos.inami.data.LibraryUpgradeStatus
import com.tanos.inami.data.LibraryUpgradeSummary
import com.tanos.inami.data.audioFormatLabel
import com.tanos.inami.data.needsLosslessUpgrade
import com.tanos.inami.data.SongLinks

class LibraryUpgradeControllerTest {

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>(), any()) } returns 0
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    @Test
    fun `lossy files need an upgrade and lossless files do not`() {
        assertTrue(song(1, "content://media/external/audio/media/1", "audio/mpeg", 320_000).needsLosslessUpgrade())
        assertFalse(song(2, "content://tree/primary%3AMusic%2Fsong.flac", null, null).needsLosslessUpgrade())
        assertFalse(song(3, "content://media/external/audio/media/3", "audio/x-wav", null).needsLosslessUpgrade())
        assertEquals("MP3 · 320 kbps", song(4, "file:///music/a.mp3", "audio/mpeg", 320_000).audioFormatLabel())
    }

    @Test
    fun `candidates keep lossless peers with a matching length, one per user, at most three`() {
        val original = song(1, "file:///a.mp3", "audio/mpeg", 320_000)
        val ranked = SoulseekRanked(
            query = "Artist Title",
            items = emptyList(),
            best = null,
            alternates = listOf(
                peer("a", "Title.mp3"),
                peer("b", "Title.flac", durationSeconds = 240),
                peer("c", "Title.flac"),
                peer("c", "Title (2).flac"),
                peer("d", "Title.flac"),
                peer("e", "Title.flac"),
                peer("f", "Title.flac"),
            ),
        )

        assertEquals(listOf("c", "d", "e"), losslessUpgradeCandidates(original, ranked).map { it.username })
    }

    @Test
    fun `upgrade enriches the replacement before recycling the original`() = runTest {
        val fixture = Fixture(this)
        fixture.download { _, _ -> fixture.indexReplacement() }

        fixture.controller.scan()
        advanceUntilIdle()
        fixture.controller.start()
        advanceUntilIdle()

        val state = fixture.controller.state.value
        val status = state.items.single().status as LibraryUpgradeStatus.Upgraded
        assertEquals(fixture.replacement.id, status.replacement.id)
        assertTrue(status.originalRecycled)
        assertTrue(state.selectedIds.isEmpty())
        assertEquals(LibraryUpgradeSummary(upgraded = 1, notFound = 0, failed = 0, cancelled = false), state.lastRun)
        coVerifyOrder {
            fixture.metadata.enrich(fixture.replacement.id, any(), any(), any(), any(), any())
            fixture.links.move(fixture.original.id, fixture.replacement.id)
            fixture.recycling.recycle(listOf(fixture.original.id))
        }
    }

    @Test
    fun `a failing peer falls back to the next one`() = runTest {
        val fixture = Fixture(this)
        fixture.ranked = SoulseekRanked("q", emptyList(), null, listOf(peer("slow", "Title.flac"), peer("fast", "Title.flac")))
        fixture.download { item, _ ->
            if (item.username == "slow") SoulseekDownloadResult(ok = false, message = "Peer offline") else fixture.indexReplacement()
        }

        fixture.controller.scan()
        advanceUntilIdle()
        fixture.controller.start()
        advanceUntilIdle()

        assertTrue(fixture.controller.state.value.items.single().status is LibraryUpgradeStatus.Upgraded)
        coVerify(exactly = 2) { fixture.soulseek.download(any(), any()) }
    }

    @Test
    fun `missing match keeps the original and reports it`() = runTest {
        val fixture = Fixture(this)
        fixture.ranked = SoulseekRanked("q", emptyList(), null)

        fixture.controller.scan()
        advanceUntilIdle()
        fixture.controller.start()
        advanceUntilIdle()

        val state = fixture.controller.state.value
        assertEquals(LibraryUpgradeStatus.NotFound, state.items.single().status)
        assertEquals(1, state.lastRun?.notFound)
        coVerify(exactly = 0) { fixture.soulseek.download(any(), any()) }
        coVerify(exactly = 0) { fixture.recycling.recycle(any()) }
    }

    @Test
    fun `missing setup blocks the run before searching`() = runTest {
        val fixture = Fixture(this, AppSettings(soulseekSearchEnabled = false, downloadTreeUri = "content://downloads"))

        fixture.controller.scan()
        advanceUntilIdle()
        fixture.controller.start()
        advanceUntilIdle()

        val state = fixture.controller.state.value
        assertEquals(LibraryUpgradeBlocker.SOULSEEK_DISABLED, state.blocker)
        assertNull(state.lastRun)
        assertEquals(LibraryUpgradeStatus.Waiting, state.items.single().status)
        coVerify(exactly = 0) { fixture.soulseek.rankMatches(any(), any(), any()) }
    }

    @Test
    fun `the reason a run can't start follows sign-in, sharing and Wi-Fi`() = runTest {
        val fixture = Fixture(this)
        fixture.standing.value = SoulseekAccess.SIGNED_OUT
        assertEquals(LibraryUpgradeBlocker.SOULSEEK_SIGNED_OUT, fixture.controller.blocker.first())
        fixture.standing.value = SoulseekAccess.SHARING_OFF
        assertEquals(LibraryUpgradeBlocker.SHARING_OFF, fixture.controller.blocker.first())
        fixture.standing.value = SoulseekAccess.OPEN
        fixture.mustWait.value = true
        assertEquals(LibraryUpgradeBlocker.WAITS_FOR_WIFI, fixture.controller.blocker.first())

        fixture.controller.scan()
        advanceUntilIdle()
        fixture.controller.start()
        advanceUntilIdle()
        coVerify(exactly = 0) { fixture.soulseek.download(any(), any()) }

        fixture.mustWait.value = false
        assertNull(fixture.controller.blocker.first())
    }

    private class Fixture(
        scope: TestScope,
        settings: AppSettings = AppSettings(
            soulseekSearchEnabled = true,
            downloadTreeUri = "content://downloads",
            metadataEnricherOptions = setOf(MetadataEnricherOption.TAGS_MUSICBRAINZ),
        ),
    ) {
        val original = song(1, "content://music/original.mp3", "audio/mpeg", 320_000)
        val replacement = song(2, "content://downloads/replacement.flac", "audio/flac", 900_000)
        val songs = MutableStateFlow(listOf(original))
        val standing = MutableStateFlow(SoulseekAccess.STARTER)
        val mustWait = MutableStateFlow(false)
        var ranked = SoulseekRanked("q", emptyList(), null, listOf(peer("peer", "Artist - Title.flac")))

        val music = mockk<MusicRepository> {
            every { observeSongs(any<SortOrder>()) } returns songs
            coEvery { getSong(any()) } answers { songs.value.firstOrNull { it.id == firstArg() } }
        }
        val soulseek = mockk<SoulseekRepository> {
            coEvery { rankMatches(any(), any(), true) } answers { ranked }
        }
        val metadata = mockk<MetadataRepository> {
            coEvery { enrich(any(), any(), any(), any(), any(), any()) } returns
                (mockk<MetadataResult>(relaxed = true) to emptyList<MetadataDiff>())
        }
        val links = mockk<SongLinks> { coEvery { move(any(), any()) } returns 0 }
        val recycling = mockk<RecyclingBinRepository> {
            coEvery { recycle(any()) } returns true
        }
        private val settingsRepository = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(settings)
        }

        val controller = LibraryUpgradeControllerImpl(
            music = music,
            settings = settingsRepository,
            library = mockk(relaxed = true),
            metadata = Lazy { metadata },
            recyclingBin = recycling,
            songLinks = links,
            soulseek = Lazy { soulseek },
            downloadFolder = mockk {
                coEvery { check() } returns null
                every { problem } returns MutableStateFlow(null)
            },
            standing = mockk { every { standing } returns this@Fixture.standing.map { SoulseekStanding(it) } },
            networkGate = mockk {
                every { mustWait } returns this@Fixture.mustWait
                coEvery { mustWaitNow() } answers { this@Fixture.mustWait.value }
            },
            appScope = scope,
        )

        fun download(block: (SoulseekSearchItem, String?) -> SoulseekDownloadResult) {
            coEvery { soulseek.download(any(), any()) } answers { block(firstArg(), secondArg()) }
        }

        fun indexReplacement(): SoulseekDownloadResult {
            songs.value = songs.value + replacement
            return SoulseekDownloadResult(ok = true, localFile = replacement.sourceUri)
        }
    }

    private companion object {
        fun song(id: Long, sourceUri: String, mimeType: String?, bitrate: Int?) = Song(
            id = id,
            title = "Title",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000,
            sourceUri = sourceUri,
            mimeType = mimeType,
            bitrate = bitrate,
        )

        fun peer(username: String, fileName: String, durationSeconds: Int = 180) = SoulseekSearchItem(
            username = username,
            fileName = fileName,
            sizeBytes = 10_000_000,
            durationSeconds = durationSeconds,
        )
    }
}

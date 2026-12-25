package com.tanos.inami.feature.shell.setup

import com.tanos.inami.data.AvailablePlugin
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.PluginCatalog
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.model.PluginRepositorySource
import com.tanos.inami.data.RepositoryState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.health.SourceChoice
import com.tanos.inami.data.health.SourceSetup
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.PluginIndexEntry
import com.tanos.inami.model.PluginType
import com.tanos.inami.model.SourceKind
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupFillInsTest {
    private val current = MutableStateFlow(AppSettings(metadataEnricherOptions = emptySet(), lyricsSource = LyricsSource.LOCAL_ONLY))
    private val settings = mockk<SettingsRepository>(relaxed = true) {
        every { observeSettings() } returns current
        coEvery { setMetadataSources(any(), any()) } answers {
            val options = firstArg<Set<MetadataEnricherOption>>()
            current.update { it.copy(metadataEnricherOptions = if (secondArg()) it.metadataEnricherOptions + options else it.metadataEnricherOptions - options) }
        }
        coEvery { setLyricsSource(any()) } answers { current.update { it.copy(lyricsSource = firstArg()) } }
    }
    private val metadata = mockk<MetadataRepository>(relaxed = true)
    private val entries = listOf(entry("deezer", "Covers", "Artist photos"), entry("lrclib", "Lyrics"))
    private val plugins = mockk<PluginRepository>(relaxed = true) {
        every { catalog } returns MutableStateFlow(
            PluginCatalog(listOf(RepositoryState(SOURCE, plugins = entries.map { AvailablePlugin(SOURCE, it, installed = null, compatible = true) }))),
        )
    }
    private var installing: CompletableDeferred<Unit>? = null
    private var installs = true
    private val sources = mockk<SourceSetup> {
        coEvery { choices(any()) } returns Result.success(emptyList())
        coEvery { choices(SourceKind.SONG_INFO) } returns Result.success(listOf(choice("deezer")))
        coEvery { choices(SourceKind.LYRICS) } returns Result.success(listOf(choice("lrclib")))
        coEvery { enable(any(), any()) } coAnswers {
            installing?.await()
            if (installs) {
                val new = secondArg<List<SourceChoice>>().flatMap { if (it.id == "deezer") DEEZER else setOf(MetadataEnricherOption.LYRICS_LRCLIB) }
                current.update { it.copy(metadataEnricherOptions = it.metadataEnricherOptions + new) }
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException())
            }
        }
    }

    private fun CoroutineScope.fillIns() = SetupFillIns(plugins, sources, settings, { metadata }, this).also { it.load() }

    @Test
    fun `a kind nobody offers has no tile`() = runTest(UnconfinedTestDispatcher()) {
        val fillIns = backgroundScope.fillIns()
        assertEquals(setOf(FillIn.COVERS, FillIn.ARTIST_PHOTOS, FillIn.LYRICS), fillIns.ui.value.offers.keys)
        assertEquals(listOf(FillIn.COVERS, FillIn.ARTIST_PHOTOS), shownFillIns(fillIns.ui.value.offers.keys, lyricsHavePage = true))
    }

    @Test
    fun `picking covers leaves the source's artist photos off`() = runTest(UnconfinedTestDispatcher()) {
        val fillIns = backgroundScope.fillIns()
        fillIns.toggle(FillIn.COVERS, on = true)
        assertEquals(setOf(MetadataEnricherOption.COVERS_DEEZER), current.value.metadataEnricherOptions)
        assertTrue(fillIns.ui.value.adding.isEmpty())
    }

    @Test
    fun `picked lyrics are looked for online and leaving the page starts it`() = runTest(UnconfinedTestDispatcher()) {
        val fillIns = backgroundScope.fillIns()
        fillIns.toggle(FillIn.LYRICS, on = true)
        assertEquals(LyricsSource.PREFER_ONLINE, current.value.lyricsSource)
        fillIns.finish()
        coVerify(exactly = 1) { settings.setAutoEnrichEnabled(true) }
        coVerify(exactly = 1) { metadata.enrichNewSongs() }
    }

    @Test
    fun `leaving without a tap changes nothing`() = runTest(UnconfinedTestDispatcher()) {
        backgroundScope.fillIns().finish()
        coVerify(exactly = 0) { settings.setAutoEnrichEnabled(any()) }
    }

    @Test
    fun `switching off while the source is still added ends off`() = runTest(UnconfinedTestDispatcher()) {
        installing = CompletableDeferred()
        val fillIns = backgroundScope.fillIns()
        fillIns.toggle(FillIn.COVERS, on = true)
        assertEquals(setOf(FillIn.COVERS), fillIns.ui.value.adding)
        fillIns.toggle(FillIn.COVERS, on = false)
        installing?.complete(Unit)
        assertTrue(fillIns.ui.value.adding.isEmpty())
        assertFalse(FillIn.COVERS.isOn(current.value))
    }

    @Test
    fun `a source that can't be added says so on its tile`() = runTest(UnconfinedTestDispatcher()) {
        installs = false
        val fillIns = backgroundScope.fillIns()
        fillIns.toggle(FillIn.COVERS, on = true)
        assertEquals(setOf(FillIn.COVERS), fillIns.ui.value.failed)
        installs = true
        fillIns.toggle(FillIn.COVERS, on = true)
        assertTrue(fillIns.ui.value.failed.isEmpty())
        assertTrue(FillIn.COVERS.isOn(current.value))
    }

    private fun entry(id: String, vararg tags: String) =
        PluginIndexEntry(id = id, type = PluginType.SOURCE, name = id, version = 1, path = "$id.json", sha256 = "", tags = tags.toList())

    private fun choice(id: String) = mockk<SourceChoice> {
        every { this@mockk.id } returns id
        every { recommended } returns true
        every { name } returns id
    }

    private companion object {
        val SOURCE = PluginRepositorySource("https://example.org", "Inami")
        val DEEZER = setOf(MetadataEnricherOption.COVERS_DEEZER, MetadataEnricherOption.ARTIST_IMAGES_DEEZER)
    }
}

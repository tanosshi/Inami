package com.tanos.inami.data.health

import com.tanos.inami.data.AvailablePlugin
import com.tanos.inami.data.PluginCatalog
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.data.RepositoryState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.UserMessages
import com.tanos.inami.model.InstalledPlugin
import com.tanos.inami.model.InstalledSources
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.PluginIndexEntry
import com.tanos.inami.model.PluginRepositorySource
import com.tanos.inami.model.PluginType
import com.tanos.inami.model.SourceKind
import com.tanos.inami.model.SourcePluginDefinition
import com.tanos.inami.network.http.ConnectivityMonitor
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SourceSetupTest {
    private val source = PluginRepositorySource("https://example.org/repo", "Repo")
    private val catalog = MutableStateFlow(PluginCatalog())
    private val online = MutableStateFlow(true)
    private val messages = UserMessages()
    private val settings = mockk<SettingsRepository>(relaxed = true)
    private val plugins = mockk<PluginRepository>(relaxed = true) { every { catalog } returns this@SourceSetupTest.catalog }

    private fun TestScope.setup() = SourceSetup(
        plugins = plugins,
        settings = settings,
        messages = messages,
        connectivity = mockk<ConnectivityMonitor> { every { isConnected } returns online },
        scope = backgroundScope,
    )

    private fun list(vararg entries: Pair<String, List<String>>) {
        catalog.value = PluginCatalog(
            repositories = listOf(
                RepositoryState(
                    source = source,
                    plugins = entries.map { (id, tags) ->
                        AvailablePlugin(
                            repository = source,
                            entry = PluginIndexEntry(
                                id = id, type = PluginType.SOURCE, name = id, version = 1, sha256 = "", path = "$id.json",
                                hosts = listOf("$id.example"), tags = tags,
                            ),
                            installed = null,
                            compatible = true,
                        )
                    },
                ),
            ),
        )
    }

    private fun installs(id: String, vararg options: MetadataEnricherOption) {
        coEvery { plugins.install(match { it.entry.id == id }) } returns Result.success(
            InstalledPlugin(
                repositoryUrl = source.url, id = id, type = PluginType.SOURCE, name = id, version = 1,
                hosts = emptyList(), sha256 = "", targetId = id,
                source = SourcePluginDefinition(id, id, options.toList()),
            ),
        )
    }

    @Test
    fun `only sources of the asked kind are offered, the recommended ones first`() = runTest(UnconfinedTestDispatcher()) {
        list("netease" to emptyList(), "lrclib" to emptyList(), "musicbrainz" to listOf("Tags"))
        val choices = setup().choices(SourceKind.LYRICS).getOrThrow()
        assertEquals(listOf("lrclib", "netease"), choices.map { it.id })
        assertEquals(listOf(true, false), choices.map { it.recommended })
    }

    @Test
    fun `picking comments installs the source, leaves its other options and YouTube streaming alone`() =
        runTest(UnconfinedTestDispatcher()) {
            list("youtube-music-comments" to listOf("Comments"))
            installs("youtube-music-comments", MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC, MetadataEnricherOption.LYRICS_LRCLIB)
            val setup = setup()
            assertTrue(setup.enable(SourceKind.COMMENTS, setup.choices(SourceKind.COMMENTS).getOrThrow()).isSuccess)
            coVerify { settings.enableSources(InstalledSources(options = setOf(MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC))) }
            coVerify(exactly = 0) { settings.setStreamingEnabled(any()) }
        }

    @Test
    fun `one source that fails doesn't lose the other`() = runTest(UnconfinedTestDispatcher()) {
        list("lrclib" to emptyList(), "netease" to emptyList())
        installs("lrclib", MetadataEnricherOption.LYRICS_LRCLIB)
        coEvery { plugins.install(match { it.entry.id == "netease" }) } returns Result.failure(IOException("timeout"))
        val setup = setup()
        assertTrue(setup.enable(SourceKind.LYRICS, setup.choices(SourceKind.LYRICS).getOrThrow()).isSuccess)
        assertEquals("Couldn't add netease", messages.flow.first())
    }

    @Test
    fun `nothing is switched on when no source could be added`() = runTest(UnconfinedTestDispatcher()) {
        list("lrclib" to emptyList())
        coEvery { plugins.install(any()) } returns Result.failure(IOException("No connection"))
        val setup = setup()
        val result = setup.enable(SourceKind.LYRICS, setup.choices(SourceKind.LYRICS).getOrThrow())
        assertEquals("No connection", result.exceptionOrNull()?.message)
        coVerify(exactly = 0) { settings.enableSources(any()) }
    }

    @Test
    fun `sources picked offline are added when the connection is back`() = runTest(UnconfinedTestDispatcher()) {
        online.value = false
        list("lrclib" to emptyList())
        installs("lrclib", MetadataEnricherOption.LYRICS_LRCLIB)
        val setup = setup()
        setup.enableWhenOnline(SourceKind.LYRICS, setup.choices(SourceKind.LYRICS).getOrThrow())
        coVerify(exactly = 0) { plugins.install(any()) }
        online.value = true
        coVerify(exactly = 1) { plugins.install(any()) }
        assertEquals("Added lrclib", messages.flow.first())
    }
}

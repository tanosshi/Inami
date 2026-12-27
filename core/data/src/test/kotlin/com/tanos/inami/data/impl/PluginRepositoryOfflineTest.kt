package com.tanos.inami.data.impl

import android.app.Application
import com.tanos.inami.data.PluginPolicy
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.sources.MetadataExtensions
import com.tanos.inami.data.plugins.BundledPlugins
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.InstalledSources
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.PluginRepositorySource
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.network.http.ConnectivityMonitor
import com.tanos.inami.network.http.NetworkAccessPolicy
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The server never answers in these tests. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PluginRepositoryOfflineTest {
    private val policy = PluginPolicy(PluginRepositorySource("https://example.org/repo", "Inami"), customRepositories = false)
    private val current = MutableStateFlow(AppSettings())
    private val settings = mockk<SettingsRepository>(relaxed = true) {
        every { observeSettings() } returns current
        coEvery { applyInstalledSources(any(), any()) } answers { current.value = current.value.copy(installedSources = firstArg<InstalledSources>()) }
    }
    private val broken = OkHttpClient.Builder().addInterceptor { throw IOException("example.org is cooling down") }.build()

    @Before
    fun clean() {
        File(RuntimeEnvironment.getApplication().filesDir, "plugins").deleteRecursively()
    }

    private fun TestScope.repository(policy: PluginPolicy = this@PluginRepositoryOfflineTest.policy) = PluginRepositoryImpl(
        context = RuntimeEnvironment.getApplication(),
        okHttpClient = broken,
        settingsRepository = settings,
        policy = policy,
        extensions = mockk<MetadataExtensions> {
            every { availableOptions } returns MetadataEnricherOption.entries.toSet()
            every { availableTranslations } returns TranslationProvider.entries.toSet()
        },
        bundled = BundledPlugins { path -> File("src/main/assets/plugins", path).inputStream() },
        connectivity = mockk<ConnectivityMonitor> { every { isConnected } returns MutableStateFlow(true) },
        networkAccess = NetworkAccessPolicy(),
        ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        scope = backgroundScope,
    )

    @Test
    fun `the list is there before and after the server fails`() = runTest(UnconfinedTestDispatcher()) {
        val repository = repository()
        repository.loadInstalled()
        val before = repository.catalog.value.repositories.single()
        assertTrue(before.plugins.isNotEmpty())
        assertFalse(before.fromApp)

        repository.refresh()
        val after = repository.catalog.value.repositories.single()
        assertEquals(before.plugins, after.plugins)
        assertTrue(after.fromApp)
        assertFalse(after.loading)
        assertEquals("The source list isn't answering right now.", after.error)
    }

    @Test
    fun `a source that comes with Inami installs, survives a restart and can go again`() = runTest(UnconfinedTestDispatcher()) {
        val first = repository()
        first.loadInstalled()
        val lyrics = first.catalog.value.repositories.single().plugins.first { it.entry.id == "lrclib" }
        assertTrue(lyrics.inApp)
        val installed = first.install(lyrics).getOrThrow()
        coVerify { settings.applyInstalledSources(match { it.options.isNotEmpty() }, any()) }

        val second = repository()
        second.loadInstalled()
        assertEquals(listOf("lrclib"), second.catalog.value.installed.map { it.id })
        second.uninstall(installed)
        assertTrue(second.catalog.value.installed.isEmpty())
        assertTrue(second.catalog.value.repositories.single().plugins.any { it.entry.id == "lrclib" })
    }

    @Test
    fun `sources follow the default repository to its new address`() = runTest(UnconfinedTestDispatcher()) {
        val old = policy.copy(customRepositories = true)
        val moved = old.copy(
            defaultRepository = PluginRepositorySource("https://example.com/repo", "Inami"),
            formerDefaultUrls = setOf(old.defaultRepository.url),
        )
        val before = repository(old)
        before.loadInstalled()
        before.install(before.catalog.value.repositories.single().plugins.first { it.entry.id == "lrclib" }).getOrThrow()

        repeat(2) {
            val after = repository(moved)
            after.loadInstalled()
            val source = after.catalog.value.repositories.single()
            assertEquals(moved.defaultRepository, source.source)
            assertEquals(listOf("https://example.com/repo"), after.catalog.value.installed.map { it.repositoryUrl })
            assertTrue(source.plugins.single { it.entry.id == "lrclib" }.installed != null)
        }

        repository(moved).apply { loadInstalled(); removeRepository(moved.defaultRepository) }
        val removed = repository(moved)
        removed.loadInstalled()
        assertTrue(removed.catalog.value.repositories.isEmpty())
    }

    @Test
    fun `an install that was cut off leaves no source switched on`() = runTest(UnconfinedTestDispatcher()) {
        val first = repository()
        first.loadInstalled()
        first.install(first.catalog.value.repositories.single().plugins.first { it.entry.id == "lrclib" }).getOrThrow()
        current.value = current.value.copy(installedSources = InstalledSources(options = MetadataEnricherOption.entries.toSet()))
        repository().loadInstalled()
        assertTrue(current.value.installedSources.options.size < MetadataEnricherOption.entries.size)
    }
}

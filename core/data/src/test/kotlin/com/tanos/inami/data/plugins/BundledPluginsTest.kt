package com.tanos.inami.data.plugins

import com.tanos.inami.common.InamiConstants
import com.tanos.inami.model.PluginIndexEntry
import com.tanos.inami.model.PluginRepositoryIndex
import com.tanos.inami.model.PluginType
import com.tanos.inami.model.SourcePluginDefinition
import com.tanos.inami.model.ThemePluginDefinition
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BundledPluginsTest {
    private val assets = File("src/main/assets/plugins")
    private val bundled = BundledPlugins { path -> File(assets, path).inputStream() }

    /** Fails when the copy is stale or damaged; `tools/bundle_plugins.py` makes a new one. */
    @Test
    fun `every plugin that comes with Inami can be installed`() {
        val listed = Json { ignoreUnknownKeys = true }.decodeFromString<PluginRepositoryIndex>(File(assets, "index.json").readText()).plugins
        assertTrue(listed.isNotEmpty())
        listed.forEach { entry ->
            val file = requireNotNull(bundled.file(entry.sha256)) { "${entry.id} doesn't match its checksum" }.decodeToString()
            assertTrue(entry.id, entry.minAppVersion <= InamiConstants.APP_VERSION_CODE)
            when (entry.type) {
                PluginType.SOURCE -> {
                    val source = Json.decodeFromString<SourcePluginDefinition>(file)
                    assertEquals(entry.id, source.id)
                    assertTrue(entry.id, entry.hosts.isNotEmpty())
                }
                PluginType.THEME -> assertNull(entry.id, PluginValidation.checkTheme(Json.decodeFromString<ThemePluginDefinition>(file), entry))
                PluginType.METADATA -> error("${entry.id}: only sources and themes come with Inami")
            }
        }
        val files = assets.walk().filter { it.isFile && it.name != "index.json" }.map { it.relativeTo(assets).invariantSeparatorsPath }.toSet()
        assertEquals(listed.map { it.path }.toSet(), files)
    }

    @Test
    fun `there is something for lyrics, covers, tags, photos and translations`() {
        val ids = bundled.entries.map { it.id }
        listOf("lrclib", "cover-art-archive", "musicbrainz", "wikimedia", "mymemory").forEach { assertTrue(it, it in ids) }
    }

    @Test
    fun `without the server the list is what comes with Inami`() {
        assertEquals(bundled.entries, bundled.mergedWith(null, appVersion = 2))
    }

    @Test
    fun `the server's newer version wins and nothing is listed twice`() {
        val own = bundled.entries.first()
        val newer = own.copy(version = own.version + 1, sha256 = "x")
        val extra = own.copy(id = "only-online")
        val merged = bundled.mergedWith(listOf(newer, extra, newer), appVersion = InamiConstants.APP_VERSION_CODE)
        assertEquals(merged.map { it.id }.distinct(), merged.map { it.id })
        assertSame(newer, merged.first { it.id == own.id })
        assertTrue(merged.any { it.id == "only-online" })
        assertTrue(merged.map { it.id }.containsAll(bundled.entries.map { it.id }))
    }

    @Test
    fun `a version this Inami can't use doesn't replace the one it can`() {
        val own = bundled.entries.first()
        val tooNew = own.copy(version = own.version + 1, minAppVersion = InamiConstants.APP_VERSION_CODE + 1)
        assertSame(own, bundled.mergedWith(listOf(tooNew), InamiConstants.APP_VERSION_CODE).first { it.id == own.id })
    }

    @Test
    fun `an older copy only stands in when it contacts nothing the person hasn't seen`() {
        val own = bundled.entries.first { it.hosts.isNotEmpty() }
        val newer: PluginIndexEntry = own.copy(version = own.version + 1, sha256 = "x")
        assertNotNull(bundled.standIn(newer, installed = false))
        assertNull(bundled.standIn(newer, installed = true))
        assertNull(bundled.standIn(newer.copy(hosts = listOf("other.example")), installed = false))
        assertNull(bundled.standIn(newer.copy(id = "unknown"), installed = false))
    }

    @Test
    fun `what goes wrong is told without server names or codes`() {
        val causes = listOf(
            UnknownHostException("Unable to resolve host \"tanosshi.github.io\""),
            IOException("CLEARTEXT communication to tanos.is-a.dev not permitted by network security policy"),
            IOException("tanosshi.github.io is cooling down"),
            UnexpectedAnswer(503),
        )
        causes.forEach { cause ->
            val shown = PluginProblems.explain(cause, PluginProblems.Asked.SOURCE_LIST, offlineMode = false, connected = true)
            assertEquals("The source list isn't answering right now.", shown.message)
            assertSame(cause, shown.cause)
            assertFalse(shown.message.orEmpty().contains("tanos"))
        }
        assertEquals("You're offline.", PluginProblems.explain(causes[0], PluginProblems.Asked.SOURCE_LIST, false, connected = false).message)
        assertEquals("Inami is in offline mode.", PluginProblems.explain(causes[0], PluginProblems.Asked.SOURCE_LIST, true, connected = false).message)
        assertEquals("There's no plugin list at that address.", PluginProblems.explain(UnexpectedAnswer(404), PluginProblems.Asked.NEW_REPOSITORY, false, true).message)
    }
}

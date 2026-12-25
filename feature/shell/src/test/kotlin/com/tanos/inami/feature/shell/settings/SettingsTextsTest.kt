package com.tanos.inami.feature.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Texts that send people to a settings page have to use the names those pages show. */
class SettingsTextsTest {
    private val sources: List<Pair<String, String>> by lazy {
        listOf("app", "core", "feature", "provider")
            .flatMap { File("../../$it").walkTopDown().onEnter { dir -> dir.name != "build" && dir.name != "test" && dir.name != "androidTest" } }
            .filter { it.isFile && it.extension == "kt" }
            .map { it.name to it.readText() }
    }

    private val texts: List<Pair<String, String>> by lazy {
        sources.flatMap { (file, code) -> STRING.findAll(code).map { file to it.groupValues[1] } }
    }

    @Test
    fun `every path starts at a page and ends at a page or row`() {
        assertTrue("no sources found", sources.size > 500)
        val pages = SettingsCategory.entries.map { it.title }
        val rows = settingsSearchEntries.map { it.title } + "Advanced"
        val wrong = texts.flatMap { (file, text) ->
            PATH.findAll(text).mapNotNull { match ->
                val page = pages.firstOrNull { match.groupValues[1].startsWith(it) }
                val rest = page?.let { match.groupValues[1].removePrefix(it) }
                val target = rest?.takeIf { it.startsWith(" › ") }?.removePrefix(" › ")
                "$file: $text".takeIf { page == null || target != null && (pages + rows).none(target::startsWith) }
            }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun `no text uses another separator or an old page name`() {
        // The page list itself keeps old names, so that saved shortcuts still open.
        val wrong = texts.filter { (file, text) ->
            file != "SettingsCategory.kt" && (OLD_PATH.containsMatchIn(text) || OLD_NAMES.any { it in text })
        }
        assertEquals(emptyList<Pair<String, String>>(), wrong)
    }

    @Test
    fun `every search result opens at a row or heading that is there`() {
        val notPages = setOf("SettingsSearchIndex.kt", "SettingsSearchRows.kt", "SettingsSearchAliases.kt", "SettingsIcons.kt", "ExploreFeatures.kt")
        val shown = texts.filter { (file, _) -> file !in notPages }.mapTo(HashSet()) { it.second }
        // They start with what the result names.
        val ownScreens = setOf(SettingsCategory.EXPLORE, SettingsCategory.WIDGETS, SettingsCategory.DEVICE_CAPABILITIES)
        val missing = settingsSearchEntries.filter {
            it.category !in ownScreens && it.target !in shown
        }
        assertEquals(emptyList<String>(), missing.map { "${it.category}: ${it.target}" })
    }

    private companion object {
        val STRING = Regex("\"((?:[^\"\\\\\\n]|\\\\.)*)\"")
        val PATH = Regex("Settings › (.+)")
        val OLD_PATH = Regex("Settings(?: >|,| →) [A-Z]")
        val OLD_NAMES = listOf("Customize enricher", "Networking settings", "Profile, Sharing", "engine in Providers", "Auto-enrich metadata", "Info sources", "Lyrics providers", "Music sources", "Backup & sync")
    }
}

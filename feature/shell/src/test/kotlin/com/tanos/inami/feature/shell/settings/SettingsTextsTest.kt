package com.tanos.inami.feature.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Texts that send people to a settings page have to use the names those pages show. */
class SettingsTextsTest {
    private val files: List<File> by lazy {
        listOf("app", "core", "feature", "provider")
            .flatMap { File("../../$it").walkTopDown().onEnter { dir -> dir.name != "build" && dir.name != "test" && dir.name != "androidTest" } }
            .filter { it.isFile }
    }

    private val sources: List<Pair<String, String>> by lazy {
        files.filter { it.extension == "kt" }.map { it.name to it.readText() }
    }

    /** What the code says itself, and what it takes from the string resources. */
    private val texts: List<Pair<String, String>> by lazy {
        val resources = files.filter { it.extension == "xml" && it.parentFile.name == "values" }
        sources.flatMap { (file, code) -> STRING.findAll(code).map { file to it.groupValues[1] } } +
            resources.flatMap { file -> RESOURCE.findAll(file.readText()).map { file.name to it.groupValues[1].fromResource() } }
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

    @Test
    fun `new texts go into the string resources`() {
        val left = files.filter { file -> file.extension == "kt" && MOVED_AREAS.any { "/feature/shell/$it/" in file.invariantSeparatorsPath } }
            .associate { file -> file.name to SHOWN_TEXT.findAll(file.readText()).count() }
            .filterValues { it > 0 }
        val count = left.values.sum()
        assertTrue(
            "$count texts are written into composables, $TEXTS_LEFT_IN_CODE are known. Put new ones into res/values. " +
                "Per file: ${left.toList().sortedByDescending { it.second }}",
            count <= TEXTS_LEFT_IN_CODE,
        )
    }

    private fun String.fromResource(): String = removeSurrounding("\"")
        .replace("&lt;", "<").replace("&amp;", "&").replace("\\'", "'").replace("\\\"", "\"")

    private companion object {
        val RESOURCE = Regex("<string [^>]*>(.*?)</string>")

        /** Folders whose pages take their texts from the resources. The rest still has them in the code. */
        val MOVED_AREAS = listOf("settings", "setup", "storage", "health", "news", "device", "headgestures")
        val SHOWN_TEXT = Regex("""(?:\bText\(|\b(?:title|subtitle|text|hint|message|actionLabel|description|placeholder) = )"[^"]*[A-Za-z]{2}[^"]*"""")

        /** Mostly named rows that settings search looks for, and messages made outside of composables. Lower it, never raise it. */
        const val TEXTS_LEFT_IN_CODE = 162
        val STRING = Regex("\"((?:[^\"\\\\\\n]|\\\\.)*)\"")
        val PATH = Regex("Settings › (.+)")
        val OLD_PATH = Regex("Settings(?: >|,| →) [A-Z]")
        val OLD_NAMES = listOf("Customize enricher", "Networking settings", "Profile, Sharing", "engine in Providers", "Auto-enrich metadata", "Info sources", "Lyrics providers", "Music sources", "Backup & sync")
    }
}

package com.tanos.inami.feature.shell.settings

import com.tanos.inami.feature.shell.settings.backup.IMPORT_TITLE
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.InstalledProviders
import com.tanos.inami.provider.ui.ProviderEnvironment
import org.junit.Assert.assertEquals
import org.junit.Test

/** Settings search in a build that has no online music. */
class LocalBuildSettingsTest {
    private val localOnly = ProviderEnvironment(
        installed = InstalledProviders(emptySet(), DistributionChannel.PLAY),
        uis = emptyList(),
    )

    private fun search(query: String) = searchSettings(query, maxResults = 50) { it.isAvailable(localOnly) }

    @Test
    fun `no result promises something the build can't do`() {
        val services = Regex("YouTube|Spotify|Soulseek|SoundCloud|yt-dlp|Invidious|comments|online (songs?|match)", RegexOption.IGNORE_CASE)
        val promises = settingsSearchEntries
            .filter { it.isAvailable(localOnly) && services.containsMatchIn("${it.title} ${it.description}") }
            .map { "${it.title}: ${it.description}" }
        assertEquals(emptyList<String>(), promises)
    }

    @Test
    fun `updates come from elsewhere, so only the notes are found`() {
        val aboutUpdates = setOf("Check for updates", "Look for updates by itself")
        listOf("check for updates", "update inami", "new version").forEach { query ->
            assertEquals(query, emptyList<String>(), search(query).map { it.title }.filter { it in aboutUpdates })
        }
        assertEquals("What's new", search("release notes").first().title)
    }

    @Test
    fun `asking for a missing service only finds what still helps`() {
        listOf("spotify", "youtube").forEach { query -> assertEquals(query, IMPORT_TITLE, search(query).first().title) }
        listOf("soulseek", "soundcloud", "newpipe").forEach { query ->
            assertEquals(query, emptyList<String>(), search(query).map { it.title })
        }
    }
}

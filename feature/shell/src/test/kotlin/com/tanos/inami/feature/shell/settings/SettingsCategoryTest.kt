package com.tanos.inami.feature.shell.settings

import com.tanos.inami.feature.shell.settings.remote.RemoteHostSettingsUiState
import com.tanos.inami.feature.shell.settings.remote.RemotePairedDeviceUi
import com.tanos.inami.feature.shell.settings.remote.RemotePairingRequestUi
import com.tanos.inami.feature.shell.settings.remote.RemoteSettingsText
import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCategoryTest {

    @Test
    fun `directory keeps all audited categories in order`() {
        assertEquals(
            listOf(
                "Explore Inami",
                "Library",
                "Song info",
                "Downloads",
                "Storage",
                "Playback",
                "Audio output",
                "Head gestures",
                "Ambience",
                "Look & feel",
                "Home & tabs",
                "Player",
                "Lyrics",
                "Widgets",
                "Accounts & sources",
                "Remote",
                "Notifications",
                "Data & offline",
                "Backup & import",
                "Help & diagnostics",
                "About",
                "Translation",
                "YouTube",
                "Spotify",
                "Soulseek",
                "Taildrive",
                "Last.fm",
                "Discord",
                "If a song won't play",
                "Playlist sync",
                "Device capabilities",
                "Plugins",
                "Adapts to you",
            ),
            SettingsCategory.entries.map(SettingsCategory::title),
        )
    }

    @Test
    fun `directory shows 20 rows at most in groups of at most six`() {
        val grouped = SettingsCategoryGroup.entries.flatMap { it.members }
        assertEquals(20, grouped.size)
        assertEquals(grouped.size, grouped.toSet().size)
        SettingsCategoryGroup.entries.forEach { group ->
            assertTrue(group.name, group.members.size <= 6)
        }
    }

    @Test
    fun `retired categories still resolve to their new home`() {
        mapOf(
            "THEME" to SettingsCategory.PERSONALIZATION,
            "PLAYLISTS" to SettingsCategory.LIBRARY,
            "RECYCLING_BIN" to SettingsCategory.STORAGE,
            "SEARCH" to SettingsCategory.PROVIDERS,
            "METADATA_PROGRESS" to SettingsCategory.METADATA,
            "LIBRARY" to SettingsCategory.LIBRARY,
            "NAVIGATION" to SettingsCategory.HOME,
            "COLLECTIONS" to SettingsCategory.HOME,
        ).forEach { (name, category) -> assertEquals(name, category, SettingsCategory.fromName(name)) }
        mapOf(
            "Theme" to SettingsCategory.PERSONALIZATION,
            "Personalization" to SettingsCategory.PERSONALIZATION,
            "External Audio" to SettingsCategory.EXTERNAL_AUDIO,
            "Playlists" to SettingsCategory.LIBRARY,
            "Recycling bin" to SettingsCategory.STORAGE,
            "Search" to SettingsCategory.PROVIDERS,
            "Providers" to SettingsCategory.PROVIDERS,
            "Networking" to SettingsCategory.NETWORKING,
            "Cross-syncing" to SettingsCategory.CROSS_SYNCING,
            "Metadata" to SettingsCategory.METADATA,
            "Enrichment progress" to SettingsCategory.METADATA,
            "Home" to SettingsCategory.HOME,
            "Navigation" to SettingsCategory.HOME,
            "Collections" to SettingsCategory.HOME,
            "Music sources" to SettingsCategory.PROVIDERS,
            "YouTube Music" to SettingsCategory.YOUTUBE_MUSIC,
            "Backup & sync" to SettingsCategory.BACKUP_SYNC,
            "Diagnostics" to SettingsCategory.DIAGNOSTICS,
        ).forEach { (title, category) -> assertEquals(title, category, SettingsCategory.fromTitle(title)) }
        assertNull(SettingsCategory.fromName("NOT_A_CATEGORY"))
    }

    @Test
    fun `renamed settings are still found by their old names`() {
        mapOf(
            "visionos client" to SettingsSearchId.VISIONOS_FALLBACK,
            "telemetry" to SettingsSearchId.TELEMETRY,
            "use fallbacks" to SettingsSearchId.USE_FALLBACKS,
            "yt-dlp update" to SettingsSearchId.STREAMING_ENGINE,
            "minimal quick filter" to SettingsSearchId.MINIMAL_QUICK_FILTER,
            "expressive vibrations" to SettingsSearchId.EXPRESSIVE_VIBRATIONS,
            "customize enricher" to SettingsSearchId.CUSTOMIZE_ENRICHER,
            "auto-enrich metadata" to SettingsSearchId.AUTO_ENRICH_METADATA,
            "only enrich online songs" to SettingsSearchId.AUTO_ENRICH_ONLINE_ONLY,
        ).forEach { (query, id) -> assertEquals(query, id, searchSettings(query).first().id) }
    }

    @Test
    fun `descriptions are short and final`() {
        SettingsCategory.entries.forEach { category ->
            assertTrue(category.description.isNotBlank())
            assertTrue(category.title, category.description.length <= 60)
            assertFalse(category.description.contains("manage settings", ignoreCase = true))
            assertFalse(category.description.contains("know what you're doing", ignoreCase = true))
        }
    }

    @Test
    fun `directory groups follow the category order`() {
        val grouped = SettingsCategoryGroup.entries.flatMap { it.members }
        val ordered = SettingsCategory.entries.filter { it in grouped }
        assertEquals(ordered, grouped)
    }

    @Test
    fun `plain language search resolves the expected destinations`() {
        val cases = mapOf(
            "make songs blend together" to SettingsCategory.PLAYBACK,
            "use less mobile data" to SettingsCategory.NETWORKING,
            "change player buttons" to SettingsCategory.PLAYER,
            "hide duplicate songs" to SettingsCategory.LIBRARY,
            "translate lyrics automatically" to SettingsCategory.TRANSLATION,
            "control my phone from my pc" to SettingsCategory.REMOTE,
            "let my computer control this phone" to SettingsCategory.REMOTE,
            "revoke a device" to SettingsCategory.REMOTE,
            "change the notification icon" to SettingsCategory.NOTIFICATIONS,
            "choose notification buttons" to SettingsCategory.NOTIFICATIONS,
            "load comments automatically" to SettingsCategory.NETWORKING,
            "offline mode" to SettingsCategory.NETWORKING,
        )

        cases.forEach { (query, category) ->
            assertEquals(query, category, searchSettings(query).first().category)
        }
    }

    @Test
    fun `remote search finds every control on both platforms`() {
        assertEquals(SettingsSearchId.REMOTE_ACCESS, searchSettings("remote access").first().id)
        assertEquals(SettingsSearchId.REMOTE_PAIRED_DEVICES, searchSettings("forget paired controller").first().id)
        assertEquals(SettingsSearchId.REMOTE_RECONNECT, searchSettings("reconnect automatically").first().id)
        mapOf(
            "play my pc's music on my phone" to SettingsSearchId.REMOTE_PLAY_HERE,
            "clear saved songs" to SettingsSearchId.REMOTE_SAVED_SONGS,
            "match certainty" to SettingsSearchId.REMOTE_ONLINE_MATCHES,
            "report plays" to SettingsSearchId.REMOTE_REPORT_PLAYS,
            "stop other devices controlling playback" to SettingsSearchId.REMOTE_SHARING,
            "simultaneous transfers" to SettingsSearchId.REMOTE_AUDIO_SHARING,
            "pair without asking" to SettingsSearchId.REMOTE_REQUIRE_APPROVAL,
        ).forEach { (query, id) -> assertEquals(query, id, searchSettings(query).first().id) }

    }

    @Test
    fun `remote settings models never carry credentials`() {
        listOf(RemoteHostSettingsUiState::class.java, RemotePairedDeviceUi::class.java, RemotePairingRequestUi::class.java,
            com.tanos.inami.remote.backend.playhere.PlayHereSettings::class.java)
            .flatMap { type -> type.declaredFields.map { "${type.simpleName}.${it.name}" } }
            .forEach { field ->
                assertFalse(field, CREDENTIAL_FIELD.containsMatchIn(field))
            }
    }

    @Test
    fun `remote settings labels and input checks`() {
        assertEquals(
            listOf("Playback only", "Library", "Library & playlists", "Full control", "Custom"),
            RemoteAccessLevel.entries.map { RemoteSettingsText.accessLevel(it) },
        )
        RemotePermission.entries.forEach { assertTrue(RemoteSettingsText.permission(it).isNotBlank()) }
        assertFalse(RemotePermission.SETTINGS_CHANGE in RemoteSettingsText.CUSTOM_PERMISSIONS)
        assertFalse(RemotePermission.AUDIO_DOWNLOAD in RemoteSettingsText.CUSTOM_PERMISSIONS)

        assertEquals("192.168.1.82:3001\n10.0.0.4:3001", RemoteSettingsText.addresses(listOf("192.168.1.82", "10.0.0.4"), 3001))
        assertEquals("Port 3001", RemoteSettingsText.addresses(emptyList(), 3001))
        assertNull(RemoteSettingsText.addresses(listOf("192.168.1.82"), null))

        assertEquals(3001, RemoteSettingsText.parsePort(" 3001 "))
        assertNull(RemoteSettingsText.parsePort("0"))
        assertNull(RemoteSettingsText.parsePort("70000"))
        assertNull(RemoteSettingsText.parsePort("30a1"))
        assertNull(RemoteSettingsText.deviceNameError("Galaxy S24+"))
        assertTrue(RemoteSettingsText.deviceNameError("  ") != null)
        assertTrue(RemoteSettingsText.deviceNameError("x".repeat(129)) != null)
        assertTrue(RemoteSettingsText.deviceNameError("bad\nname") != null)

        val now = 10_000_000L
        val device = RemotePairedDeviceUi(
            id = "pc",
            name = "Windows PC",
            platform = "WINDOWS",
            accessLevel = RemoteAccessLevel.LIBRARY_AND_PLAYLISTS,
            permissions = emptySet(),
            lastConnectedEpochMs = now - 5 * 60_000,
            revoked = false,
        )
        assertEquals("Windows · Library & playlists · Last connected 5 min ago", RemoteSettingsText.pairedDeviceSummary(device, now))
        assertEquals("Windows · Library & playlists · Connected now",
            RemoteSettingsText.pairedDeviceSummary(device.copy(connected = true), now))
        assertEquals("Windows · Access revoked", RemoteSettingsText.pairedDeviceSummary(device.copy(revoked = true, connected = true), now))
        assertEquals(
            "Windows · Library & playlists · Never connected",
            RemoteSettingsText.pairedDeviceSummary(device.copy(lastConnectedEpochMs = null), now),
        )
    }

    private companion object {
        val CREDENTIAL_FIELD = Regex("token|secret|hash|bearer|password|credential", RegexOption.IGNORE_CASE)
    }
}

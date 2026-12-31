package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

interface SyncRepository {
    suspend fun exportPlaylistM3u(playlistId: Long, destDocumentUri: String): InamiResult<Unit>
    suspend fun importPlaylistM3u(srcDocumentUri: String, playlistName: String): InamiResult<Long>

    suspend fun backupCatalog(): BackupCatalog

    suspend fun exportBackup(
        destDocumentUri: String,
        selection: BackupExportSelection,
    ): InamiResult<Unit>

    /** What [exportBackup] would write, for a copy that isn't a file of the person's own. */
    suspend fun backupText(selection: BackupExportSelection): InamiResult<String>

    suspend fun inspectBackup(srcDocumentUri: String): InamiResult<BackupPreview>

    suspend fun importBackup(
        srcDocumentUri: String,
        selection: BackupImportSelection,
    ): InamiResult<BackupResult>
}

@Serializable
enum class BackupSettingsGroup {
    APPEARANCE, PLAYER, PLAYBACK, LIBRARY, WIDGETS, METADATA_AND_LYRICS, CUSTOM_PROVIDERS, DOWNLOADS, SERVICES;

    val label: String get() = when (this) {
        APPEARANCE -> "Appearance & navigation"
        PLAYER -> "Player look & controls"
        PLAYBACK -> "Playback & audio"
        LIBRARY -> "Library & Home"
        WIDGETS -> "Widgets"
        METADATA_AND_LYRICS -> "Lyrics & metadata"
        CUSTOM_PROVIDERS -> "Custom metadata providers"
        DOWNLOADS -> "Downloads"
        SERVICES -> "Streaming & services"
    }

    val description: String get() = when (this) {
        APPEARANCE -> "Theme, colours, font, motion, tabs and app icon"
        PLAYER -> "Player look and saved looks, buttons and where they sit, progress bar, notification icon and buttons, head gestures"
        PLAYBACK -> "Equalizer and your presets, saved trims, crossfade, gapless, normalisation, sleep timer, USB DAC, SponsorBlock, Ambience"
        WIDGETS -> "Saved widget styles and Widget Studio options. Widgets are added to the home screen again"
        LIBRARY -> "Favourites, tab and playlist layouts, Home sections, duplicates, listening habits, cross-syncing, recycling bin"
        METADATA_AND_LYRICS -> "Lyrics look and style, floating lyrics, translation, enrichment"
        CUSTOM_PROVIDERS -> "Your providers with their headers"
        DOWNLOADS -> "Format, parallel downloads and auto-download rules. The download folder is picked again on each device"
        SERVICES -> "Networking, fallbacks, search sources, Last.fm and Soulseek options. No passwords or sign-ins"
    }

    companion object {
        /** Groups that backups made before full-settings export (schema 5 and older) can hold. */
        val legacy: Set<BackupSettingsGroup> = setOf(APPEARANCE, PLAYER, METADATA_AND_LYRICS, CUSTOM_PROVIDERS, DOWNLOADS, SERVICES)
    }
}

@Serializable
enum class BackupMetadataField {
    LYRICS, ORIGINAL_COVER_URLS, TAGS, ARTIST_DETAILS, LISTENERS_AND_POPULARITY,
    TRACK_INFO, COMMENTS;

    val label: String get() = when (this) {
        LYRICS -> "Lyrics"
        ORIGINAL_COVER_URLS -> "Original cover URLs"
        TAGS -> "Titles, albums, dates & genres"
        ARTIST_DETAILS -> "Artist details & links"
        LISTENERS_AND_POPULARITY -> "Listeners & popularity"
        TRACK_INFO -> "Track information"
        COMMENTS -> "Cached comments"
    }
}

data class BackupCatalog(
    val playlists: List<BackupCatalogItem>,
    val smartPlaylists: List<BackupCatalogItem>,
    val hasCustomProviders: Boolean,
)

data class BackupCatalogItem(val id: Long, val name: String)

data class BackupExportSelection(
    val settingsGroups: Set<BackupSettingsGroup> = BackupSettingsGroup.entries.toSet(),
    val playlistIds: Set<Long> = emptySet(),
    val smartPlaylistIds: Set<Long> = emptySet(),
    val includeStats: Boolean = true,
    val metadataFields: Set<BackupMetadataField> = emptySet(),
    /** Local usage statistics; left out unless the user picks them. */
    val includeTelemetry: Boolean = false,
)

data class BackupImportSelection(
    val settingsGroups: Set<BackupSettingsGroup> = emptySet(),
    val playlistIndexes: Set<Int> = emptySet(),
    val smartPlaylistIndexes: Set<Int> = emptySet(),
    val includeStats: Boolean = false,
    val metadataFields: Set<BackupMetadataField> = emptySet(),
)

data class BackupPreview(
    val settingsGroups: Set<BackupSettingsGroup>,
    val playlists: List<String>,
    val smartPlaylists: List<String>,
    val hasStats: Boolean,
    val metadataFields: Set<BackupMetadataField>,
    val madeAtSec: Long? = null,
)

@Serializable
data class BackupResult(
    val playlistsRestored: Int = 0,
    val settingsGroupsRestored: Int = 0,
    val statsRestored: Int = 0,
    val metadataRestored: Int = 0,
    /** Songs of restored playlists and favourites that this phone doesn't have. */
    val songsNotFound: Int = 0,
)

@Serializable
data class LibraryBackup(
    val schemaVersion: Int = SCHEMA_VERSION,
    val exportedAtSec: Long,
    val settings: JsonObject? = null,
    val settingsGroups: Set<BackupSettingsGroup> = emptySet(),
    /** Every stored setting of the chosen groups by its storage key; null in backups older than schema 6. */
    val preferences: Map<String, JsonElement>? = null,
    /** Data of each [BackupContributor] by its id. */
    val extras: Map<String, JsonElement>? = null,
    val playlists: List<BackupPlaylist>? = null,
    val smartPlaylists: List<BackupSmartPlaylist>? = null,
    val playStats: List<BackupPlayStat>? = null,
    val playEvents: List<BackupPlayEvent>? = null,
    val telemetryCounters: List<BackupTelemetryCounter>? = null,
    val metadata: List<BackupMetadata>? = null,
    val metadataFields: Set<BackupMetadataField> = emptySet(),
    val songs: List<BackupSongRef>? = null,
    val favorites: BackupFavorites? = null,
) {
    companion object { const val SCHEMA_VERSION = 6 }
}

@Serializable
data class BackupSongRef(
    val path: String,
    val displayName: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val durationMs: Long? = null,
)

/** [songPath] is empty for a song without a library row; [title] and the fields after it then tell what played. */
@Serializable
data class BackupPlayEvent(
    val songPath: String,
    val playedAtSec: Long,
    val msPlayed: Long,
    val completed: Boolean,
    val title: String? = null,
    val artist: String? = null,
    val durationMs: Long? = null,
    val sourceUrl: String? = null,
)

@Serializable
data class BackupPlaylist(
    val name: String,
    val songPaths: List<String>,
    val onlineSongs: List<BackupOnlineSong> = emptyList(),
)

/** A playlist row that plays from the internet. */
@Serializable
data class BackupOnlineSong(
    val id: String,
    val sourceUrl: String,
    val title: String,
    val artist: String? = null,
    val durationMs: Long = 0L,
    val thumbnailUrl: String? = null,
)

@Serializable
data class BackupFavorites(
    val songPaths: List<String> = emptyList(),
    val albums: List<BackupFavoriteAlbum> = emptyList(),
    val artists: List<BackupFavoriteArtist> = emptyList(),
    val playlists: List<String> = emptyList(),
)

@Serializable
data class BackupFavoriteAlbum(val name: String, val artist: String? = null)

@Serializable
data class BackupFavoriteArtist(val name: String, val imageUrl: String? = null)

@Serializable
data class BackupSmartPlaylist(val name: String, val ruleSetJson: String)

@Serializable
data class BackupPlayStat(val songPath: String, val playCount: Int, val lastPlayedSec: Long)

@Serializable
data class BackupTelemetryCounter(
    val category: String,
    val key: String,
    val value: Long,
    val firstAtMs: Long = 0L,
    val lastAtMs: Long = 0L,
)

@Serializable
data class BackupMetadata(
    val mediaUri: String,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val artworkUrl: String? = null,
    val lyrics: String? = null,
    val releaseDate: String? = null,
    val genres: String? = null,
    val artistMbid: String? = null,
    val artistCountry: String? = null,
    val sources: String? = null,
    val listeners: Long? = null,
    val popularity: Double? = null,
    val trackSmallInfo: String? = null,
    val trackBigInfo: String? = null,
    val artistImageUrl: String? = null,
    val artistImageSource: String? = null,
    val wikidataId: String? = null,
    val tumblrUrl: String? = null,
    val bandcampUrl: String? = null,
    val notes: String? = null,
    val commentsJson: String? = null,
    val normalTrackDurationMs: Long? = null,
    val lyricsOrigin: String? = null,
    val editedFields: String? = null,
)

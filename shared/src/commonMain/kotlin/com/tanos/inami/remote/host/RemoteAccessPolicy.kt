package com.tanos.inami.remote.host

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.model.RemoteSharingSettings
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteEventTypes

/**
 * Fine-grained host rights used for server enforcement (FOCUS §63). Derived from the client's access
 * level or custom grants, the host sharing settings and what the host platform supports.
 */
enum class RemoteRight {
    /** Now Playing and the queue. Now Playing is not history (FOCUS §46). */
    READ_PLAYBACK,
    CONTROL_PLAYBACK,
    EDIT_QUEUE,

    /** Songs, albums, artists, genres, folders and favourite state. */
    BROWSE_LIBRARY,
    BROWSE_PLAYLISTS,
    EDIT_PLAYLISTS,
    EDIT_FAVOURITES,

    /** Listening history entries and last-played times. */
    READ_HISTORY,

    /** Play counts and Most Played style aggregates. */
    READ_PLAY_STATS,

    /** Descriptive metadata beyond stable identity (FOCUS §47). */
    READ_METADATA,

    /** Minimal lookup identity for client-side provider fallback (FOCUS §47-48). */
    READ_LOOKUP_IDENTITY,
    READ_LYRICS,
    READ_ARTWORK,
    EDIT_METADATA,
    /** Play a host song on this device while it downloads (D2, D7). */
    STREAM_AUDIO,
    /** Keep a copy of a host song on this device. */
    SAVE_AUDIO,
    /** Any audio right: needed to open an audio session and to report its plays (D8). */
    USE_AUDIO,
    FILE_ACTIONS,
    DOWNLOADS,
    DIAGNOSTICS,
    CHANGE_SETTINGS,
}

/** Everything the server needs to authorize and redact for one authenticated client. */
data class RemoteEffectiveAccess(
    val level: RemoteAccessLevel,
    /** Wire permissions reported to the client in bootstrap and `permissions.changed`. */
    val permissions: Set<RemotePermission>,
    val rights: Set<RemoteRight>,
    /** Client-facing capability flags for hiding/disabling UI (FOCUS §72). */
    val capabilities: RemoteCapabilities,
) {
    fun allows(right: RemoteRight): Boolean = right in rights
}

object RemoteAccessPolicy {
    /** Default OFF; only reachable through explicit Custom grants (FOCUS §62). */
    val DANGEROUS_PERMISSIONS: Set<RemotePermission> = setOf(
        RemotePermission.METADATA_EDIT,
        RemotePermission.FILE_ACTIONS,
        RemotePermission.DOWNLOADS,
        RemotePermission.SETTINGS_CHANGE,
        RemotePermission.DIAGNOSTICS,
        RemotePermission.AUDIO_DOWNLOAD,
    )

    /** Permissions no host implements yet; never granted, even through Custom. */
    val UNSUPPORTED_PERMISSIONS: Set<RemotePermission> = emptySet()

    private val PLAYBACK_ONLY = setOf(RemotePermission.PLAYBACK_CONTROL, RemotePermission.QUEUE_EDIT)
    private val LIBRARY = PLAYBACK_ONLY + setOf(RemotePermission.LIBRARY_BROWSE, RemotePermission.LISTENING_HISTORY)
    private val LIBRARY_AND_PLAYLISTS = LIBRARY + setOf(RemotePermission.PLAYLIST_EDIT, RemotePermission.FAVOURITES_EDIT)

    /**
     * All implemented Remote-safe operations; dangerous permissions still need Custom (FOCUS §61-62).
     * Listed explicitly so a newly added permission is never granted without a deliberate decision.
     */
    private val FULL_CONTROL = LIBRARY_AND_PLAYLISTS + RemotePermission.AUDIO_STREAM

    /**
     * Permission set for an access level (FOCUS §61). [customGrants] only apply to
     * [RemoteAccessLevel.CUSTOM]; predefined levels can never pick up dangerous permissions from them.
     */
    fun permissionsFor(
        level: RemoteAccessLevel,
        customGrants: Set<RemotePermission> = emptySet(),
    ): Set<RemotePermission> = when (level) {
        RemoteAccessLevel.PLAYBACK_ONLY -> PLAYBACK_ONLY
        RemoteAccessLevel.LIBRARY -> LIBRARY
        RemoteAccessLevel.LIBRARY_AND_PLAYLISTS -> LIBRARY_AND_PLAYLISTS
        RemoteAccessLevel.FULL_CONTROL -> FULL_CONTROL
        RemoteAccessLevel.CUSTOM -> customGrants - UNSUPPORTED_PERMISSIONS
    }

    fun resolve(
        level: RemoteAccessLevel,
        customGrants: Set<RemotePermission>,
        sharing: RemoteSharingSettings,
        platform: RemoteCapabilities,
    ): RemoteEffectiveAccess {
        val granted = permissionsFor(level, customGrants)
        val permissions = granted.filterTo(mutableSetOf()) { permission ->
            when (permission) {
                RemotePermission.PLAYBACK_CONTROL, RemotePermission.QUEUE_EDIT -> sharing.allowPlaybackControl
                RemotePermission.LIBRARY_BROWSE -> sharing.fullLibraryAccess
                RemotePermission.PLAYLIST_EDIT -> sharing.playlistAccess
                RemotePermission.LISTENING_HISTORY -> sharing.sendListeningHistory || sharing.sendPlayStatistics
                RemotePermission.AUDIO_STREAM -> sharing.audio.allowStreaming
                RemotePermission.AUDIO_DOWNLOAD -> sharing.audio.allowFullFileDownloads
                else -> true
            }
        }

        val rights = mutableSetOf<RemoteRight>()
        fun grant(right: RemoteRight, condition: Boolean) {
            if (condition) rights += right
        }
        val canBrowseLibrary = RemotePermission.LIBRARY_BROWSE in permissions
        // No dedicated playlist-browse permission exists: predefined levels follow FOCUS §61 (Library
        // excludes playlists); Custom treats library browsing as including playlist browsing.
        val levelBrowsesPlaylists = when (level) {
            RemoteAccessLevel.PLAYBACK_ONLY, RemoteAccessLevel.LIBRARY -> false
            RemoteAccessLevel.LIBRARY_AND_PLAYLISTS, RemoteAccessLevel.FULL_CONTROL -> true
            RemoteAccessLevel.CUSTOM -> canBrowseLibrary || RemotePermission.PLAYLIST_EDIT in permissions
        }

        grant(RemoteRight.READ_PLAYBACK, RemotePermission.PLAYBACK_CONTROL in permissions && platform.playback)
        grant(RemoteRight.CONTROL_PLAYBACK, RemotePermission.PLAYBACK_CONTROL in permissions && platform.playback)
        grant(RemoteRight.EDIT_QUEUE, RemotePermission.QUEUE_EDIT in permissions && platform.queueEditing)
        grant(RemoteRight.BROWSE_LIBRARY, canBrowseLibrary && platform.libraryBrowsing)
        grant(
            RemoteRight.BROWSE_PLAYLISTS,
            levelBrowsesPlaylists && sharing.playlistAccess && platform.playlistBrowsing,
        )
        grant(
            RemoteRight.EDIT_PLAYLISTS,
            RemotePermission.PLAYLIST_EDIT in permissions && levelBrowsesPlaylists && platform.playlistEditing,
        )
        grant(RemoteRight.EDIT_FAVOURITES, RemotePermission.FAVOURITES_EDIT in permissions && platform.favoritesEditing)
        grant(
            RemoteRight.READ_HISTORY,
            RemotePermission.LISTENING_HISTORY in permissions && sharing.sendListeningHistory && platform.history,
        )
        grant(
            RemoteRight.READ_PLAY_STATS,
            RemotePermission.LISTENING_HISTORY in permissions && sharing.sendPlayStatistics && platform.history,
        )
        grant(RemoteRight.READ_METADATA, sharing.sendMetadata && platform.metadata)
        grant(RemoteRight.READ_LOOKUP_IDENTITY, sharing.allowLookupIdentity)
        grant(RemoteRight.READ_LYRICS, sharing.sendLyrics && platform.lyrics)
        grant(RemoteRight.READ_ARTWORK, sharing.sendArtwork && platform.artwork)
        grant(RemoteRight.EDIT_METADATA, RemotePermission.METADATA_EDIT in permissions && platform.metadataEditing)
        grant(RemoteRight.STREAM_AUDIO, RemotePermission.AUDIO_STREAM in permissions && platform.streamAudio)
        grant(RemoteRight.SAVE_AUDIO, RemotePermission.AUDIO_DOWNLOAD in permissions && platform.saveAudio)
        grant(RemoteRight.USE_AUDIO, RemoteRight.STREAM_AUDIO in rights || RemoteRight.SAVE_AUDIO in rights)
        grant(RemoteRight.FILE_ACTIONS, RemotePermission.FILE_ACTIONS in permissions && platform.fileActions)
        grant(RemoteRight.DOWNLOADS, RemotePermission.DOWNLOADS in permissions && platform.downloads)
        grant(RemoteRight.DIAGNOSTICS, RemotePermission.DIAGNOSTICS in permissions && platform.diagnostics)
        // No Remote-safe settings are exposed yet (FOCUS §52); keep the right unreachable until they are.
        grant(RemoteRight.CHANGE_SETTINGS, false)

        return RemoteEffectiveAccess(
            level = level,
            permissions = permissions,
            rights = rights,
            capabilities = RemoteCapabilities(
                playback = RemoteRight.CONTROL_PLAYBACK in rights,
                queueEditing = RemoteRight.EDIT_QUEUE in rights,
                stagedQueue = platform.stagedQueue && RemoteRight.CONTROL_PLAYBACK in rights,
                libraryBrowsing = RemoteRight.BROWSE_LIBRARY in rights,
                playlistBrowsing = RemoteRight.BROWSE_PLAYLISTS in rights,
                playlistEditing = RemoteRight.EDIT_PLAYLISTS in rights,
                favoritesEditing = RemoteRight.EDIT_FAVOURITES in rights,
                metadata = RemoteRight.READ_METADATA in rights,
                metadataEditing = RemoteRight.EDIT_METADATA in rights,
                downloads = RemoteRight.DOWNLOADS in rights,
                fileActions = RemoteRight.FILE_ACTIONS in rights,
                history = RemoteRight.READ_HISTORY in rights,
                lyrics = RemoteRight.READ_LYRICS in rights,
                artwork = RemoteRight.READ_ARTWORK in rights,
                diagnostics = RemoteRight.DIAGNOSTICS in rights,
                volume = RemoteRight.CONTROL_PLAYBACK in rights && platform.volume,
                streamAudio = RemoteRight.STREAM_AUDIO in rights,
                saveAudio = RemoteRight.SAVE_AUDIO in rights,
            ),
        )
    }

    /** Right needed to receive rows of [entity] in snapshots and `/sync/changes`. */
    fun rightFor(entity: RemoteEntityType): RemoteRight = when (entity) {
        RemoteEntityType.SONG,
        RemoteEntityType.ALBUM,
        RemoteEntityType.ARTIST,
        RemoteEntityType.GENRE,
        RemoteEntityType.FOLDER,
        RemoteEntityType.FAVORITE,
        -> RemoteRight.BROWSE_LIBRARY
        RemoteEntityType.PLAYLIST,
        RemoteEntityType.PLAYLIST_ITEM,
        -> RemoteRight.BROWSE_PLAYLISTS
        RemoteEntityType.HISTORY -> RemoteRight.READ_HISTORY
        RemoteEntityType.STATS -> RemoteRight.READ_PLAY_STATS
        RemoteEntityType.LYRICS -> RemoteRight.READ_LYRICS
        RemoteEntityType.ARTWORK -> RemoteRight.READ_ARTWORK
        RemoteEntityType.PROVIDER -> RemoteRight.READ_METADATA
    }

    /**
     * Whether a WebSocket event of [type] may be delivered to this client. Session events are always
     * delivered; unknown event types are never delivered.
     *
     * Current-song events (`lyrics.current_line`, `theme.changed`) also need playback access.
     * Entity-targeted events (`lyrics.changed`, `artwork.changed`) are only delivered to clients without
     * library access when the server confirms [targetIsVisible]: the entity is in current
     * playback/queue or an accessible playlist. The default is not visible.
     */
    fun canReceiveEvent(access: RemoteEffectiveAccess, type: String, targetIsVisible: Boolean = false): Boolean {
        val rule: EventRule = when (type) {
            RemoteEventTypes.CONNECTION_READY,
            RemoteEventTypes.PERMISSIONS_CHANGED,
            RemoteEventTypes.AUTH_REVOKED,
            RemoteEventTypes.SERVER_SHUTDOWN,
            RemoteEventTypes.RESYNC_REQUIRED,
            -> return true
            RemoteEventTypes.PLAYBACK_STATE,
            RemoteEventTypes.PLAYBACK_TRACK_CHANGED,
            RemoteEventTypes.PLAYBACK_POSITION,
            RemoteEventTypes.PLAYBACK_BUFFERING,
            RemoteEventTypes.QUEUE_CHANGED,
            -> EventRule(setOf(RemoteRight.READ_PLAYBACK))
            RemoteEventTypes.LIBRARY_REVISION,
            RemoteEventTypes.SONG_CHANGED,
            RemoteEventTypes.SONG_DELETED,
            RemoteEventTypes.ALBUM_CHANGED,
            RemoteEventTypes.ARTIST_CHANGED,
            RemoteEventTypes.GENRE_CHANGED,
            RemoteEventTypes.FAVOURITES_CHANGED,
            -> EventRule(setOf(RemoteRight.BROWSE_LIBRARY))
            RemoteEventTypes.PLAYLIST_CHANGED,
            RemoteEventTypes.PLAYLIST_DELETED,
            -> EventRule(setOf(RemoteRight.BROWSE_PLAYLISTS))
            RemoteEventTypes.HISTORY_CHANGED -> EventRule(setOf(RemoteRight.READ_HISTORY))
            RemoteEventTypes.STATS_CHANGED -> EventRule(setOf(RemoteRight.READ_PLAY_STATS))
            RemoteEventTypes.LYRICS_CURRENT_LINE -> EventRule(setOf(RemoteRight.READ_LYRICS, RemoteRight.READ_PLAYBACK))
            RemoteEventTypes.THEME_CHANGED -> EventRule(setOf(RemoteRight.READ_ARTWORK, RemoteRight.READ_PLAYBACK))
            RemoteEventTypes.LYRICS_CHANGED -> EventRule(setOf(RemoteRight.READ_LYRICS), targeted = true)
            RemoteEventTypes.ARTWORK_CHANGED -> EventRule(setOf(RemoteRight.READ_ARTWORK), targeted = true)
            RemoteEventTypes.PROVIDERS_CHANGED -> EventRule(setOf(RemoteRight.READ_METADATA))
            else -> return false
        }
        if (!access.rights.containsAll(rule.required)) return false
        return !rule.targeted || access.allows(RemoteRight.BROWSE_LIBRARY) || targetIsVisible
    }

    private class EventRule(val required: Set<RemoteRight>, val targeted: Boolean = false)
}

package com.tanos.inami.remote.host

enum class RemoteHttpMethod { GET, POST, PUT, PATCH, DELETE }

/**
 * Every designed `/api/v1` route with its server-side requirement (FOCUS §63, §96). The server
 * registers routes from this table so no endpoint exists without an explicit permission entry.
 *
 * - [isPublic]: reachable without a Bearer token (pairing only). All other routes require a valid,
 *   unrevoked token before [required] is checked.
 * - [required]: every listed right must be granted.
 * - [libraryScoped]: when the client lacks [RemoteRight.BROWSE_LIBRARY], the target entity must be part
 *   of current playback/queue (or an accessible playlist); arbitrary library IDs are rejected.
 */
enum class RemoteRoute(
    val method: RemoteHttpMethod,
    val path: String,
    val required: Set<RemoteRight>,
    val isPublic: Boolean = false,
    val libraryScoped: Boolean = false,
) {
    PAIRING_START(RemoteHttpMethod.POST, "/api/v1/pairing", emptySet(), isPublic = true),

    /** The client-held pairing secret travels in the request body, never in the URL. */
    PAIRING_STATUS(RemoteHttpMethod.POST, "/api/v1/pairing/{requestId}/status", emptySet(), isPublic = true),

    /** Signs a client challenge with the host identity key; answered before any token is sent. */
    IDENTITY(RemoteHttpMethod.GET, "/api/v1/identity", emptySet(), isPublic = true),
    /** Needs some audio right; the handler also checks the right for the requested mode (stream or save). */
    AUDIO_SESSIONS(RemoteHttpMethod.POST, "/api/v1/audio/sessions", setOf(RemoteRight.USE_AUDIO), libraryScoped = true),
    /** Authorized by the unguessable session ID instead of the bearer token (D2); GET and HEAD. */
    AUDIO_SESSION_READ(RemoteHttpMethod.GET, "/api/v1/audio/sessions/{sessionId}", emptySet(), isPublic = true),
    PLAY_REPORTS(RemoteHttpMethod.POST, "/api/v1/history/plays", setOf(RemoteRight.USE_AUDIO)),

    /** Authentication only; the response is redacted to the client's rights. */
    BOOTSTRAP(RemoteHttpMethod.GET, "/api/v1/bootstrap", emptySet()),

    /** WebSocket upgrade; each event is filtered with [RemoteAccessPolicy.canReceiveEvent]. */
    EVENTS(RemoteHttpMethod.GET, "/api/v1/events", emptySet()),

    /** Authentication only; changes are filtered per entity with [RemoteAccessPolicy.rightFor]. */
    SYNC_CHANGES(RemoteHttpMethod.GET, "/api/v1/sync/changes", emptySet()),

    SONGS(RemoteHttpMethod.GET, "/api/v1/songs", setOf(RemoteRight.BROWSE_LIBRARY)),
    ALBUMS(RemoteHttpMethod.GET, "/api/v1/albums", setOf(RemoteRight.BROWSE_LIBRARY)),
    ARTISTS(RemoteHttpMethod.GET, "/api/v1/artists", setOf(RemoteRight.BROWSE_LIBRARY)),
    GENRES(RemoteHttpMethod.GET, "/api/v1/genres", setOf(RemoteRight.BROWSE_LIBRARY)),
    FOLDERS(RemoteHttpMethod.GET, "/api/v1/folders", setOf(RemoteRight.BROWSE_LIBRARY)),
    FAVORITES(RemoteHttpMethod.GET, "/api/v1/favorites", setOf(RemoteRight.BROWSE_LIBRARY)),
    PLAYLISTS(RemoteHttpMethod.GET, "/api/v1/playlists", setOf(RemoteRight.BROWSE_PLAYLISTS)),
    PLAYLIST_ITEMS(RemoteHttpMethod.GET, "/api/v1/playlists/{playlistId}/items", setOf(RemoteRight.BROWSE_PLAYLISTS)),
    HISTORY(RemoteHttpMethod.GET, "/api/v1/history", setOf(RemoteRight.READ_HISTORY)),
    STATS(RemoteHttpMethod.GET, "/api/v1/stats", setOf(RemoteRight.READ_PLAY_STATS)),

    LYRICS(RemoteHttpMethod.GET, "/api/v1/lyrics/{songId}", setOf(RemoteRight.READ_LYRICS), libraryScoped = true),
    ARTWORK_SONG(RemoteHttpMethod.GET, "/api/v1/artwork/song/{id}", setOf(RemoteRight.READ_ARTWORK), libraryScoped = true),
    ARTWORK_ALBUM(RemoteHttpMethod.GET, "/api/v1/artwork/album/{id}", setOf(RemoteRight.READ_ARTWORK), libraryScoped = true),
    ARTWORK_ARTIST(RemoteHttpMethod.GET, "/api/v1/artwork/artist/{id}", setOf(RemoteRight.READ_ARTWORK), libraryScoped = true),
    ARTWORK_PLAYLIST(
        RemoteHttpMethod.GET,
        "/api/v1/artwork/playlist/{id}",
        setOf(RemoteRight.READ_ARTWORK, RemoteRight.BROWSE_PLAYLISTS),
    ),

    PLAYER_STATE(RemoteHttpMethod.GET, "/api/v1/player", setOf(RemoteRight.READ_PLAYBACK)),
    PLAYER_PLAY(RemoteHttpMethod.POST, "/api/v1/player/play", setOf(RemoteRight.CONTROL_PLAYBACK)),
    PLAYER_PAUSE(RemoteHttpMethod.POST, "/api/v1/player/pause", setOf(RemoteRight.CONTROL_PLAYBACK)),
    PLAYER_TOGGLE(RemoteHttpMethod.POST, "/api/v1/player/toggle", setOf(RemoteRight.CONTROL_PLAYBACK)),
    PLAYER_NEXT(RemoteHttpMethod.POST, "/api/v1/player/next", setOf(RemoteRight.CONTROL_PLAYBACK)),
    PLAYER_PREVIOUS(RemoteHttpMethod.POST, "/api/v1/player/previous", setOf(RemoteRight.CONTROL_PLAYBACK)),
    PLAYER_SEEK(RemoteHttpMethod.POST, "/api/v1/player/seek", setOf(RemoteRight.CONTROL_PLAYBACK)),
    PLAYER_SHUFFLE(RemoteHttpMethod.POST, "/api/v1/player/shuffle", setOf(RemoteRight.CONTROL_PLAYBACK)),
    PLAYER_REPEAT(RemoteHttpMethod.POST, "/api/v1/player/repeat", setOf(RemoteRight.CONTROL_PLAYBACK)),
    PLAYER_PLAY_ITEM(
        RemoteHttpMethod.POST,
        "/api/v1/player/play-item",
        setOf(RemoteRight.CONTROL_PLAYBACK),
        libraryScoped = true,
    ),

    QUEUE(RemoteHttpMethod.GET, "/api/v1/queue", setOf(RemoteRight.READ_PLAYBACK)),
    QUEUE_ADD(RemoteHttpMethod.POST, "/api/v1/queue/add", setOf(RemoteRight.EDIT_QUEUE), libraryScoped = true),
    QUEUE_PLAY_NEXT(RemoteHttpMethod.POST, "/api/v1/queue/play-next", setOf(RemoteRight.EDIT_QUEUE), libraryScoped = true),
    QUEUE_REMOVE(RemoteHttpMethod.POST, "/api/v1/queue/remove", setOf(RemoteRight.EDIT_QUEUE)),
    QUEUE_MOVE(RemoteHttpMethod.POST, "/api/v1/queue/move", setOf(RemoteRight.EDIT_QUEUE)),

    PLAYLIST_CREATE(RemoteHttpMethod.POST, "/api/v1/playlists", setOf(RemoteRight.EDIT_PLAYLISTS)),
    PLAYLIST_UPDATE(RemoteHttpMethod.PATCH, "/api/v1/playlists/{playlistId}", setOf(RemoteRight.EDIT_PLAYLISTS)),
    PLAYLIST_DELETE(RemoteHttpMethod.DELETE, "/api/v1/playlists/{playlistId}", setOf(RemoteRight.EDIT_PLAYLISTS)),
    PLAYLIST_ADD_ITEMS(
        RemoteHttpMethod.POST,
        "/api/v1/playlists/{playlistId}/items",
        setOf(RemoteRight.EDIT_PLAYLISTS),
        libraryScoped = true,
    ),
    PLAYLIST_REMOVE_ITEMS(
        RemoteHttpMethod.POST,
        "/api/v1/playlists/{playlistId}/items/remove",
        setOf(RemoteRight.EDIT_PLAYLISTS),
    ),
    PLAYLIST_MOVE_ITEM(
        RemoteHttpMethod.POST,
        "/api/v1/playlists/{playlistId}/items/move",
        setOf(RemoteRight.EDIT_PLAYLISTS),
    ),

    FAVORITE_SET(
        RemoteHttpMethod.PUT,
        "/api/v1/favorites/{entity}/{id}",
        setOf(RemoteRight.EDIT_FAVOURITES),
        libraryScoped = true,
    ),

    /** Protocol, revision, transfer counts and the host's last failure (G12). */
    DIAGNOSTICS(RemoteHttpMethod.GET, "/api/v1/diagnostics", setOf(RemoteRight.DIAGNOSTICS)),

    /** Which online lookups the host can do (G07); names only. */
    PROVIDERS(RemoteHttpMethod.GET, "/api/v1/providers", setOf(RemoteRight.READ_METADATA)),

    /** Recycling and restoring host songs (G08); dangerous, so Custom-only. */
    SONGS_RECYCLE(RemoteHttpMethod.POST, "/api/v1/songs/recycle", setOf(RemoteRight.FILE_ACTIONS, RemoteRight.BROWSE_LIBRARY)),
    SONGS_RESTORE(RemoteHttpMethod.POST, "/api/v1/songs/restore", setOf(RemoteRight.FILE_ACTIONS, RemoteRight.BROWSE_LIBRARY)),

    /** Changing a host song's info with the host's tag writer (G11); dangerous, so Custom-only. */
    SONG_METADATA(
        RemoteHttpMethod.PATCH,
        "/api/v1/songs/{songId}/metadata",
        setOf(RemoteRight.EDIT_METADATA, RemoteRight.BROWSE_LIBRARY),
    ),

    /** The host's own downloads (G02); titles are song info, so they follow metadata sharing too. */
    DOWNLOADS(RemoteHttpMethod.GET, "/api/v1/downloads", setOf(RemoteRight.DOWNLOADS, RemoteRight.READ_METADATA)),

    /** Asks the host to download songs itself (FOCUS §50); nothing is sent to the asking device. */
    DOWNLOADS_START(RemoteHttpMethod.POST, "/api/v1/downloads", setOf(RemoteRight.DOWNLOADS, RemoteRight.BROWSE_LIBRARY)),
    ;

    companion object {
        fun find(method: RemoteHttpMethod, path: String): RemoteRoute? =
            entries.firstOrNull { it.method == method && it.path == path }
    }
}

object RemoteRoutePermissions {
    /** Rights check only; the caller must already have authenticated non-public routes. */
    fun isAllowed(route: RemoteRoute, access: RemoteEffectiveAccess?): Boolean {
        if (route.isPublic) return true
        if (access == null) return false
        return access.rights.containsAll(route.required)
    }

    /**
     * Library-scoped routes may only target entities the client can already see: any entity with
     * [RemoteRight.BROWSE_LIBRARY], otherwise only entities in current playback/queue or an accessible
     * playlist (supplied by the server as [targetIsVisible]).
     */
    fun canTarget(route: RemoteRoute, access: RemoteEffectiveAccess, targetIsVisible: Boolean): Boolean =
        !route.libraryScoped || access.allows(RemoteRight.BROWSE_LIBRARY) || targetIsVisible
}

package com.tanos.inami.remote.host

import com.tanos.inami.remote.protocol.RemoteAlbumDto
import com.tanos.inami.remote.protocol.RemoteArtistDto
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import com.tanos.inami.remote.protocol.RemoteBootstrap
import com.tanos.inami.remote.protocol.RemoteClientPermissions
import com.tanos.inami.remote.protocol.RemoteDeviceInfo
import com.tanos.inami.remote.protocol.RemoteFavoriteDto
import com.tanos.inami.remote.protocol.RemoteFolderDto
import com.tanos.inami.remote.protocol.RemoteGenreDto
import com.tanos.inami.remote.protocol.RemoteHistoryEntryDto
import com.tanos.inami.remote.protocol.RemoteLookupIdentity
import com.tanos.inami.remote.protocol.RemoteLyricsDto
import com.tanos.inami.remote.protocol.RemotePlaybackSnapshot
import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.protocol.RemotePlaylistItemDto
import com.tanos.inami.remote.protocol.RemoteQueueSnapshot
import com.tanos.inami.remote.protocol.RemoteRevisions
import com.tanos.inami.remote.protocol.RemoteSongDto
import com.tanos.inami.remote.protocol.RemoteStatsDto

/**
 * Per-client redaction applied on the host before serialization (FOCUS §47, §94-95). Denied fields
 * are removed from the response, never sent and hidden by the client. `null` means the whole object
 * must not be sent to this client.
 *
 * As a second line of defence, identifiers that look like filesystem paths, content/SAF URIs or URLs
 * are rejected ([IllegalArgumentException], to be reported as `INTERNAL_ERROR` without detail), and
 * location-like artwork references or provider IDs are dropped.
 */
object RemoteRedactor {
    fun bootstrap(
        identity: RemoteDeviceInfo,
        serverVersion: String,
        access: RemoteEffectiveAccess,
        hostRevisions: RemoteRevisions,
        hostPlayback: RemotePlaybackSnapshot,
    ): RemoteBootstrap = RemoteBootstrap(
        protocolVersion = identity.protocolVersion,
        serverVersion = serverVersion,
        deviceId = identity.id,
        deviceName = identity.name,
        platform = identity.platform,
        capabilities = access.capabilities,
        permissions = RemoteClientPermissions(access.permissions),
        revisions = revisions(hostRevisions, access),
        playback = playback(hostPlayback, access) ?: RemotePlaybackSnapshot(),
    )

    /** Revisions of collections the client cannot read are reported as 0. */
    fun revisions(revisions: RemoteRevisions, access: RemoteEffectiveAccess): RemoteRevisions = RemoteRevisions(
        library = revisions.library.visibleIf(access.allows(RemoteRight.BROWSE_LIBRARY)),
        playlists = revisions.playlists.visibleIf(access.allows(RemoteRight.BROWSE_PLAYLISTS)),
        favorites = revisions.favorites.visibleIf(access.allows(RemoteRight.BROWSE_LIBRARY)),
        history = revisions.history.visibleIf(
            access.allows(RemoteRight.READ_HISTORY) || access.allows(RemoteRight.READ_PLAY_STATS),
        ),
        queue = revisions.queue.visibleIf(access.allows(RemoteRight.READ_PLAYBACK)),
        providers = revisions.providers.visibleIf(access.allows(RemoteRight.READ_METADATA)),
    )

    fun playback(snapshot: RemotePlaybackSnapshot, access: RemoteEffectiveAccess): RemotePlaybackSnapshot? {
        if (!access.allows(RemoteRight.READ_PLAYBACK)) return null
        snapshot.currentMediaId?.let { requireLogicalId(it) }
        snapshot.currentQueueItemId?.let { requireLogicalId(it) }
        return snapshot.copy(currentSong = snapshot.currentSong?.let { song(it, access) })
    }

    fun queue(snapshot: RemoteQueueSnapshot, access: RemoteEffectiveAccess): RemoteQueueSnapshot? {
        if (!access.allows(RemoteRight.READ_PLAYBACK)) return null
        snapshot.items.forEach {
            requireLogicalId(it.itemId)
            requireLogicalId(it.songId)
        }
        return snapshot
    }

    fun song(dto: RemoteSongDto, access: RemoteEffectiveAccess): RemoteSongDto {
        requireLogicalId(dto.id)
        requireLogicalId(dto.mediaId)
        val described = if (access.allows(RemoteRight.READ_METADATA)) {
            dto
        } else {
            dto.copy(
                title = null,
                artists = emptyList(),
                album = null,
                albumArtist = null,
                year = null,
                genres = emptyList(),
                trackNumber = null,
                discNumber = null,
                dateAddedMs = null,
            )
        }
        return described.copy(
            folderId = dto.folderId?.takeIf { access.allows(RemoteRight.BROWSE_LIBRARY) && !isLocationLike(it) },
            lastPlayedMs = if (access.allows(RemoteRight.READ_HISTORY)) dto.lastPlayedMs else null,
            playCount = if (access.allows(RemoteRight.READ_PLAY_STATS)) dto.playCount else null,
            favourite = if (canSeeFavourites(access)) dto.favourite else null,
            downloaded = if (access.allows(RemoteRight.DOWNLOADS)) dto.downloaded else null,
            artwork = dto.artwork?.let { artwork(it, access) },
            lookupIdentity = dto.lookupIdentity?.let { lookupIdentity(it, access) },
        )
    }

    fun album(dto: RemoteAlbumDto, access: RemoteEffectiveAccess): RemoteAlbumDto {
        requireLogicalId(dto.id)
        val described = if (access.allows(RemoteRight.READ_METADATA)) {
            dto
        } else {
            dto.copy(title = null, albumArtist = null, artists = emptyList(), year = null, genres = emptyList(), dateAddedMs = null)
        }
        return described.copy(
            playCount = if (access.allows(RemoteRight.READ_PLAY_STATS)) dto.playCount else null,
            artwork = dto.artwork?.let { artwork(it, access) },
        )
    }

    fun artist(dto: RemoteArtistDto, access: RemoteEffectiveAccess): RemoteArtistDto {
        requireLogicalId(dto.id)
        val described = if (access.allows(RemoteRight.READ_METADATA)) dto else dto.copy(name = null, genres = emptyList())
        return described.copy(
            playCount = if (access.allows(RemoteRight.READ_PLAY_STATS)) dto.playCount else null,
            artwork = dto.artwork?.let { artwork(it, access) },
        )
    }

    fun genre(dto: RemoteGenreDto, access: RemoteEffectiveAccess): RemoteGenreDto {
        requireLogicalId(dto.id)
        return dto.copy(
            name = if (access.allows(RemoteRight.READ_METADATA)) dto.name else null,
            playCount = if (access.allows(RemoteRight.READ_PLAY_STATS)) dto.playCount else null,
        )
    }

    fun folder(dto: RemoteFolderDto, access: RemoteEffectiveAccess): RemoteFolderDto {
        requireLogicalId(dto.id)
        dto.parentId?.let { requireLogicalId(it) }
        val name = dto.name?.takeIf { access.allows(RemoteRight.READ_METADATA) && !isLocationLike(it) }
        return dto.copy(name = name)
    }

    /** With metadata off only identity, counts, duration, smart flag and revision remain (FOCUS §94). */
    fun playlist(dto: RemotePlaylistDto, access: RemoteEffectiveAccess): RemotePlaylistDto {
        requireLogicalId(dto.id)
        val described = if (access.allows(RemoteRight.READ_METADATA)) {
            dto
        } else {
            dto.copy(
                name = null,
                description = null,
                createdAtMs = null,
                modifiedAtMs = null,
                source = null,
                syncState = null,
            )
        }
        return described.copy(artwork = dto.artwork?.let { artwork(it, access) })
    }

    fun playlistItem(dto: RemotePlaylistItemDto): RemotePlaylistItemDto {
        requireLogicalId(dto.itemId)
        requireLogicalId(dto.songId)
        return dto
    }

    fun favorite(dto: RemoteFavoriteDto, access: RemoteEffectiveAccess): RemoteFavoriteDto? {
        if (!canSeeFavourites(access)) return null
        requireLogicalId(dto.id)
        return dto
    }

    fun history(dto: RemoteHistoryEntryDto, access: RemoteEffectiveAccess): RemoteHistoryEntryDto? {
        if (!access.allows(RemoteRight.READ_HISTORY)) return null
        requireLogicalId(dto.id)
        requireLogicalId(dto.songId)
        return dto
    }

    fun stats(dto: RemoteStatsDto, access: RemoteEffectiveAccess): RemoteStatsDto? {
        val history = access.allows(RemoteRight.READ_HISTORY)
        val counts = access.allows(RemoteRight.READ_PLAY_STATS)
        if (!history && !counts) return null
        return dto.copy(
            recentSongIds = if (history) dto.recentSongIds else emptyList(),
            topSongIds = if (counts) dto.topSongIds else emptyList(),
            artistPlayCounts = if (counts) dto.artistPlayCounts else emptyMap(),
            genrePlayCounts = if (counts) dto.genrePlayCounts else emptyMap(),
        )
    }

    fun lyrics(dto: RemoteLyricsDto, access: RemoteEffectiveAccess): RemoteLyricsDto? {
        if (!access.allows(RemoteRight.READ_LYRICS)) return null
        requireLogicalId(dto.songId)
        return dto
    }

    private fun artwork(ref: RemoteArtworkRef, access: RemoteEffectiveAccess): RemoteArtworkRef? = ref.takeIf {
        access.allows(RemoteRight.READ_ARTWORK) &&
            RemoteArtworkEntity.fromWireName(it.entity) != null &&
            !isLocationLike(it.id) &&
            !isLocationLike(it.revision)
    }

    private fun lookupIdentity(identity: RemoteLookupIdentity, access: RemoteEffectiveAccess): RemoteLookupIdentity? {
        if (!access.allows(RemoteRight.READ_LOOKUP_IDENTITY)) return null
        return identity.copy(providerIds = identity.providerIds.filter { (key, value) -> !isLocationLike(key) && !isLocationLike(value) })
    }

    private fun canSeeFavourites(access: RemoteEffectiveAccess): Boolean =
        access.allows(RemoteRight.BROWSE_LIBRARY) || access.allows(RemoteRight.EDIT_FAVOURITES)

    private fun Long.visibleIf(visible: Boolean): Long = if (visible) this else 0L

    private fun requireLogicalId(id: String) {
        require(id.isNotBlank() && !isLocationLike(id)) { "Remote IDs must be logical identifiers" }
    }

    /**
     * True for values that look like a filesystem path, drive path, content/file/SAF URI or URL.
     * Logical IDs, provider IDs and revisions never contain path separators: encode artwork revisions
     * as hex or base64url, never standard base64.
     */
    fun isLocationLike(value: String): Boolean {
        val text = value.trim().lowercase()
        return "://" in text ||
            '/' in text ||
            '\\' in text ||
            text.startsWith("content:") ||
            text.startsWith("file:") ||
            (text.length >= 2 && text[1] == ':' && text[0] in 'a'..'z')
    }
}

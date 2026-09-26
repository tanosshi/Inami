package com.tanos.inami.remote.host

import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.model.RemoteSharingSettings
import com.tanos.inami.remote.protocol.RemoteAlbumDto
import com.tanos.inami.remote.protocol.RemoteArtistDto
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteDeviceInfo
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteFavoriteDto
import com.tanos.inami.remote.protocol.RemoteFolderDto
import com.tanos.inami.remote.protocol.RemoteGenreDto
import com.tanos.inami.remote.protocol.RemoteHistoryEntryDto
import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.protocol.RemotePlaylistItemDto
import com.tanos.inami.remote.protocol.RemoteSongDto
import com.tanos.inami.remote.protocol.RemoteStatsDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Device-neutral host gateway (FOCUS §16-17, §186). The Remote server talks only to this interface.
 * Android provides it from its existing local implementations; Windows can provide the same later.
 *
 * Playback, playlists, favourites and lyrics are the host's normal local contracts, so Remote never
 * creates a second player, queue or library. Everything returned here is the full host view: the
 * server must pass it through [RemoteRedactor] for the requesting client before serializing.
 */
interface RemoteHostBackend {
    val identity: RemoteDeviceInfo

    /** What this host can do at all, before sharing settings and per-client permissions (FOCUS §72). */
    val platformCapabilities: StateFlow<RemoteCapabilities>

    /** Host-wide sharing toggles from Remote settings (FOCUS §53). */
    val sharing: StateFlow<RemoteSharingSettings>

    val playback: PlayerController
    val playlists: PlaylistRepository
    val favorites: FavoritesRepository
    val lyrics: LyricsRepository
    val library: RemoteHostLibrarySource
    val artwork: RemoteHostArtworkSource

    /** The online lookups this host can do (G07); null shares none. */
    val providers: RemoteHostProviderSource? get() = null

    /** Moving this host's songs to its recycling bin and back (G08); null offers neither. */
    val fileActions: RemoteHostFileActions? get() = null

    /** Changing this host's song info (G11); null when it has no tag writer. */
    val metadataEditor: RemoteHostMetadataEditor? get() = null

    /** This host's own downloads (G02); null when it can't download. */
    val downloads: RemoteHostDownloads? get() = null
}

/** Writes new song info with the host's own tag editor (G11). [songId] is a host song ID. */
fun interface RemoteHostMetadataEditor {
    suspend fun edit(songId: String, request: com.tanos.inami.remote.protocol.RemoteMetadataEditRequest):
        com.tanos.inami.remote.protocol.RemoteMetadataEditOutcome
}

/** Downloads on the host through its own pipeline (FOCUS §50); files never go to the asking device. */
interface RemoteHostDownloads {
    suspend fun downloads(): List<com.tanos.inami.remote.protocol.RemoteDownloadDto>

    suspend fun download(songIds: List<String>): com.tanos.inami.remote.protocol.RemoteDownloadStartResult
}

/** Which online lookups a host can do (G07): names and kinds only, never keys, accounts or URLs. */
fun interface RemoteHostProviderSource {
    suspend fun providers(): List<com.tanos.inami.remote.protocol.RemoteProviderDto>
}

/** Recycling and restoring a host's songs for devices allowed file actions (G08). IDs are host song IDs. */
interface RemoteHostFileActions {
    /** The songs now in the recycling bin. */
    suspend fun recycle(songIds: List<String>): List<String>

    /** The songs back in the library. */
    suspend fun restore(songIds: List<String>): List<String>
}

/**
 * Keyset-paged, host-side catalog reads for full snapshots and delta fetches (FOCUS §35-37, §87).
 *
 * Never backed by UI paging streams or whole-library flows. Cursors are opaque strings produced by the
 * implementation. Implementations clamp `limit` to [RemoteHostLimits.MAX_PAGE_SIZE] and ID lookups to
 * [RemoteHostLimits.MAX_IDS_PER_LOOKUP]. DTOs must be built with [RemoteHostMappers] or equivalent
 * explicit mapping: never serialize database entities, file paths, content URIs or SAF URIs.
 */
interface RemoteHostLibrarySource {
    /**
     * Structural change signals. The server's change tracker assigns revisions, coalesces bursts
     * (FOCUS §70) and journals them for `/api/v1/sync/changes`.
     */
    val changes: Flow<RemoteHostChange>

    suspend fun songs(cursor: String?, limit: Int): RemoteHostPage<RemoteSongDto>
    suspend fun albums(cursor: String?, limit: Int): RemoteHostPage<RemoteAlbumDto>
    suspend fun artists(cursor: String?, limit: Int): RemoteHostPage<RemoteArtistDto>
    suspend fun genres(cursor: String?, limit: Int): RemoteHostPage<RemoteGenreDto>
    suspend fun folders(cursor: String?, limit: Int): RemoteHostPage<RemoteFolderDto>
    suspend fun playlists(cursor: String?, limit: Int): RemoteHostPage<RemotePlaylistDto>
    suspend fun playlistItems(playlistId: String, cursor: String?, limit: Int): RemoteHostPage<RemotePlaylistItemDto>
    suspend fun favorites(cursor: String?, limit: Int): RemoteHostPage<RemoteFavoriteDto>
    suspend fun history(cursor: String?, limit: Int): RemoteHostPage<RemoteHistoryEntryDto>

    /** Host-side aggregates; the client never downloads raw history to compute Most Played (FOCUS §46). */
    suspend fun stats(limit: Int): RemoteStatsDto

    suspend fun songsByIds(ids: List<String>): List<RemoteSongDto>
    suspend fun albumsByIds(ids: List<String>): List<RemoteAlbumDto>
    suspend fun artistsByIds(ids: List<String>): List<RemoteArtistDto>
    suspend fun genresByIds(ids: List<String>): List<RemoteGenreDto>
    suspend fun foldersByIds(ids: List<String>): List<RemoteFolderDto>
    suspend fun playlistsByIds(ids: List<String>): List<RemotePlaylistDto>
}

data class RemoteHostPage<T>(
    val items: List<T>,
    val nextCursor: String?,
) {
    init {
        require(nextCursor == null || nextCursor.isNotBlank()) { "Next cursor must be null or non-blank" }
    }
}

sealed interface RemoteHostChange {
    val entity: RemoteEntityType

    data class Upserted(override val entity: RemoteEntityType, val ids: Set<String>) : RemoteHostChange

    data class Deleted(override val entity: RemoteEntityType, val ids: Set<String>) : RemoteHostChange

    /** IDs unknown (for example a table-level invalidation): clients must re-snapshot this entity. */
    data class Invalidated(override val entity: RemoteEntityType) : RemoteHostChange
}

/** Artwork by logical entity ID only. Never resolves a caller-supplied path or URL (FOCUS §41). */
interface RemoteHostArtworkSource {
    suspend fun load(entity: RemoteArtworkEntity, id: String, size: RemoteArtworkSize): RemoteHostArtwork?
}

enum class RemoteArtworkEntity(val wireName: String) {
    SONG("song"),
    ALBUM("album"),
    ARTIST("artist"),
    PLAYLIST("playlist"),
    ;

    companion object {
        fun fromWireName(value: String): RemoteArtworkEntity? = entries.firstOrNull { it.wireName == value }
    }
}

/** Surface-appropriate artwork sizes (FOCUS §42). Hosts may return smaller images than requested. */
enum class RemoteArtworkSize(val wireName: String, val maxDimensionPx: Int) {
    SMALL("small", 160),
    MEDIUM("medium", 512),
    LARGE("large", 1_200),
    ;

    companion object {
        fun fromWireName(value: String): RemoteArtworkSize? = entries.firstOrNull { it.wireName == value }

        /**
         * The smallest size that covers an image drawn [displayPx] pixels wide or tall: list rows get SMALL,
         * detail headers MEDIUM, the full player LARGE. Unknown (unbounded) sizes use MEDIUM.
         */
        fun forDisplay(displayPx: Int?): RemoteArtworkSize = when {
            displayPx == null || displayPx <= 0 -> MEDIUM
            displayPx <= SMALL.maxDimensionPx -> SMALL
            displayPx <= MEDIUM.maxDimensionPx -> MEDIUM
            else -> LARGE
        }
    }
}

/** Encoded artwork bytes plus the revision used as its ETag. */
class RemoteHostArtwork(
    val bytes: ByteArray,
    val mimeType: String,
    val revision: String,
) {
    init {
        require(mimeType.startsWith("image/")) { "Artwork MIME type must be an image type" }
        require(revision.isNotBlank()) { "Artwork revision must not be blank" }
    }

    override fun toString(): String = "RemoteHostArtwork(mimeType=$mimeType, size=${bytes.size}, revision=$revision)"
}

object RemoteHostLimits {
    const val DEFAULT_PAGE_SIZE = 250
    const val MAX_PAGE_SIZE = 500
    const val MAX_IDS_PER_LOOKUP = 500
}

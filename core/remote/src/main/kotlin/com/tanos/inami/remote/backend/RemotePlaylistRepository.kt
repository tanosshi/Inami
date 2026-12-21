package com.tanos.inami.remote.backend

import com.tanos.inami.data.CrossSyncDownloadRequest
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncPrimary
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.remote.cache.RemotePlaylistItemCacheEntity
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemotePage
import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.protocol.RemotePlaylistItemDto
import com.tanos.inami.remote.transport.RemotePageRequest
import com.tanos.inami.remote.transport.RemotePlaylistUpdateRequest
import com.tanos.inami.remote.transport.RemoteRequestLimits
import com.tanos.inami.remote.transport.RemoteResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Host-owned playlists (FOCUS §44, §110-111). Reads come from the cache; every mutation is sent to the
 * host with the cached playlist revision and stable item IDs, and each successful host response is
 * stored together with the resulting item list, so the cached revision always describes the cached
 * content. A stale revision (CONFLICT) refreshes that playlist from the host and fails, so edits are
 * never blindly re-applied. YouTube cross-sync, M3U import and custom covers are local features:
 * reads are empty and mutations fail with [RemoteUnsupportedException].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RemotePlaylistRepository(private val context: RemoteBackendContext) : PlaylistRepository {
    private val deviceId get() = context.deviceId
    private val cache get() = context.cache
    private val dao get() = context.dao
    private val transport get() = context.transport
    private val mapper = RemoteDomainMapper(context.deviceId)
    private val mutations = Mutex()

    override fun observePlaylists(): Flow<List<Playlist>> =
        cache.observeCollection(deviceId, RemoteEntityType.PLAYLIST)
            .map { rows -> rows.mapNotNull(mapper::playlist) }
            .flowOn(Dispatchers.Default)

    override fun observePlaylist(playlistId: Long): Flow<Playlist?> =
        observePlaylists().map { playlists -> playlists.firstOrNull { it.id == playlistId } }

    /**
     * Tracks in host order; duplicate occurrences stay separate entries. Follows both membership and
     * the songs themselves, so synced metadata, deletions and late-arriving songs update open lists.
     */
    override fun observePlaylistTracks(playlistId: Long): Flow<List<Song>> =
        context.remoteIdFlow(RemoteEntityType.PLAYLIST, playlistId).flatMapLatest { remoteId ->
            if (remoteId == null) flowOf(emptyList()) else dao.playlistItems(deviceId, remoteId).flatMapLatest(::tracks)
        }.flowOn(Dispatchers.Default)

    // Mutations.

    override suspend fun createPlaylist(name: String): Long = mutate {
        val result = transport.createPlaylist(validName(name)).orThrow()
        cache.putPlaylists(deviceId, listOf(result.playlist))
        cache.row(deviceId, RemoteEntityType.PLAYLIST, result.playlist.id)?.cacheId
            ?: throw RemoteBackendException(RemoteErrorCode.INTERNAL_ERROR)
    }

    override suspend fun renamePlaylist(playlistId: Long, name: String) = mutate {
        val (remoteId, playlist) = cachedPlaylist(playlistId)
        val result = transport.updatePlaylist(remoteId, RemotePlaylistUpdateRequest(playlist.revision, name = validName(name)))
            .checked(remoteId)
        cache.putPlaylists(deviceId, listOf(result.playlist))
    }

    override suspend fun deletePlaylist(playlistId: Long) = mutate {
        val (remoteId, playlist) = cachedPlaylist(playlistId)
        transport.deletePlaylist(remoteId, playlist.revision).checked(remoteId)
        dao.deletePlaylists(deviceId, listOf(remoteId))
        dao.clearPlaylistItems(deviceId, remoteId)
    }

    override suspend fun addToPlaylist(playlistId: Long, songIds: List<Long>) = mutate {
        if (songIds.isEmpty()) return@mutate
        val (remoteId, playlist) = cachedPlaylist(playlistId)
        var items = dao.playlistItems(deviceId, remoteId).first()
        var revision = playlist.revision
        for (batch in context.remoteSongIds(songIds).chunked(RemoteRequestLimits.MAX_BULK_ITEMS)) {
            val result = transport.addPlaylistItems(remoteId, batch, revision).checked(remoteId)
            items = items + result.addedItems.sortedBy { it.position }.map { it.toEntity(remoteId) }
            store(result.playlist, items)
            revision = result.playlist.revision
        }
    }

    /** Removes every occurrence of [songId], addressed by item ID. */
    override suspend fun removeFromPlaylist(playlistId: Long, songId: Long) = mutate {
        val (remoteId, playlist) = cachedPlaylist(playlistId)
        val remoteSongId = context.remoteSongIds(listOf(songId)).single()
        var items = dao.playlistItems(deviceId, remoteId).first()
        val removed = items.filter { it.songId == remoteSongId }.map { it.itemId }
        var revision = playlist.revision
        for (batch in removed.chunked(RemoteRequestLimits.MAX_BULK_ITEMS)) {
            val result = transport.removePlaylistItems(remoteId, batch, revision).checked(remoteId)
            val batchIds = batch.toSet()
            items = items.filter { it.itemId !in batchIds }
            store(result.playlist, items)
            revision = result.playlist.revision
        }
    }

    /**
     * Applies a new song order as item moves carrying the expected revision (FOCUS §110). Duplicate
     * songs keep their occurrence identity in order; the list must be a permutation of the current one.
     */
    override suspend fun reorder(playlistId: Long, orderedSongIds: List<Long>) = mutate {
        val (remoteId, playlist) = cachedPlaylist(playlistId)
        val items = dao.playlistItems(deviceId, remoteId).first()
        val target = targetOrder(items, context.remoteSongIds(orderedSongIds))
        val moves = planMoves(items.map { it.itemId }, target.map { it.itemId })
        if (moves.size > RemoteRequestLimits.MAX_BULK_ITEMS) throw RemoteBackendException(RemoteErrorCode.INVALID_REQUEST)
        val working = items.toMutableList()
        var revision = playlist.revision
        for ((itemId, toIndex) in moves) {
            val result = transport.movePlaylistItem(remoteId, itemId, toIndex, revision).checked(remoteId)
            working.add(toIndex, working.removeAt(working.indexOfFirst { it.itemId == itemId }))
            store(result.playlist, working)
            revision = result.playlist.revision
        }
    }

    override suspend fun setPlaylistCover(playlistId: Long, uri: String?): Unit =
        throw RemoteUnsupportedException("Custom playlist covers")

    override suspend fun importPlaylist(name: String, sourceName: String, m3uContent: String): Pair<Long, PlaylistImportLog> =
        throw RemoteUnsupportedException("Playlist import")

    override suspend fun syncImportedPlaylist(
        name: String,
        sourceName: String,
        m3uContent: String,
        replaceExisting: Boolean,
    ): Pair<Long, PlaylistImportLog> = throw RemoteUnsupportedException("Playlist import")

    override suspend fun syncLinkedPlaylist(
        playlistId: Long,
        m3uContent: String,
        replaceExisting: Boolean,
        firstSync: Boolean,
        syncedAtSec: Long,
    ): PlaylistImportLog = throw RemoteUnsupportedException("Linked playlists")

    // YouTube Music cross-sync belongs to local playlists only.

    override fun observeCrossSyncLinks(): Flow<List<CrossSyncPlaylistLink>> = flowOf(emptyList())

    override fun observeCrossSyncOnlineTracks(localPlaylistId: Long): Flow<List<RemoteTrack>> = flowOf(emptyList())

    override fun observePendingCrossSyncDownloads(playlistId: Long): Flow<List<PendingPlaylistTrack>> = flowOf(emptyList())

    override suspend fun pendingCrossSyncDownloads(): List<PendingPlaylistTrack> = emptyList()

    override suspend fun recordPendingCrossSyncDownload(playlistId: Long, request: CrossSyncDownloadRequest, downloadId: String): Unit =
        throw RemoteUnsupportedException("Playlist downloads")

    override suspend fun markPendingCrossSyncDownloadTerminal(downloadId: String, state: PendingCrossSyncState, errorReason: String?) = Unit

    override suspend fun removePendingCrossSyncDownload(downloadId: String) = Unit

    override suspend fun reconcilePendingCrossSyncDownloads() = Unit

    override fun observeResolvedOnlineTracks(playlistId: Long): Flow<List<RemoteTrack>> = flowOf(emptyList())

    override suspend fun addResolvedOnlineTracks(playlistId: Long, tracks: List<RemoteTrack>): Unit =
        throw RemoteUnsupportedException("Online track resolution")

    override suspend fun clearResolvedOnlineTracks(playlistId: Long) = Unit

    override suspend fun spotifyPlaylistLink(spotifyPlaylistId: String): com.tanos.inami.model.SpotifyPlaylistLink? = null

    override fun observeSpotifyPlaylistLink(localPlaylistId: Long): Flow<com.tanos.inami.model.SpotifyPlaylistLink?> = flowOf(null)

    override suspend fun saveSpotifyPlaylistLink(link: com.tanos.inami.model.SpotifyPlaylistLink) = Unit

    override suspend fun replaceOnlineTrackWithLocal(playlistId: Long, remoteTrackId: String, localSongId: Long): Boolean = false

    override suspend fun replacePendingCrossSyncDownload(
        playlistId: Long,
        remoteTrackId: String,
        localSongId: Long,
        downloadId: String,
    ): Boolean = false

    override suspend fun backfillOnlineTrackArtist(remoteTrackId: String, artist: String) = Unit

    override suspend fun crossSyncLinks(): List<CrossSyncPlaylistLink> = emptyList()

    override suspend fun linkYouTubeMusicPlaylist(
        localPlaylistId: Long,
        remotePlaylistId: String,
        primary: CrossSyncPrimary,
        missingTrackPolicy: CrossSyncMissingTrackPolicy,
        autoLinked: Boolean,
    ): Unit = throw RemoteUnsupportedException("YouTube Music cross-sync")

    override suspend fun unlinkYouTubeMusicPlaylist(localPlaylistId: Long) = Unit

    override suspend fun markYouTubeMusicPlaylistSynced(localPlaylistId: Long, syncedAtSec: Long) = Unit

    override suspend fun recordYouTubeMusicRemoteItems(
        remotePlaylistId: String,
        tracks: List<RemoteTrack>,
        firstLoad: Boolean,
        loadedAtSec: Long,
    ) = Unit

    // Helpers.

    private suspend fun <T> mutate(block: suspend () -> T): T = mutations.withLock {
        context.requireWritable { it.playlistEditing }
        block()
    }

    private suspend fun cachedPlaylist(playlistId: Long): Pair<String, RemotePlaylistDto> {
        val row = cache.rowByCacheId(deviceId, RemoteEntityType.PLAYLIST, playlistId)
            ?: throw RemoteBackendException(RemoteErrorCode.NOT_FOUND)
        val dto = mapper.playlistDto(row) ?: throw RemoteBackendException(RemoteErrorCode.NOT_FOUND)
        return row.remoteId to dto
    }

    /** Authoritative playlist and the item list it describes, stored in one transaction. */
    private suspend fun store(playlist: RemotePlaylistDto, items: List<RemotePlaylistItemCacheEntity>) {
        cache.replacePlaylist(deviceId, playlist,
            items.mapIndexed { index, item -> RemotePlaylistItemDto(item.itemId, item.songId, index) })
    }

    /** A CONFLICT or NOT_FOUND means the cached playlist is stale: refresh it from the host, then fail. */
    private suspend fun <T> RemoteResult<T>.checked(remoteId: String): T = when (this) {
        is RemoteResult.Success -> value
        is RemoteResult.Failure -> {
            if (code == RemoteErrorCode.CONFLICT || code == RemoteErrorCode.NOT_FOUND) refresh(remoteId)
            throw RemoteBackendException(code)
        }
    }

    /** Best effort: on any failure the next sync reconciles the playlist. */
    private suspend fun refresh(remoteId: String) {
        val listed = fetchPages { transport.playlists(it) } ?: return
        val playlist = listed.firstOrNull { it.id == remoteId }
        if (playlist == null) {
            // The complete host listing proves the playlist is gone.
            dao.deletePlaylists(deviceId, listOf(remoteId))
            dao.clearPlaylistItems(deviceId, remoteId)
            return
        }
        val items = fetchPages { transport.playlistItems(remoteId, it) } ?: return
        cache.replacePlaylist(deviceId, playlist, items)
    }

    /** Pages one collection pinned to the first page's revision; null if it cannot be read consistently. */
    private suspend fun <T> fetchPages(fetch: suspend (RemotePageRequest) -> RemoteResult<RemotePage<T>>): List<T>? {
        val rows = mutableListOf<T>()
        var request = RemotePageRequest(limit = RemoteRequestLimits.MAX_PAGE_SIZE)
        repeat(MAX_REFRESH_PAGES) {
            val page = (fetch(request) as? RemoteResult.Success)?.value ?: return null
            rows += page.items
            val next = page.nextCursor ?: return rows
            request = RemotePageRequest(cursor = next, limit = RemoteRequestLimits.MAX_PAGE_SIZE, snapshotRevision = page.snapshotRevision)
        }
        return null
    }

    private fun RemotePlaylistItemDto.toEntity(playlistId: String) =
        RemotePlaylistItemCacheEntity(deviceId, playlistId, itemId, songId, position)

    /** Songs for [items] in item order, re-emitted whenever any of those songs changes in the cache. */
    private fun tracks(items: List<RemotePlaylistItemCacheEntity>): Flow<List<Song>> {
        if (items.isEmpty()) return flowOf(emptyList())
        val parts = items.map { it.songId }.distinct().chunked(RemoteBackendContext.MAX_SQL_IDS)
            .map { dao.observeSongsByRemoteIds(deviceId, it) }
        return combine(parts) { lists ->
            val songs = lists.asList().flatten().associateBy { it.remoteId }
            items.mapNotNull { item -> songs[item.songId]?.let(mapper::song) }
        }
    }

    private fun validName(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > RemoteRequestLimits.MAX_NAME_LENGTH) {
            throw RemoteBackendException(RemoteErrorCode.INVALID_REQUEST)
        }
        return trimmed
    }

    companion object {
        private const val MAX_REFRESH_PAGES = 200

        /**
         * Item order that realises [songIds] over [items]: each song takes the next unused occurrence,
         * so duplicates keep their identity. Fails unless [songIds] is a permutation of the playlist.
         */
        internal fun targetOrder(
            items: List<RemotePlaylistItemCacheEntity>,
            songIds: List<String>,
        ): List<RemotePlaylistItemCacheEntity> {
            if (songIds.size != items.size) throw RemoteBackendException(RemoteErrorCode.INVALID_REQUEST)
            val occurrences = items.groupBy { it.songId }.mapValues { ArrayDeque(it.value) }
            return songIds.map { songId ->
                occurrences[songId]?.removeFirstOrNull() ?: throw RemoteBackendException(RemoteErrorCode.INVALID_REQUEST)
            }
        }

        /**
         * Item moves (itemId, final index) turning [current] into [target]. A single drag is one move;
         * other reorders place each position in turn.
         */
        internal fun planMoves(current: List<String>, target: List<String>): List<Pair<String, Int>> {
            require(current.size == target.size)
            val first = current.indices.firstOrNull { current[it] != target[it] } ?: return emptyList()
            val last = current.indices.last { current[it] != target[it] }
            if (current[first] == target[last] && current.subList(first + 1, last + 1) == target.subList(first, last)) {
                return listOf(current[first] to last)
            }
            if (current[last] == target[first] && current.subList(first, last) == target.subList(first + 1, last + 1)) {
                return listOf(current[last] to first)
            }
            val working = current.toMutableList()
            val moves = mutableListOf<Pair<String, Int>>()
            for (index in target.indices) {
                if (working[index] == target[index]) continue
                val from = working.indexOf(target[index])
                working.add(index, working.removeAt(from))
                moves += target[index] to index
            }
            return moves
        }
    }
}

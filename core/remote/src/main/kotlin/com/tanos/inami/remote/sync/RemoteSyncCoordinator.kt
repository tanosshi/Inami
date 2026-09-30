package com.tanos.inami.remote.sync

import com.tanos.inami.model.RemotePermission
import com.tanos.inami.remote.cache.RemoteCacheStore
import com.tanos.inami.remote.cache.RemoteDeviceCacheEntity
import com.tanos.inami.remote.cache.RemoteSyncStateEntity
import com.tanos.inami.remote.protocol.RemoteAlbumDto
import com.tanos.inami.remote.protocol.RemoteArtistDto
import com.tanos.inami.remote.protocol.RemoteBootstrap
import com.tanos.inami.remote.protocol.RemoteChange
import com.tanos.inami.remote.protocol.RemoteChangeOperation
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteEventEnvelope
import com.tanos.inami.remote.protocol.RemoteEventTypes
import com.tanos.inami.remote.protocol.RemoteFavoriteDto
import com.tanos.inami.remote.protocol.RemoteFolderDto
import com.tanos.inami.remote.protocol.RemoteGenreDto
import com.tanos.inami.remote.protocol.RemoteHistoryEntryDto
import com.tanos.inami.remote.protocol.RemotePage
import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.protocol.RemotePlaylistItemDto
import com.tanos.inami.remote.protocol.RemoteProtocol
import com.tanos.inami.remote.protocol.RemoteSongDto
import com.tanos.inami.remote.transport.RemotePageRequest
import com.tanos.inami.remote.transport.RemoteRequestLimits
import com.tanos.inami.remote.transport.RemoteResult
import com.tanos.inami.remote.transport.RemoteTransport
import com.tanos.inami.remote.transport.map
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Cached collection families, named as they are stored in the cache sync-state table. */
enum class RemoteSyncCollection(val cacheName: String) {
    SONGS("songs"),
    ALBUMS("albums"),
    ARTISTS("artists"),
    GENRES("genres"),
    FOLDERS("folders"),
    PLAYLISTS("playlists"),
    PLAYLIST_ITEMS("playlistItems"),
    FAVORITES("favorites"),
    HISTORY("history"),
}

enum class RemoteSyncAction { NONE, DELTA, SNAPSHOT, SKIPPED }

/** Per-area outcome of one synchronization, keyed by area name (library, playlists, favorites, history, lyrics, artwork). */
data class RemoteSyncSummary(val actions: Map<String, RemoteSyncAction>)

sealed interface RemoteSyncProgress {
    data object Idle : RemoteSyncProgress

    /**
     * A paged snapshot is running (FOCUS §37, §132). [initial] means no usable mirror existed yet
     * ("Syncing <device>…"); otherwise this is a background update of an existing mirror.
     */
    data class Snapshot(
        val collection: RemoteSyncCollection,
        val loaded: Int,
        val total: Long?,
        val initial: Boolean,
    ) : RemoteSyncProgress

    /** Revision delta applied in the background; never blocks the UI. */
    data class Delta(val applied: Int, val toRevision: Long) : RemoteSyncProgress

    data class Failed(val code: RemoteErrorCode) : RemoteSyncProgress
}

/**
 * Keeps one device's Remote cache in step with its host (FOCUS §35-37, §63, §111-112, §132-134).
 *
 * - First connection: paged snapshots pinned to the first page's revision, written page by page so
 *   the mirror becomes usable incrementally, then a delta from the pinned revision catches up on
 *   anything that changed during the snapshot.
 * - Reconnect: same revision transfers nothing; newer revisions fetch `/sync/changes`; a stale or
 *   host-reset revision falls back to a clean re-snapshot. The host always wins.
 * - Access changes: any change to the effective capabilities or permissions (bootstrap or
 *   `permissions.changed`) clears this device's cache and re-snapshots what is now permitted, so
 *   data a revoked grant exposed is never kept and newly shared fields are fetched.
 * - Live events trigger bounded fetches only when their revision is newer than the cache, so
 *   duplicate, replayed and HTTP-then-WebSocket echo events are no-ops.
 * - Playlists, favourites and history are small collections tracked by their own freshness.
 *   Playlist items follow each playlist's own DTO revision; page pins may be global host revisions.
 * - Collections a delta marks dirty are flagged stale before the library revision advances, so a
 *   failed follow-up refresh is retried on the next sync.
 *
 * The coordinator never mutates the host and never queues commands. One instance serves one
 * device; calls are serialized internally.
 */
class RemoteSyncCoordinator(
    private val deviceId: String,
    private val transport: RemoteTransport,
    private val cache: RemoteCacheStore,
    private val clock: () -> Long,
    private val pageSize: Int = RemoteRequestLimits.DEFAULT_PAGE_SIZE,
    private val historyLimit: Int = DEFAULT_HISTORY_LIMIT,
    private val onProgress: (RemoteSyncProgress) -> Unit = {},
    /** Receives artwork file names released when the device cache is cleared, for platform file cleanup. */
    private val onArtworkFilesRemoved: (List<String>) -> Unit = {},
) {
    init {
        require(deviceId.isNotBlank()) { "Device ID must not be blank" }
        require(pageSize in 1..RemoteRequestLimits.MAX_PAGE_SIZE) { "Page size must be between 1 and 500" }
        require(historyLimit > 0) { "History limit must be positive" }
    }

    private val mutex = Mutex()
    private val dao get() = cache.dao
    private val progressState = MutableStateFlow<RemoteSyncProgress>(RemoteSyncProgress.Idle)
    val progress: StateFlow<RemoteSyncProgress> = progressState.asStateFlow()

    private var lastBootstrap: RemoteBootstrap? = null

    /** Drop invalidated on-demand lyrics before a refresh that might fail. */
    suspend fun invalidateCachedLyrics() = mutex.withLock { dao.clearLyrics(deviceId) }

    /** Brings the cache up to [bootstrap]'s revisions. Call after every successful connect/reconnect. */
    suspend fun synchronize(bootstrap: RemoteBootstrap): RemoteResult<RemoteSyncSummary> =
        mutex.withLock { guarded { runSync(bootstrap) } }

    /** Applies one live event; stale and duplicate revisions are ignored. */
    suspend fun onEvent(event: RemoteEventEnvelope): RemoteResult<RemoteSyncSummary> = mutex.withLock {
        guarded {
            val bootstrap = lastBootstrap ?: return@guarded RemoteResult.Success(RemoteSyncSummary(emptyMap()))
            val capabilities = bootstrap.capabilities
            when (event.type) {
                RemoteEventTypes.LIBRARY_REVISION,
                RemoteEventTypes.SONG_CHANGED,
                RemoteEventTypes.SONG_DELETED,
                RemoteEventTypes.ALBUM_CHANGED,
                RemoteEventTypes.ARTIST_CHANGED,
                RemoteEventTypes.GENRE_CHANGED,
                -> single(LIBRARY) { if (capabilities.libraryBrowsing) libraryEvent(event.revision) else skipped() }
                RemoteEventTypes.PLAYLIST_CHANGED,
                RemoteEventTypes.PLAYLIST_DELETED,
                -> single(PLAYLISTS) {
                    if (capabilities.playlistBrowsing) syncPlaylists(event.revision, fromEvent = true) else skipped()
                }
                RemoteEventTypes.FAVOURITES_CHANGED -> single(FAVORITES) {
                    if (capabilities.libraryBrowsing) syncFavorites(event.revision, fromEvent = true) else skipped()
                }
                RemoteEventTypes.HISTORY_CHANGED,
                RemoteEventTypes.STATS_CHANGED,
                -> single(HISTORY) { if (capabilities.history) syncHistory(event.revision, fromEvent = true) else skipped() }
                RemoteEventTypes.LYRICS_CHANGED -> single(LYRICS) {
                    val songId = payloadText(event, "songId")
                    if (songId == null) RemoteResult.Success(RemoteSyncAction.NONE) else refreshLyrics(songId)
                }
                RemoteEventTypes.ARTWORK_CHANGED -> single(ARTWORK) {
                    val changed = invalidateArtwork(payloadText(event, "entity"), payloadText(event, "id"))
                    RemoteResult.Success(if (changed > 0) RemoteSyncAction.DELTA else RemoteSyncAction.NONE)
                }
                RemoteEventTypes.RESYNC_REQUIRED,
                RemoteEventTypes.PERMISSIONS_CHANGED,
                -> {
                    dao.clearLyrics(deviceId)
                    when (val fresh = transport.bootstrap()) {
                        is RemoteResult.Success -> runSync(fresh.value)
                        is RemoteResult.Failure -> fresh
                    }
                }
                else -> RemoteResult.Success(RemoteSyncSummary(emptyMap()))
            }
        }
    }

    // Orchestration.

    private suspend fun runSync(bootstrap: RemoteBootstrap): RemoteResult<RemoteSyncSummary> {
        if (bootstrap.deviceId != deviceId) return RemoteResult.Failure(RemoteErrorCode.INVALID_REQUEST)
        applyAccess(bootstrap)
        lastBootstrap = bootstrap
        dao.putDevice(RemoteDeviceCacheEntity(deviceId, bootstrap.deviceName, bootstrap.platform.name, lastBootstrapMs = clock()))
        val capabilities = bootstrap.capabilities
        val revisions = bootstrap.revisions
        val actions = linkedMapOf<String, RemoteSyncAction>()
        for (area in listOf(LIBRARY, PLAYLISTS, FAVORITES, HISTORY)) {
            val result = when (area) {
                LIBRARY -> if (capabilities.libraryBrowsing) syncLibrary(revisions.library) else skipped()
                PLAYLISTS -> if (capabilities.playlistBrowsing) syncPlaylists(revisions.playlists, fromEvent = false) else skipped()
                FAVORITES -> if (capabilities.libraryBrowsing) syncFavorites(revisions.favorites, fromEvent = false) else skipped()
                else -> if (capabilities.history) syncHistory(revisions.history, fromEvent = false) else skipped()
            }
            when (result) {
                is RemoteResult.Success -> actions[area] = result.value
                is RemoteResult.Failure ->
                    if (result.code == RemoteErrorCode.PERMISSION_DENIED) actions[area] = RemoteSyncAction.SKIPPED else return result
            }
        }
        return RemoteResult.Success(RemoteSyncSummary(actions))
    }

    /**
     * Clears the whole device cache when the effective access differs from the one the cache was
     * built with (FOCUS §63, §94): revoked grants must not leave previously visible data behind, and
     * newly shared fields must be fetched instead of trusting redacted rows.
     */
    private suspend fun applyAccess(bootstrap: RemoteBootstrap) {
        val fingerprint = accessFingerprint(bootstrap)
        val stored = dao.syncState(deviceId, ACCESS_STATE)
        if (stored != null && stored.revision != fingerprint) {
            onArtworkFilesRemoved(cache.clearDevice(deviceId))
        }
        if (stored?.revision != fingerprint) {
            dao.putSync(RemoteSyncStateEntity(deviceId, ACCESS_STATE, revision = fingerprint, complete = true, lastSyncMs = clock()))
        }
    }

    private suspend fun guarded(block: suspend () -> RemoteResult<RemoteSyncSummary>): RemoteResult<RemoteSyncSummary> {
        val result = try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SerializationException) {
            RemoteResult.Failure(RemoteErrorCode.INTERNAL_ERROR)
        } catch (_: IllegalArgumentException) {
            RemoteResult.Failure(RemoteErrorCode.INTERNAL_ERROR)
        } catch (_: IllegalStateException) {
            RemoteResult.Failure(RemoteErrorCode.INTERNAL_ERROR)
        }
        report(if (result is RemoteResult.Failure) RemoteSyncProgress.Failed(result.code) else RemoteSyncProgress.Idle)
        return result
    }

    private suspend fun single(
        area: String,
        step: suspend () -> RemoteResult<RemoteSyncAction>,
    ): RemoteResult<RemoteSyncSummary> = when (val result = step()) {
        is RemoteResult.Success -> RemoteResult.Success(RemoteSyncSummary(mapOf(area to result.value)))
        is RemoteResult.Failure ->
            if (result.code == RemoteErrorCode.PERMISSION_DENIED) {
                RemoteResult.Success(RemoteSyncSummary(mapOf(area to RemoteSyncAction.SKIPPED)))
            } else {
                result
            }
    }

    // Library: songs, albums, artists, genres and folders share the library revision.

    private suspend fun syncLibrary(serverRevision: Long): RemoteResult<RemoteSyncAction> =
        when (val plan = RevisionSyncPlanner.plan(cachedLibraryRevision(), serverRevision)) {
            RevisionSyncPlan.NoOp -> RemoteResult.Success(RemoteSyncAction.NONE)
            is RevisionSyncPlan.Delta -> deltaOrResnapshot(plan.afterRevision)
            is RevisionSyncPlan.FullSnapshot -> snapshotLibrary()
        }

    private suspend fun libraryEvent(revision: Long?): RemoteResult<RemoteSyncAction> {
        // Without a completed mirror the next synchronize() performs the initial snapshot.
        val cached = cachedLibraryRevision() ?: return RemoteResult.Success(RemoteSyncAction.NONE)
        if (revision != null && !RevisionSyncPlanner.shouldApply(revision, cached)) {
            return RemoteResult.Success(RemoteSyncAction.NONE)
        }
        return deltaOrResnapshot(cached)
    }

    private suspend fun deltaOrResnapshot(afterRevision: Long): RemoteResult<RemoteSyncAction> =
        when (val delta = applyLibraryDelta(afterRevision)) {
            is RemoteResult.Failure ->
                if (delta.code == RemoteErrorCode.FULL_RESYNC_REQUIRED) snapshotLibrary() else delta
            is RemoteResult.Success -> RemoteResult.Success(RemoteSyncAction.DELTA)
        }

    private suspend fun snapshotLibrary(): RemoteResult<RemoteSyncAction> {
        val initial = cachedLibraryRevision() == null && dao.songCount(deviceId) == 0
        repeat(MAX_FULL_ATTEMPTS) {
            val pins = mutableListOf<Long>()
            for (collection in LIBRARY_COLLECTIONS) {
                val pinned = snapshotCatalog(collection, initial)
                when (pinned) {
                    is RemoteResult.Success -> pins += pinned.value
                    is RemoteResult.Failure -> return pinned
                }
            }
            // Catch up on everything that changed while the pinned pages were fetched (FOCUS §36).
            when (val delta = applyLibraryDelta(pins.min())) {
                is RemoteResult.Success -> return RemoteResult.Success(RemoteSyncAction.SNAPSHOT)
                is RemoteResult.Failure -> if (delta.code != RemoteErrorCode.FULL_RESYNC_REQUIRED) return delta
            }
        }
        return RemoteResult.Failure(RemoteErrorCode.FULL_RESYNC_REQUIRED)
    }

    private suspend fun snapshotCatalog(collection: RemoteSyncCollection, initial: Boolean): RemoteResult<Long> =
        when (collection) {
                    RemoteSyncCollection.SONGS -> snapshot<RemoteSongDto>(collection, collection.cacheName, initial,
                        fetch = { transport.songs(it) }, store = { cache.putSongs(deviceId, it) }, seenId = { it.id })
                    RemoteSyncCollection.ALBUMS -> snapshot<RemoteAlbumDto>(collection, collection.cacheName, initial,
                        fetch = { transport.albums(it) }, store = { cache.putAlbums(deviceId, it) }, seenId = { it.id })
                    RemoteSyncCollection.ARTISTS -> snapshot<RemoteArtistDto>(collection, collection.cacheName, initial,
                        fetch = { transport.artists(it) }, store = { cache.putArtists(deviceId, it) }, seenId = { it.id })
                    RemoteSyncCollection.GENRES -> snapshot<RemoteGenreDto>(collection, collection.cacheName, initial,
                        fetch = { transport.genres(it) }, store = { cache.putGenres(deviceId, it) }, seenId = { it.id })
                    else -> snapshot<RemoteFolderDto>(collection, collection.cacheName, initial,
                        fetch = { transport.folders(it) }, store = { cache.putFolders(deviceId, it) }, seenId = { it.id })
                }

    /** Completed revision of the library mirror, or null when any library collection is missing or mid-snapshot. */
    private suspend fun cachedLibraryRevision(): Long? {
        var minimum: Long? = null
        for (collection in LIBRARY_COLLECTIONS) {
            val state = completedState(collection.cacheName) ?: return null
            minimum = minOf(minimum ?: state.revision, state.revision)
        }
        return minimum
    }

    /** Collections a delta touched without enough data to apply locally. */
    private class DirtySet {
        val collections = mutableSetOf<RemoteSyncCollection>()

        /** Playlists whose items changed; their item snapshots are flagged stale before the checkpoint. */
        val playlistItems = mutableSetOf<String>()
        val lyrics = mutableSetOf<String>()

        /** Playlist rows changed: compare item freshness with the new DTO revisions (durable by itself). */
        var checkPlaylistItems = false

        fun isEmpty() = collections.isEmpty() && playlistItems.isEmpty() && lyrics.isEmpty() && !checkPlaylistItems
    }

    private suspend fun applyLibraryDelta(afterRevision: Long): RemoteResult<Unit> {
        var cursor = afterRevision
        var applied = 0
        val dirty = DirtySet()
        repeat(MAX_DELTA_ROUNDS) {
            val changes = when (val result = transport.changes(cursor, RemoteRequestLimits.DEFAULT_CHANGES_LIMIT)) {
                is RemoteResult.Success -> result.value
                is RemoteResult.Failure -> return result
            }
            if (changes.fullResyncRequired || changes.fromRevision != cursor) {
                return RemoteResult.Failure(RemoteErrorCode.FULL_RESYNC_REQUIRED)
            }
            if (!applyChanges(changes.changes, dirty)) return RemoteResult.Failure(RemoteErrorCode.FULL_RESYNC_REQUIRED)
            applied += changes.changes.size
            // Stale flags are durable before the checkpoint moves, so failed refreshes are retried later.
            persistDirty(dirty)
            markLibraryRevision(changes.toRevision)
            report(RemoteSyncProgress.Delta(applied, changes.toRevision))
            if (changes.nextCursor == null) {
                return refreshDirty(dirty)
            }
            if (changes.toRevision <= cursor) return RemoteResult.Failure(RemoteErrorCode.INVALID_REQUEST)
            cursor = changes.toRevision
        }
        return RemoteResult.Failure(RemoteErrorCode.INVALID_REQUEST)
    }

    private suspend fun markLibraryRevision(revision: Long) {
        val now = clock()
        for (collection in LIBRARY_COLLECTIONS) {
            val state = completedState(collection.cacheName) ?: continue
            if (revision > state.revision) dao.putSync(state.copy(revision = revision, lastSyncMs = now))
        }
    }

    /**
     * Applies host changes in order, batching consecutive rows of the same entity and operation.
     * Returns false when a library change cannot be applied faithfully; the caller then re-snapshots.
     */
    private suspend fun applyChanges(changes: List<RemoteChange>, dirty: DirtySet): Boolean {
        var start = 0
        while (start < changes.size) {
            val head = changes[start]
            var end = start
            while (end + 1 < changes.size &&
                changes[end + 1].entity == head.entity &&
                changes[end + 1].operation == head.operation
            ) {
                end++
            }
            if (!applyBatch(head.entity, head.operation, changes.subList(start, end + 1), dirty)) return false
            start = end + 1
        }
        return true
    }

    private suspend fun applyBatch(
        entity: RemoteEntityType,
        operation: RemoteChangeOperation,
        batch: List<RemoteChange>,
        dirty: DirtySet,
    ): Boolean {
        val ids = batch.map { it.id }
        // Small-collection markers may arrive without payloads (FOCUS §70): refresh those collections only.
        // A marker ID of "*" invalidates the whole area.
        val marker = WILDCARD_ID in ids || (operation == RemoteChangeOperation.UPSERT && batch.any { it.payload == null })
        if (marker) {
            val collection = when (entity) {
                RemoteEntityType.SONG -> RemoteSyncCollection.SONGS
                RemoteEntityType.ALBUM -> RemoteSyncCollection.ALBUMS
                RemoteEntityType.ARTIST -> RemoteSyncCollection.ARTISTS
                RemoteEntityType.GENRE -> RemoteSyncCollection.GENRES
                RemoteEntityType.FOLDER -> RemoteSyncCollection.FOLDERS
                else -> null
            }
            if (collection != null) {
                dirty.collections += collection
                return true
            }
        }
        when (entity) {
            RemoteEntityType.FAVORITE -> {
                dirty.collections += RemoteSyncCollection.FAVORITES
                return true
            }
            RemoteEntityType.STATS -> {
                dirty.collections += RemoteSyncCollection.HISTORY
                return true
            }
            RemoteEntityType.PLAYLIST_ITEM -> {
                markPlaylistItemsDirty(ids, dirty)
                return true
            }
            RemoteEntityType.LYRICS -> {
                // Lyrics are an on-demand cache: a whole-area marker drops it, others refresh cached songs.
                if (WILDCARD_ID in ids) dao.clearLyrics(deviceId) else dirty.lyrics += ids
                return true
            }
            RemoteEntityType.ARTWORK -> {
                if (WILDCARD_ID in ids) {
                    invalidateArtwork(null, null)
                } else {
                    ids.forEach { id ->
                        val entityName = id.substringBefore(':', missingDelimiterValue = "").takeIf { it.isNotEmpty() }
                        invalidateArtwork(entityName, id.substringAfter(':'))
                    }
                }
                return true
            }
            RemoteEntityType.PROVIDER -> return true
            RemoteEntityType.HISTORY -> if (marker) {
                dirty.collections += RemoteSyncCollection.HISTORY
                return true
            }
            RemoteEntityType.PLAYLIST -> if (marker) {
                dirty.collections += RemoteSyncCollection.PLAYLISTS
                markPlaylistItemsDirty(ids, dirty)
                return true
            }
            else -> Unit
        }
        if (operation == RemoteChangeOperation.DELETE) {
            when (entity) {
                RemoteEntityType.SONG -> dao.deleteSongs(deviceId, ids)
                RemoteEntityType.ALBUM -> dao.deleteAlbums(deviceId, ids)
                RemoteEntityType.ARTIST -> dao.deleteArtists(deviceId, ids)
                RemoteEntityType.GENRE -> dao.deleteGenres(deviceId, ids)
                RemoteEntityType.FOLDER -> dao.deleteFolders(deviceId, ids)
                RemoteEntityType.PLAYLIST -> {
                    dao.deletePlaylists(deviceId, ids)
                    ids.forEach { dao.clearPlaylistItems(deviceId, it) }
                }
                RemoteEntityType.HISTORY -> dao.deleteHistorys(deviceId, ids)
                else -> return false
            }
            return true
        }
        return when (entity) {
            RemoteEntityType.SONG -> decodeAll(batch, RemoteSongDto.serializer(), { it.id })?.let { cache.putSongs(deviceId, it) } != null
            RemoteEntityType.ALBUM -> decodeAll(batch, RemoteAlbumDto.serializer(), { it.id })?.let { cache.putAlbums(deviceId, it) } != null
            RemoteEntityType.ARTIST -> decodeAll(batch, RemoteArtistDto.serializer(), { it.id })?.let { cache.putArtists(deviceId, it) } != null
            RemoteEntityType.GENRE -> decodeAll(batch, RemoteGenreDto.serializer(), { it.id })?.let { cache.putGenres(deviceId, it) } != null
            RemoteEntityType.FOLDER -> decodeAll(batch, RemoteFolderDto.serializer(), { it.id })?.let { cache.putFolders(deviceId, it) } != null
            RemoteEntityType.HISTORY ->
                decodeAll(batch, RemoteHistoryEntryDto.serializer(), { it.id })?.let { cache.putHistory(deviceId, it) } != null
            RemoteEntityType.PLAYLIST -> {
                val playlists = decodeAll(batch, RemotePlaylistDto.serializer(), { it.id }) ?: return false
                cache.putPlaylists(deviceId, playlists)
                dirty.checkPlaylistItems = true
                true
            }
            else -> false
        }
    }

    /**
     * Item markers carry a playlist ID ("*" for every playlist); unknown playlists fall back to
     * re-listing playlists, whose DTO revisions then decide which items to fetch.
     */
    private suspend fun markPlaylistItemsDirty(ids: List<String>, dirty: DirtySet) {
        for (id in ids) {
            when {
                id == WILDCARD_ID -> {
                    dirty.collections += RemoteSyncCollection.PLAYLISTS
                    dirty.playlistItems += playlistRevisions().keys
                }
                cache.row(deviceId, RemoteEntityType.PLAYLIST, id) != null -> dirty.playlistItems += id
                else -> dirty.collections += RemoteSyncCollection.PLAYLISTS
            }
        }
    }

    /** Decodes every UPSERT payload; null if any payload is missing, malformed or for another ID. */
    private fun <T> decodeAll(batch: List<RemoteChange>, serializer: KSerializer<T>, idOf: (T) -> String): List<T>? =
        batch.map { change ->
            val payload = change.payload ?: return null
            val value = try {
                RemoteProtocol.json.decodeFromJsonElement(serializer, payload)
            } catch (_: SerializationException) {
                return null
            } catch (_: IllegalArgumentException) {
                return null
            }
            if (idOf(value) != change.id) return null
            value
        }

    private suspend fun persistDirty(dirty: DirtySet) {
        dirty.collections.forEach { markStale(it.cacheName) }
        dirty.playlistItems.forEach { markStale(playlistItemsName(it)) }
        // Cached lyrics that must be re-fetched: a negative revision marks them stale until refreshed.
        for (songId in dirty.lyrics) {
            val cached = dao.lyrics(deviceId, songId).first() ?: continue
            if (cached.revision >= 0) dao.putLyrics(cached.copy(revision = STALE_LYRICS_REVISION))
        }
    }

    private suspend fun markStale(name: String) {
        val state = dao.syncState(deviceId, name) ?: return
        if (state.complete) dao.putSync(state.copy(complete = false))
    }

    private suspend fun refreshDirty(dirty: DirtySet): RemoteResult<Unit> {
        if (dirty.isEmpty()) return RemoteResult.Success(Unit)
        val capabilities = lastBootstrap?.capabilities ?: return RemoteResult.Success(Unit)
        if (capabilities.libraryBrowsing) {
            for (collection in LIBRARY_COLLECTIONS.filter { it in dirty.collections }) {
                val result = snapshotCatalog(collection, initial = false)
                if (result is RemoteResult.Failure) return result
            }
        }
        if (capabilities.playlistBrowsing) {
            if (RemoteSyncCollection.PLAYLISTS in dirty.collections) {
                blockingFailure(syncPlaylists(null, fromEvent = true))?.let { return it }
            } else if (dirty.playlistItems.isNotEmpty() || dirty.checkPlaylistItems) {
                blockingFailure(syncPlaylistItems(dirty.playlistItems))?.let { return it }
            }
        }
        if (RemoteSyncCollection.FAVORITES in dirty.collections && capabilities.libraryBrowsing) {
            blockingFailure(syncFavorites(null, fromEvent = true))?.let { return it }
        }
        if (RemoteSyncCollection.HISTORY in dirty.collections && capabilities.history) {
            blockingFailure(syncHistory(null, fromEvent = true))?.let { return it }
        }
        for (songId in dirty.lyrics) {
            blockingFailure(refreshLyrics(songId))?.let { return it }
        }
        return RemoteResult.Success(Unit)
    }

    // Small collections tracked by their own freshness.

    private suspend fun syncPlaylists(serverRevision: Long?, fromEvent: Boolean): RemoteResult<RemoteSyncAction> {
        var action = RemoteSyncAction.NONE
        if (!isUpToDate(RemoteSyncCollection.PLAYLISTS.cacheName, serverRevision, fromEvent)) {
            val before = playlistRevisions()
            val listed = snapshot<RemotePlaylistDto>(RemoteSyncCollection.PLAYLISTS, RemoteSyncCollection.PLAYLISTS.cacheName,
                initial = before.isEmpty(),
                fetch = { transport.playlists(it) }, store = { cache.putPlaylists(deviceId, it) }, seenId = { it.id })
            if (listed is RemoteResult.Failure) return listed
            val after = playlistRevisions()
            (before.keys - after.keys).forEach { dao.clearPlaylistItems(deviceId, it) }
            action = RemoteSyncAction.SNAPSHOT
        }
        // Items follow each playlist's own revision, including resumes of interrupted item snapshots.
        return when (val items = syncPlaylistItems(null)) {
            is RemoteResult.Failure -> items
            is RemoteResult.Success ->
                RemoteResult.Success(if (action == RemoteSyncAction.NONE && items.value) RemoteSyncAction.DELTA else action)
        }
    }

    /**
     * Re-snapshots items of playlists whose cached DTO revision differs from the revision their items
     * were fetched at, or of [force]d playlists. Returns whether anything was fetched.
     */
    private suspend fun syncPlaylistItems(force: Set<String>?): RemoteResult<Boolean> {
        var fetched = false
        for ((playlistId, revision) in playlistRevisions()) {
            val name = playlistItemsName(playlistId)
            val state = completedState(name)
            val forced = force != null && playlistId in force
            if (!forced && state != null && state.revision == revision) continue
            val items = snapshot<RemotePlaylistItemDto>(RemoteSyncCollection.PLAYLIST_ITEMS, name,
                initial = dao.syncState(deviceId, name) == null,
                fetch = { transport.playlistItems(playlistId, it) },
                store = { cache.putPlaylistItems(deviceId, playlistId, it) },
                seenId = { it.itemId })
            if (items is RemoteResult.Failure) return items
            // Page pins may be global host revisions; item freshness follows the playlist's own revision.
            dao.syncState(deviceId, name)?.let { dao.putSync(it.copy(revision = revision)) }
            fetched = true
        }
        return RemoteResult.Success(fetched)
    }

    private suspend fun syncFavorites(serverRevision: Long?, fromEvent: Boolean): RemoteResult<RemoteSyncAction> {
        val name = RemoteSyncCollection.FAVORITES.cacheName
        if (isUpToDate(name, serverRevision, fromEvent)) return RemoteResult.Success(RemoteSyncAction.NONE)
        return snapshot<RemoteFavoriteDto>(RemoteSyncCollection.FAVORITES, name, initial = dao.syncState(deviceId, name) == null,
            fetch = { transport.favorites(it) },
            store = { cache.putFavorites(deviceId, it) },
            seenId = { favoriteKey(it) },
        ).map { RemoteSyncAction.SNAPSHOT }
    }

    /** Recent history only, strictly bounded by [historyLimit] (FOCUS §46); aggregates come from host stats. */
    private suspend fun syncHistory(serverRevision: Long?, fromEvent: Boolean): RemoteResult<RemoteSyncAction> {
        val name = RemoteSyncCollection.HISTORY.cacheName
        if (isUpToDate(name, serverRevision, fromEvent)) return RemoteResult.Success(RemoteSyncAction.NONE)
        val history = snapshot<RemoteHistoryEntryDto>(RemoteSyncCollection.HISTORY, name,
            initial = dao.syncState(deviceId, name) == null,
            fetch = { transport.history(it) },
            store = { cache.putHistory(deviceId, it) },
            seenId = { it.id },
            maxItems = historyLimit,
        )
        if (history is RemoteResult.Failure) return history
        when (val stats = transport.stats()) {
            is RemoteResult.Success -> cache.putStats(deviceId, stats.value)
            is RemoteResult.Failure ->
                if (stats.code == RemoteErrorCode.PERMISSION_DENIED) {
                    // Statistics sharing can be turned off without a capability change: drop what is no longer shared.
                    dao.clearStats(deviceId)
                } else {
                    // History and stats refresh together: keep history stale so the next sync retries both.
                    markStale(name)
                    return stats
                }
        }
        return RemoteResult.Success(RemoteSyncAction.SNAPSHOT)
    }

    /** Only lyrics this device already cached are refreshed; others load on demand. */
    private suspend fun refreshLyrics(songId: String): RemoteResult<RemoteSyncAction> {
        if (songId == WILDCARD_ID) {
            dao.clearLyrics(deviceId)
            return RemoteResult.Success(RemoteSyncAction.DELTA)
        }
        if (songId.isBlank() || dao.lyrics(deviceId, songId).first() == null) return RemoteResult.Success(RemoteSyncAction.NONE)
        // Invalidation withdraws stale content immediately, even if fetching its replacement fails.
        dao.deleteLyrics(deviceId, songId)
        return when (val lyrics = transport.lyrics(songId)) {
            is RemoteResult.Success -> {
                cache.putLyrics(deviceId, lyrics.value)
                RemoteResult.Success(RemoteSyncAction.DELTA)
            }
            is RemoteResult.Failure ->
                if (lyrics.code == RemoteErrorCode.NOT_FOUND) RemoteResult.Success(RemoteSyncAction.NONE) else lyrics
        }
    }

    /**
     * Marks cached artwork index rows stale so the artwork repository re-fetches them on next use.
     * A null [id] invalidates every artwork row of the device. Returns the number of rows marked.
     */
    private suspend fun invalidateArtwork(entity: String?, id: String?): Int {
        var marked = 0
        for (row in dao.artwork(deviceId)) {
            val matches = id == null || (row.remoteId == id && (entity == null || row.entity.equals(entity, ignoreCase = true)))
            if (matches && (row.revision != STALE_ARTWORK_REVISION || row.etag != null)) {
                dao.putArtwork(row.copy(revision = STALE_ARTWORK_REVISION, etag = null))
                marked++
            }
        }
        return marked
    }

    // Snapshot engine.

    /**
     * Pages one collection into the cache pinned to the first page's revision. Rows are written page
     * by page (usable immediately); rows that vanished on the host are pruned only when the snapshot
     * completes. [maxItems] bounds both the requested page sizes and the stored rows. Returns the pin.
     */
    private suspend fun <T> snapshot(
        collection: RemoteSyncCollection,
        cacheName: String,
        initial: Boolean,
        fetch: suspend (RemotePageRequest) -> RemoteResult<RemotePage<T>>,
        store: suspend (List<T>) -> Unit,
        seenId: (T) -> String,
        maxItems: Int? = null,
    ): RemoteResult<Long> {
        attempts@ for (attempt in 1..MAX_SNAPSHOT_ATTEMPTS) {
            var request = RemotePageRequest(limit = pageLimit(maxItems, loaded = 0))
            var pinned: Long? = null
            var loaded = 0
            var pages = 0
            while (true) {
                val page = when (val result = fetch(request)) {
                    is RemoteResult.Success -> result.value
                    is RemoteResult.Failure ->
                        if (result.code == RemoteErrorCode.FULL_RESYNC_REQUIRED && pinned != null) continue@attempts else return result
                }
                val pin = pinned ?: page.snapshotRevision.also {
                    dao.beginSnapshot(deviceId, cacheName, it)
                    pinned = it
                }
                if (!RevisionSyncPlanner.isSnapshotPageConsistent(pin, page.snapshotRevision)) continue@attempts
                val remaining = maxItems?.minus(loaded)
                val items = if (remaining != null && page.items.size > remaining) page.items.take(remaining) else page.items
                store(items)
                loaded += items.size
                val stop = maxItems != null && loaded >= maxItems
                val next = if (stop) null else page.nextCursor
                dao.recordSnapshotPage(deviceId, cacheName, items.map(seenId), next)
                report(RemoteSyncProgress.Snapshot(collection, loaded, page.total, initial))
                if (next == null) {
                    dao.finishSnapshot(deviceId, cacheName, clock())
                    return RemoteResult.Success(pin)
                }
                if (next == request.cursor || ++pages >= MAX_PAGES) return RemoteResult.Failure(RemoteErrorCode.INVALID_REQUEST)
                request = RemotePageRequest(cursor = next, limit = pageLimit(maxItems, loaded), snapshotRevision = pin)
            }
        }
        return RemoteResult.Failure(RemoteErrorCode.FULL_RESYNC_REQUIRED)
    }

    private fun pageLimit(maxItems: Int?, loaded: Int): Int =
        if (maxItems == null) pageSize else minOf(pageSize, maxItems - loaded).coerceAtLeast(1)

    // Helpers.

    private suspend fun completedState(name: String): RemoteSyncStateEntity? =
        dao.syncState(deviceId, name)?.takeIf { it.complete && it.snapshotRevision == null }

    /**
     * Bootstrap checks require an exact revision match (a lower host revision means a host reset:
     * the host wins). Event checks only react to newer revisions, so duplicates and echoes are no-ops.
     * A null revision always refreshes; stale-flagged collections are never up to date.
     */
    private suspend fun isUpToDate(name: String, serverRevision: Long?, fromEvent: Boolean): Boolean {
        val state = completedState(name) ?: return false
        if (serverRevision == null) return false
        return if (fromEvent) !RevisionSyncPlanner.shouldApply(serverRevision, state.revision) else serverRevision == state.revision
    }

    private suspend fun playlistRevisions(): Map<String, Long> =
        cache.observeCollection(deviceId, RemoteEntityType.PLAYLIST).first().associate { row ->
            row.remoteId to RemoteProtocol.json.decodeFromString(RemotePlaylistDto.serializer(), row.payload).revision
        }

    private fun payloadText(event: RemoteEventEnvelope, key: String): String? =
        ((event.payload as? JsonObject)?.get(key) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun report(progress: RemoteSyncProgress) {
        progressState.value = progress
        onProgress(progress)
    }

    private fun skipped(): RemoteResult<RemoteSyncAction> = RemoteResult.Success(RemoteSyncAction.SKIPPED)

    /** Permission-denied areas are skipped; any other failure stops the sync. */
    private fun blockingFailure(result: RemoteResult<*>): RemoteResult.Failure? =
        (result as? RemoteResult.Failure)?.takeIf { it.code != RemoteErrorCode.PERMISSION_DENIED }

    companion object {
        const val DEFAULT_HISTORY_LIMIT = 500
        const val LIBRARY = "library"
        const val PLAYLISTS = "playlists"
        const val FAVORITES = "favorites"
        const val HISTORY = "history"
        const val LYRICS = "lyrics"
        const val ARTWORK = "artwork"

        /** Artwork index rows with this revision (and no ETag) must be re-fetched by the artwork repository. */
        const val STALE_ARTWORK_REVISION = ""

        /** Cached lyrics with this revision are stale and must be re-fetched before use. */
        const val STALE_LYRICS_REVISION = -1L

        /** Sync-state row holding the fingerprint of the access the cache was built with. */
        internal const val ACCESS_STATE = "access"

        /** Journal marker ID meaning "the whole area changed". */
        private const val WILDCARD_ID = "*"

        private const val MAX_FULL_ATTEMPTS = 2
        private const val MAX_SNAPSHOT_ATTEMPTS = 3
        private const val MAX_DELTA_ROUNDS = 1_000
        private const val MAX_PAGES = 10_000

        private val LIBRARY_COLLECTIONS = listOf(
            RemoteSyncCollection.SONGS,
            RemoteSyncCollection.ALBUMS,
            RemoteSyncCollection.ARTISTS,
            RemoteSyncCollection.GENRES,
            RemoteSyncCollection.FOLDERS,
        )

        fun playlistItemsName(playlistId: String): String = "${RemoteSyncCollection.PLAYLIST_ITEMS.cacheName}:$playlistId"

        /** Seen-ID format the cache uses to prune favourites. */
        fun favoriteKey(favorite: RemoteFavoriteDto): String = "${favorite.entity}:${favorite.id}"

        /** Permissions that change what catalog data the host sends; command-only grants never clear the cache. */
        private val DATA_PERMISSIONS = setOf(RemotePermission.LIBRARY_BROWSE, RemotePermission.LISTENING_HISTORY)

        /**
         * Stable 64-bit FNV-1a fingerprint of the capabilities and grants that shape cached data.
         * Playback, queue and command-only changes do not force a re-snapshot of the catalog.
         */
        internal fun accessFingerprint(bootstrap: RemoteBootstrap): Long {
            val capabilities = bootstrap.capabilities
            val text = listOf(
                capabilities.libraryBrowsing,
                capabilities.playlistBrowsing,
                capabilities.metadata,
                capabilities.history,
                capabilities.lyrics,
                capabilities.artwork,
            ).joinToString(",") + "|" +
                bootstrap.permissions.granted.filter { it in DATA_PERMISSIONS }.map { it.name }.sorted().joinToString(",")
            var hash = FNV_OFFSET
            for (byte in text.encodeToByteArray()) {
                hash = hash xor (byte.toLong() and 0xff)
                hash *= FNV_PRIME
            }
            return hash
        }

        private const val FNV_OFFSET = -3750763034362895579L
        private const val FNV_PRIME = 1099511628211L
    }
}

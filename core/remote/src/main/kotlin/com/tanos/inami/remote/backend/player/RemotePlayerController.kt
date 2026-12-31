package com.tanos.inami.remote.backend.player

import com.tanos.inami.data.PlayerController
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.backend.RemoteDomainMapper
import com.tanos.inami.remote.backend.RemoteUris
import com.tanos.inami.remote.cache.RemoteFavoriteCacheEntity
import com.tanos.inami.remote.cache.RemoteSongCacheEntity
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteEventEnvelope
import com.tanos.inami.remote.protocol.RemoteEventTypes
import com.tanos.inami.remote.protocol.RemotePlaybackSnapshot
import com.tanos.inami.remote.protocol.RemoteProtocol
import com.tanos.inami.remote.protocol.RemoteQueueSnapshot
import com.tanos.inami.remote.protocol.RemoteRepeatMode
import com.tanos.inami.remote.sync.RemotePositionInterpolator
import com.tanos.inami.remote.sync.RemotePositionSnapshot
import com.tanos.inami.remote.transport.RemoteConnectionState
import com.tanos.inami.remote.transport.RemoteFavoriteEntity
import com.tanos.inami.remote.transport.RemotePlayItemRequest
import com.tanos.inami.remote.transport.RemoteRequestLimits
import com.tanos.inami.remote.transport.RemoteResult
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/**
 * [PlayerController] for a Remote device: the host player is the only player (FOCUS §11, §32-34).
 *
 * - Host state (playback snapshot + queue) comes from bootstrap, `playback.*` / `queue.changed`
 *   events and command responses; older revisions, duplicates and echoes are ignored. Responses that
 *   arrive after the connection was lost are dropped, so they never restart the position clock.
 * - [state] is derived reactively from that host state and the device cache: queue songs, the
 *   host's current-song metadata (which wins over an older cached row) and favourites update as
 *   soon as sync writes them. Songs the cache does not hold (playback-only grants) get stable
 *   negative IDs that [hostSongId] resolves.
 * - Position is interpolated locally between host updates, snaps on every authoritative update and
 *   freezes while disconnected (FOCUS §137).
 * - Commands run one at a time. Queue edits capture the item and queue revision the user saw when
 *   they were issued; a CONFLICT refreshes instead of re-applying. Nothing is sent while
 *   disconnected or reconnecting, nothing is queued for later and there is no local fallback
 *   (FOCUS §138); rejections are reported on [errors].
 * - Radio, stream re-resolution and pending stream queues are local-player features and do nothing.
 *
 * Never touches a local [PlayerController]. [release] cancels all work. Queue snapshots carry the
 * host's actual occurrence order for [PlaybackState.playOrder]; older hosts fall back to list order.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RemotePlayerController(
    private val context: RemoteBackendContext,
    initialPlayback: RemotePlaybackSnapshot? = null,
    private val events: Flow<RemoteEventEnvelope> = context.transport.events,
    /** Should be the platform's elapsed-realtime clock so [PlaybackPositionState] samples compare with local ones. */
    private val monotonicClockMs: () -> Long = defaultMonotonicClock(),
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val positionTickMs: Long = DEFAULT_POSITION_TICK_MS,
) : PlayerController {
    /** Host state, the interpolator and the connection epoch are only touched on this dispatcher. */
    private val confined = dispatcher.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + confined)
    private val transport get() = context.transport
    private val dao get() = context.dao
    private val mapper = RemoteDomainMapper(context.deviceId)
    private val interpolator = RemotePositionInterpolator(monotonicClockMs)
    private val commands = Channel<suspend () -> Unit>(MAX_PENDING_COMMANDS)
    private val hostView = MutableStateFlow(HostView())

    /** The host state behind the currently published [state]; queue indices from the UI refer to it. */
    private val shownView = MutableStateFlow(HostView())
    private val connected = MutableStateFlow(isConnected())
    private val positionFlow = MutableStateFlow(PlaybackPositionState())
    private val errorFlow = MutableSharedFlow<RemotePlayerError>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** The kind of the command the loop is running; only read and written by the command loop. */
    private var running = RemoteCommandKind.PLAYBACK

    /**
     * Events are taken off the shared transport stream at once and handled here, so a slow host
     * request never delays revocation or sync events for other subscribers. Every player event is a
     * refresh trigger, so an overflow is replaced by one full refresh.
     */
    private val inbox = Channel<RemoteEventEnvelope>(EVENT_INBOX)
    @Volatile private var inboxOverflowed = false
    private var connectionEpoch = 0L
    private var wasDisconnected = !isConnected()

    private data class HostView(val playback: RemotePlaybackSnapshot? = null, val queue: RemoteQueueSnapshot? = null) {
        fun songIds(): List<String> =
            (queue?.items.orEmpty().map { it.songId } + listOfNotNull(playback?.currentSong?.id)).distinct()
    }

    override val state: StateFlow<PlaybackState> =
        hostView.flatMapLatest(::observeState).stateIn(scope, SharingStarted.Eagerly, PlaybackState())
    override val structuralState: StateFlow<PlaybackState> get() = state
    override val positionState: StateFlow<PlaybackPositionState> = positionFlow.asStateFlow()

    /** Commands the host rejected or that could not be sent (offline, reconnecting, not permitted, conflict). */
    val errors: SharedFlow<RemotePlayerError> = errorFlow.asSharedFlow()

    init {
        scope.launch {
            for (next in commands) {
                // One failing command (a cache write, a malformed reply) must not stop the ones after it.
                try {
                    next()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    report(RemoteErrorCode.INTERNAL_ERROR)
                }
            }
        }
        scope.launch { events.collect { if (inbox.trySend(it).isFailure) inboxOverflowed = true } }
        scope.launch {
            for (event in inbox) {
                handle(event)
                if (inboxOverflowed) {
                    inboxOverflowed = false
                    if (isConnected()) refreshAll()
                }
            }
        }
        scope.launch { transport.connectionState.collect { onConnection(it) } }
        scope.launch {
            combine(state.map { it.isPlaying && !it.isBuffering }, connected) { playing, online -> playing && online }
                .distinctUntilChanged()
                .collectLatest { advancing ->
                    publishPosition()
                    while (advancing) {
                        delay(positionTickMs)
                        publishPosition()
                    }
                }
        }
        commands.trySend {
            if (initialPlayback != null && isConnected()) applyPlayback(initialPlayback)
            refreshAll()
        }
    }

    // Playback commands.

    override fun play() = command(RemoteCommandKind.PLAYBACK) { playerResult(send { transport.play() }) }

    override fun pause() = command(RemoteCommandKind.PLAYBACK) { playerResult(send { transport.pause() }) }

    override fun seekTo(positionMs: Long) = command(RemoteCommandKind.PLAYBACK) { playerResult(send { transport.seek(positionMs.coerceAtLeast(0)) }) }

    override fun skipToNext() = command(RemoteCommandKind.PLAYBACK) { playerResult(send { transport.next() }) }

    override fun skipToPrevious() = command(RemoteCommandKind.PLAYBACK) { playerResult(send { transport.previous() }) }

    override fun setShuffleEnabled(enabled: Boolean) = command(RemoteCommandKind.PLAYBACK) { playerResult(send { transport.setShuffle(enabled) }) }

    override fun setRepeatMode(mode: RepeatMode) = command(RemoteCommandKind.PLAYBACK) {
        val repeat = when (mode) {
            RepeatMode.OFF -> RemoteRepeatMode.OFF
            RepeatMode.ONE -> RemoteRepeatMode.ONE
            RepeatMode.ALL -> RemoteRepeatMode.ALL
        }
        playerResult(send { transport.setRepeat(repeat) })
    }

    override fun seekToIndex(index: Int) {
        if (rejected(RemoteCommandKind.PLAYBACK)) return
        val shown = shownView.value.queue
        val item = shown?.items?.getOrNull(index)
        if (shown == null || item == null) return report(RemoteErrorCode.INVALID_REQUEST, RemoteCommandKind.PLAYBACK)
        enqueue(RemoteCommandKind.PLAYBACK) {
            playerResult(send {
                transport.playItem(RemotePlayItemRequest(queueItemId = item.itemId, expectedQueueRevision = shown.revision))
            })
        }
    }

    /**
     * Replaces the host queue with host songs, keeping the caller's order and start song. Requests
     * are bounded (FOCUS §168); more than [MAX_QUEUE_SONGS] songs are refused, never truncated.
     */
    override fun setQueue(items: List<MediaItemSpec>, startIndex: Int) {
        if (rejected(RemoteCommandKind.PLAYBACK)) return
        val ids = items.map { remoteSongId(it) ?: return report(RemoteErrorCode.INVALID_REQUEST, RemoteCommandKind.PLAYBACK) }
        if (ids.isEmpty()) return
        if (ids.size > MAX_QUEUE_SONGS) return report(RemoteErrorCode.INVALID_REQUEST, RemoteCommandKind.PLAYBACK)
        val start = startIndex.coerceIn(ids.indices)
        enqueue(RemoteCommandKind.PLAYBACK) { replaceQueue(ids, start) }
    }

    // Queue edits: the item and revision the user saw when issuing the command.

    override fun playNext(spec: MediaItemSpec) = addSongs(spec, next = true)

    override fun enqueueResolved(spec: MediaItemSpec) = addSongs(spec, next = false)

    override fun moveQueueItem(from: Int, to: Int) {
        if (rejected(RemoteCommandKind.QUEUE)) return
        val shown = shownView.value.queue
        val item = shown?.items?.getOrNull(from)
        if (shown == null || item == null || to !in shown.items.indices) return report(RemoteErrorCode.INVALID_REQUEST, RemoteCommandKind.QUEUE)
        enqueue(RemoteCommandKind.QUEUE) { queueResult(send { transport.moveQueueItem(item.itemId, to, shown.revision) }) }
    }

    override fun removeQueueItem(index: Int) {
        if (rejected(RemoteCommandKind.QUEUE)) return
        val shown = shownView.value.queue
        val item = shown?.items?.getOrNull(index)
        if (shown == null || item == null) return report(RemoteErrorCode.INVALID_REQUEST, RemoteCommandKind.QUEUE)
        enqueue(RemoteCommandKind.QUEUE) { queueResult(send { transport.removeFromQueue(listOf(item.itemId), shown.revision) }) }
    }

    override fun setFavorite(mediaId: Long, favorite: Boolean) = command(RemoteCommandKind.FAVOURITES) {
        val songId = hostSongId(mediaId) ?: context.remoteId(RemoteEntityType.SONG, mediaId)
            ?: return@command fail(RemoteErrorCode.NOT_FOUND)
        when (val result = send { transport.setFavorite(RemoteFavoriteEntity.SONG, songId, favorite) }) {
            null -> Unit
            is RemoteResult.Success -> context.cache.putFavorites(context.deviceId, listOf(result.value))
            is RemoteResult.Failure -> fail(result.code)
        }
    }

    // Local-player features: nothing to do on a Remote device.

    override fun setRadioSeed(seed: MediaItemSpec) = Unit

    override fun setPendingStreamQueue(
        items: List<MediaItemSpec>,
        startIndex: Int,
        suggestionPlaylist: com.tanos.inami.model.SuggestionPlaylist?,
    ) {
        // The other device can't play this phone's online songs; without a word the tap looks broken.
        if (!rejected(RemoteCommandKind.PLAYBACK)) report(RemoteErrorCode.INVALID_REQUEST, RemoteCommandKind.PLAYBACK)
    }

    override fun reResolveCurrentStream() = Unit

    override fun replaceCurrentIfStream(mediaId: String, spec: MediaItemSpec) = Unit

    override fun release() {
        commands.close()
        scope.cancel()
    }

    /** After [release]: returns once no work of this controller can still touch the cache. */
    suspend fun awaitReleased() {
        scope.coroutineContext[Job]?.join()
    }

    /**
     * Host song ID behind a playback-only song ID (negative) currently shown by this controller.
     * Cached songs resolve through the cache instead; lyrics and favourites use this for songs the
     * device may play but not browse.
     */
    fun hostSongId(domainId: Long): String? {
        if (domainId >= 0) return null
        return hostView.value.songIds().firstOrNull { stableId(it) == domainId }
    }

    /** Suspends until every command accepted so far has been handled (tests and orderly shutdown). */
    suspend fun awaitCommands() {
        val done = CompletableDeferred<Unit>()
        if (commands.trySend { done.complete(Unit) }.isSuccess) done.await()
    }

    /** Current interpolated position, computed on demand. */
    suspend fun estimatePositionMs(): Long = withContext(confined) { interpolator.estimate()?.positionMs ?: 0L }

    // Command plumbing.

    private fun command(kind: RemoteCommandKind, block: suspend () -> Unit) {
        if (!rejected(kind)) enqueue(kind, block)
    }

    /** Reports and returns true when the command may not be sent right now. */
    private fun rejected(kind: RemoteCommandKind): Boolean {
        val code = rejection(kind) ?: return false
        report(code, kind)
        return true
    }

    /** Runs [block] after earlier commands, re-checking the connection first; a full backlog is rejected. */
    private fun enqueue(kind: RemoteCommandKind, block: suspend () -> Unit) {
        val accepted = commands.trySend {
            val rejected = rejection(kind)
            running = kind
            if (rejected != null) errorFlow.emit(RemotePlayerError(rejected, kind)) else block()
        }
        if (accepted.isFailure) report(RemoteErrorCode.SERVER_BUSY, kind)
    }

    private fun report(code: RemoteErrorCode, kind: RemoteCommandKind = running) {
        errorFlow.tryEmit(RemotePlayerError(code, kind))
    }

    private fun rejection(kind: RemoteCommandKind): RemoteErrorCode? =
        when (val connection = transport.connectionState.value) {
            is RemoteConnectionState.Connected ->
                if (kind.allows(context.capabilities.value)) null else RemoteErrorCode.PERMISSION_DENIED
            is RemoteConnectionState.Lost -> connection.code
            else -> RemoteErrorCode.HOST_OFFLINE
        }

    private fun isConnected(): Boolean = transport.connectionState.value is RemoteConnectionState.Connected

    /** Sends one request; its result is dropped when the connection was lost while it was in flight. */
    private suspend fun <T> send(call: suspend () -> RemoteResult<T>): RemoteResult<T>? {
        val epoch = connectionEpoch
        val result = call()
        return result.takeIf { epoch == connectionEpoch && isConnected() }
    }

    private suspend fun playerResult(result: RemoteResult<RemotePlaybackSnapshot>?) {
        when (result) {
            null -> Unit
            is RemoteResult.Success -> if (applyPlayback(result.value)) refreshQueue()
            is RemoteResult.Failure -> fail(result.code)
        }
    }

    private suspend fun queueResult(result: RemoteResult<RemoteQueueSnapshot>?) {
        when (result) {
            null -> Unit
            is RemoteResult.Success -> applyQueue(result.value)
            is RemoteResult.Failure -> fail(result.code)
        }
    }

    /** A stale revision means the host moved on: show its state instead of re-applying the edit. */
    private suspend fun fail(code: RemoteErrorCode) {
        if (code == RemoteErrorCode.CONFLICT) refreshAll()
        errorFlow.emit(RemotePlayerError(code, running))
    }

    private fun addSongs(spec: MediaItemSpec, next: Boolean) {
        if (rejected(RemoteCommandKind.QUEUE)) return
        val songId = remoteSongId(spec) ?: return report(RemoteErrorCode.INVALID_REQUEST, RemoteCommandKind.QUEUE)
        enqueue(RemoteCommandKind.QUEUE) {
            // Appends do not depend on what the user saw, so a quick second add uses the revision the
            // first one produced instead of failing with a conflict.
            val revision = hostView.value.queue?.revision ?: run {
                refreshQueue()
                hostView.value.queue?.revision
            } ?: return@enqueue fail(RemoteErrorCode.HOST_OFFLINE)
            queueResult(send {
                if (next) transport.playNext(listOf(songId), revision) else transport.addToQueue(listOf(songId), revision)
            })
        }
    }

    /** Stage larger queues without altering playback; only the final request starts the chosen song. */
    private suspend fun replaceQueue(ids: List<String>, start: Int) {
        if (ids.size <= RemoteRequestLimits.MAX_BULK_ITEMS) {
            playerResult(send { transport.playItem(RemotePlayItemRequest(songIds = ids, startIndex = start)) })
            return
        }
        if (!context.capabilities.value.stagedQueue) return fail(RemoteErrorCode.ITEM_UNAVAILABLE)
        refreshQueue()
        val revision = hostView.value.queue?.revision ?: return fail(RemoteErrorCode.HOST_OFFLINE)
        val buildId = kotlin.random.Random.nextBytes(16).joinToString("") { it.toUByte().toString(16).padStart(2, '0') }
        var offset = 0
        for (batch in ids.chunked(RemoteRequestLimits.MAX_BULK_ITEMS)) {
            val result = send {
                transport.playItem(RemotePlayItemRequest(
                    songIds = batch, startIndex = start, expectedQueueRevision = revision,
                    stage = com.tanos.inami.remote.transport.RemoteQueueStage(buildId, offset, ids.size),
                ))
            } ?: return
            if (result is RemoteResult.Failure) return fail(result.code)
            offset += batch.size
            if (offset == ids.size) playerResult(result)
        }
    }
    /** Host song ID of a Remote song on this device; local or other-device songs are never sent. */
    private fun remoteSongId(spec: MediaItemSpec): String? =
        RemoteUris.parseSong(spec.uri)?.takeIf { it.first == context.deviceId }?.second

    // Host state (confined dispatcher).

    private suspend fun handle(event: RemoteEventEnvelope) {
        val revision = event.revision
        if (!isConnected()) return
        when (event.type) {
            RemoteEventTypes.CONNECTION_READY,
            RemoteEventTypes.RESYNC_REQUIRED,
            RemoteEventTypes.PERMISSIONS_CHANGED,
            -> refreshAll()
            RemoteEventTypes.PLAYBACK_STATE,
            RemoteEventTypes.PLAYBACK_TRACK_CHANGED,
            RemoteEventTypes.PLAYBACK_BUFFERING,
            -> {
                val known = hostView.value.playback?.revision
                if (revision != null && known != null && revision <= known) return
                val snapshot = decodeSnapshot(event)
                if (snapshot == null) refreshPlayback() else if (applyPlayback(snapshot)) refreshQueue()
            }
            RemoteEventTypes.PLAYBACK_POSITION -> applyPosition(event)
            RemoteEventTypes.QUEUE_CHANGED -> {
                val known = hostView.value.queue?.revision
                if (revision == null || known == null || revision > known) refreshQueue()
            }
        }
    }

    private suspend fun onConnection(connection: RemoteConnectionState) {
        if (connection is RemoteConnectionState.Connected) {
            connected.value = true
            // Reconnected after a loss: snap to the host's current state (the first connection loads at start).
            // A restarted host may count revisions from a lower value, so its state is taken as the new baseline.
            if (wasDisconnected) {
                wasDisconnected = false
                refreshAll(newBaseline = true)
            }
            return
        }
        // Anything still in flight belongs to the lost connection.
        connectionEpoch++
        wasDisconnected = true
        connected.value = false
        // Freeze the clock at the last estimate: a lost host must not keep a fake position running.
        interpolator.estimate()?.let { estimate ->
            interpolator.update(RemotePositionSnapshot(estimate.positionMs, estimate.durationMs, isPlaying = false))
        }
        interpolator.onConnectionLost()
        publishPosition()
    }

    private suspend fun refreshAll(newBaseline: Boolean = false) {
        if (newBaseline) {
            (send { transport.playback() } as? RemoteResult.Success)?.let { applyPlayback(it.value, force = true) }
            (send { transport.queue() } as? RemoteResult.Success)?.let { applyQueue(it.value, force = true) }
            return
        }
        refreshPlayback()
        // refreshPlayback already fetched the queue when the host reported a newer queue revision.
        val view = hostView.value
        if (view.playback == null || view.queue == null || view.playback.queueRevision != view.queue.revision) refreshQueue()
    }

    private suspend fun refreshPlayback() {
        val result = send { transport.playback() } as? RemoteResult.Success ?: return
        if (applyPlayback(result.value)) refreshQueue()
    }

    private suspend fun refreshQueue() {
        (send { transport.queue() } as? RemoteResult.Success)?.let { applyQueue(it.value) }
    }

    /** Applies a newer host snapshot ([force]: any snapshot); returns whether the queue behind it must be fetched. */
    private fun applyPlayback(snapshot: RemotePlaybackSnapshot, force: Boolean = false): Boolean {
        val view = hostView.value
        val known = view.playback
        if (!force && known != null && snapshot.revision < known.revision) return false
        hostView.value = view.copy(playback = snapshot)
        interpolator.update(RemotePositionSnapshot(snapshot.positionMs, snapshot.durationMs, snapshot.playing, snapshot.buffering))
        publishPosition()
        return view.queue == null || snapshot.queueRevision > view.queue.revision
    }

    private fun applyQueue(snapshot: RemoteQueueSnapshot, force: Boolean = false) {
        val view = hostView.value
        if (!force && view.queue != null && snapshot.revision < view.queue.revision) return
        hostView.value = view.copy(queue = snapshot)
    }

    private fun applyPosition(event: RemoteEventEnvelope) {
        val revision = event.revision
        val payload = event.payload as? JsonObject ?: return
        val known = hostView.value.playback ?: return
        if (revision != null && revision < known.revision) return
        fun long(key: String) = (payload[key] as? JsonPrimitive)?.longOrNull
        fun bool(key: String) = (payload[key] as? JsonPrimitive)?.booleanOrNull
        val positionMs = long("positionMs") ?: return
        interpolator.update(RemotePositionSnapshot(
            positionMs = positionMs,
            durationMs = long("durationMs") ?: known.durationMs,
            isPlaying = bool("playing") ?: known.playing,
            isBuffering = bool("buffering") ?: known.buffering,
        ))
        publishPosition(bufferedMs = long("bufferedPositionMs"))
    }

    private fun decodeSnapshot(event: RemoteEventEnvelope): RemotePlaybackSnapshot? {
        if (event.payload !is JsonObject) return null
        return try {
            RemoteProtocol.json.decodeFromJsonElement(RemotePlaybackSnapshot.serializer(), event.payload)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun publishPosition(bufferedMs: Long? = null) {
        val estimate = interpolator.estimate() ?: return
        positionFlow.value = PlaybackPositionState(
            positionMs = estimate.positionMs,
            bufferedPositionMs = bufferedMs ?: hostView.value.playback?.bufferedPositionMs ?: estimate.positionMs,
            sampledAtElapsedRealtimeMs = monotonicClockMs(),
        )
    }

    // Derived domain state.

    /** Follows the cached rows and favourites of the songs in [view]; sync updates show without a new host event. */
    private fun observeState(view: HostView): Flow<PlaybackState> {
        val ids = view.songIds()
        val rows: Flow<List<RemoteSongCacheEntity>> = if (ids.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(ids.chunked(RemoteBackendContext.MAX_SQL_IDS).map { dao.observeSongsByRemoteIds(context.deviceId, it) }) {
                it.asList().flatten()
            }
        }
        return combine(rows, dao.favorites(context.deviceId)) { songs, favorites -> buildState(view, songs, favorites) }
    }

    private fun buildState(view: HostView, rows: List<RemoteSongCacheEntity>, favorites: List<RemoteFavoriteCacheEntity>): PlaybackState {
        val snapshot = view.playback
        val items = view.queue?.items.orEmpty()
        val cached = rows.associateBy { it.remoteId }
        val current = snapshot?.currentSong
        fun domainSong(songId: String): Song {
            val row = cached[songId]
            return when {
                // The host's current-song metadata is newer than any cached row; keep the cache identity.
                current != null && current.id == songId -> mapper.songFromDto(row?.cacheId ?: stableId(songId), current)
                row != null -> mapper.song(row) ?: placeholder(songId)
                else -> placeholder(songId)
            }
        }
        val queueSongs = items.map { domainSong(it.songId) }
        val byItemId = snapshot?.currentQueueItemId?.let { id -> items.indexOfFirst { it.itemId == id } }?.takeIf { it >= 0 }
        val currentIndex = byItemId ?: view.queue?.currentIndex?.takeIf { it in queueSongs.indices } ?: -1
        val currentSong = queueSongs.getOrNull(currentIndex) ?: current?.let { domainSong(it.id) }
        val favoriteHostIds = favorites.filter { it.entity == RemoteFavoriteEntity.SONG.wireName }.mapTo(mutableSetOf()) { it.remoteId }
        if (current != null && current.favourite == true) favoriteHostIds += current.id
        val favoriteSongIds = view.songIds().filter { it in favoriteHostIds }
            .mapTo(mutableSetOf()) { songId -> cached[songId]?.cacheId ?: stableId(songId) }
        shownView.value = view
        return PlaybackState(
            currentSong = currentSong,
            queue = queueSongs,
            currentIndex = currentIndex,
            isPlaying = snapshot?.playing ?: false,
            isBuffering = snapshot?.buffering ?: false,
            isBufferingIndicatorVisible = snapshot?.buffering ?: false,
            positionMs = interpolator.estimate()?.positionMs ?: 0L,
            durationMs = snapshot?.durationMs ?: 0L,
            repeatMode = when (snapshot?.repeat) {
                RemoteRepeatMode.ONE -> RepeatMode.ONE
                RemoteRepeatMode.ALL -> RepeatMode.ALL
                else -> RepeatMode.OFF
            },
            shuffleEnabled = snapshot?.shuffle ?: false,
            playOrder = view.queue?.playOrder?.takeIf {
                it.size == queueSongs.size && it.toSet() == queueSongs.indices.toSet()
            }.orEmpty(),
            favoriteSongIds = favoriteSongIds,
        )
    }

    private fun placeholder(songId: String) = Song(
        id = stableId(songId),
        title = RemoteDomainMapper.UNKNOWN_TITLE,
        artist = RemoteDomainMapper.UNKNOWN_ARTIST,
        album = "",
        durationMs = 0L,
        sourceUri = RemoteUris.song(context.deviceId, songId),
    )

    companion object {
        const val DEFAULT_POSITION_TICK_MS = 250L

        /** Commands waiting behind a slow host; beyond this, new commands are rejected, not queued. */
        private const val MAX_PENDING_COMMANDS = 32
        private const val EVENT_INBOX = 64

        /** Largest "play these songs" request sequence; larger lists are refused. */
        const val MAX_QUEUE_SONGS = 10_000

        /**
         * Stable negative domain ID for a song the cache does not hold. Cache IDs start at 1, so the
         * two never collide, and the same host song always gets the same ID.
         */
        fun stableId(songId: String): Long {
            var hash = -3750763034362895579L
            for (byte in songId.encodeToByteArray()) {
                hash = hash xor (byte.toLong() and 0xff)
                hash *= 1099511628211L
            }
            return -(hash and Long.MAX_VALUE) - 1
        }

        private fun defaultMonotonicClock(): () -> Long {
            val origin = TimeSource.Monotonic.markNow()
            return { origin.elapsedNow().inWholeMilliseconds }
        }
    }
}

/** What a command was for, so a refusal can say which permission is missing. */
enum class RemoteCommandKind(internal val allows: (RemoteCapabilities) -> Boolean) {
    PLAYBACK({ it.playback }),
    QUEUE({ it.queueEditing }),
    FAVOURITES({ it.favoritesEditing }),
}

/** A command the host refused or that could not be sent. */
data class RemotePlayerError(val code: RemoteErrorCode, val kind: RemoteCommandKind)

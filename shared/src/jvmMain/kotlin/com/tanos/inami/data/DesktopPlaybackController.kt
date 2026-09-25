package com.tanos.inami.data

import com.sun.jna.NativeLibrary
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CrossfadeCurve
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.RemoteTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import java.util.concurrent.atomic.AtomicLong
import java.util.IdentityHashMap
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.net.URI
import java.util.Collections
import java.util.LinkedHashMap
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.binding.support.runtime.RuntimeUtil
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

class DesktopPlaybackController(
    private val favoritesRepository: FavoritesRepository? = null,
    private val streamingService: StreamingService? = null,
    private val commentsRepository: PlayerCommentsRepository? = null,
    scope: CoroutineScope,
) : PlayerController {
    private val scope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private val lock = Any()
    private val generation = AtomicLong()
    private val nativeWorker = DesktopPlaybackWorker()
    private data class Binding(val generation: Long, val id: String, val listener: MediaPlayerEventAdapter)
    private val bindings = IdentityHashMap<MediaPlayer, Binding>()
    private fun native(key: String, epoch: Long = generation.get(), action: () -> Unit) {
        nativeWorker.post(key) {
            if (!released && generation.get() == epoch) {
                try { action() } catch (error: Exception) {
                    synchronized(lock) {
                        if (!released && generation.get() == epoch) unavailable(error.message ?: "Playback failed")
                    }
                }
            }
        }
    }

    private val mutableState = MutableStateFlow(PlaybackState())
    private val mutablePosition = MutableStateFlow(PlaybackPositionState())
    override val state: StateFlow<PlaybackState> = mutableState.asStateFlow()
    override val positionState: StateFlow<PlaybackPositionState> = mutablePosition.asStateFlow()

    private val resolvedSpecs = Collections.synchronizedMap(
        object : LinkedHashMap<String, MediaItemSpec>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MediaItemSpec>): Boolean = size > 64
        }
    )
    private val artworkMatcher by lazy { com.tanos.inami.data.metadata.StreamArtworkMatcher() }
    private var artworkJob: Job? = null
    private var artworkEpoch: Long? = null
    private var resolutionJob: Job? = null
    private var preloadJob: Job? = null
    private var commentsJob: Job? = null
    private var lastCommentSongId: String? = null

    init {
        favoritesRepository?.let { repo ->
            repo.observeFavorites().onEach { ids ->
                mutableState.update { it.copy(favoriteSongIds = ids) }
            }.launchIn(this@DesktopPlaybackController.scope)
        }
    }

    private var queueSpecs: List<MediaItemSpec> = emptyList()
    private var currentIndex = -1
    private var playOrder: List<Int> = emptyList()
    private val engineLock = Any()
    private var engineInstance: DesktopPlayerPool<MediaPlayer>? = null
    private var engineInitialized = false
    @Volatile private var released = false
    private val engine: DesktopPlayerPool<MediaPlayer>?
        get() = synchronized(engineLock) {
            if (released) null else {
                if (!engineInitialized) {
                    engineInitialized = true
                    engineInstance = createEngine()
                }
                engineInstance
            }
        }
    // Settings and cleanup must never allocate a native playback engine.
    private val existingEngine: DesktopPlayerPool<MediaPlayer>?
        get() = synchronized(engineLock) { engineInstance }

    @Volatile private var playbackSettings = AppSettings()
    private var crossfadeJob: Job? = null
    private var preparedStandbyIndex = -1
    private var endOfTrackStopHandler: (() -> Boolean)? = null
    val engineAvailable: Boolean get() = cachedVlcDir != null

    private enum class UserAction { PLAY, PAUSE }
    @Volatile private var lastUserAction: UserAction? = null

    init {
        this.scope.coroutineContext[Job]?.invokeOnCompletion { release() }
    }

    private fun createEventListener(epoch: Long, id: String) = object : MediaPlayerEventAdapter() {
        private fun updateState(transform: (PlaybackState) -> PlaybackState) = synchronized(lock) {
            if (!released && generation.get() == epoch) mutableState.update(transform)
        }
        private fun event(name: String, player: MediaPlayer, action: () -> Unit) {
            if (released || generation.get() != epoch) return
            native("event-$name", epoch) {
                if (isActivePlayer(player) && synchronized(lock) { queueSpecs.getOrNull(currentIndex)?.id == id }) {
                    if (name != "position" && name != "buffering") com.tanos.inami.platform.traceInteraction("vlc-$name generation=$epoch id=$id")
                    action()
                }
            }
        }
        override fun opening(mediaPlayer: MediaPlayer) = event("opening", mediaPlayer) {
            val loading = lastUserAction == UserAction.PLAY
            updateState { it.copy(isBuffering = loading, isBufferingIndicatorVisible = loading) }
        }
        override fun buffering(mediaPlayer: MediaPlayer, newCache: Float) = event("buffering", mediaPlayer) {
            val loading = newCache < 100f && lastUserAction == UserAction.PLAY
            updateState { it.copy(isBuffering = loading, isBufferingIndicatorVisible = loading) }
        }
        override fun playing(mediaPlayer: MediaPlayer) = event("transport", mediaPlayer) {
            if (lastUserAction == UserAction.PAUSE) {
                mediaPlayer.controls().setPause(true)
            } else {
                applyCurrentVolume()
                improveArtwork(epoch)
                com.tanos.inami.platform.traceInteraction("audio-playing generation=$epoch id=$id")
                updateState { it.copy(isPlaying = true, isBuffering = false, isBufferingIndicatorVisible = false, playbackError = null) }
            }
        }
        override fun paused(mediaPlayer: MediaPlayer) = event("transport", mediaPlayer) {
            if (lastUserAction == UserAction.PLAY) mediaPlayer.controls().setPause(false)
            else updateState { it.copy(isPlaying = false, isBuffering = false, isBufferingIndicatorVisible = false) }
        }
        override fun stopped(mediaPlayer: MediaPlayer) = event("stopped", mediaPlayer) {
            updateState { it.copy(isPlaying = false, isBuffering = false, isBufferingIndicatorVisible = false) }
        }
        override fun timeChanged(mediaPlayer: MediaPlayer, newTime: Long) = event("position", mediaPlayer) {
            synchronized(lock) {
                if (generation.get() != epoch) return@event
                mutablePosition.value = PlaybackPositionState(
                    positionMs = newTime.coerceAtLeast(0),
                    bufferedPositionMs = newTime.coerceAtLeast(0),
                    sampledAtElapsedRealtimeMs = System.nanoTime() / 1_000_000L,
                )
            }
            maybeStartCrossfade(newTime)
            maybePreloadNext(newTime)
            maybeFetchComments(newTime)
        }
        override fun lengthChanged(mediaPlayer: MediaPlayer, newLength: Long) = event("length", mediaPlayer) {
            updateState { it.copy(durationMs = newLength.coerceAtLeast(0), currentSong = it.currentSong?.copy(durationMs = newLength.coerceAtLeast(0))) }
        }
        override fun finished(mediaPlayer: MediaPlayer) = event("finished", mediaPlayer) {
            if (crossfadeJob?.isActive != true) handleFinished(mediaPlayer, epoch)
        }
        override fun error(mediaPlayer: MediaPlayer) = event("error", mediaPlayer) {
            synchronized(lock) {
                if (generation.get() != epoch) return@event
                cancelCrossfade()
                unavailable("VLC could not play this track.")
            }
        }
    }

    fun applySettings(settings: AppSettings) {
        val old = playbackSettings
        playbackSettings = settings
        val coversEnabled = com.tanos.inami.data.metadata.StreamArtworkMatcher.enabled(settings)
        if (!coversEnabled) { artworkJob?.cancel(); artworkEpoch = null }
        else if (!com.tanos.inami.data.metadata.StreamArtworkMatcher.enabled(old) && mutableState.value.isPlaying) {
            native("artwork") { improveArtwork(generation.get()) }
        }
        if (!settings.crossfadeEnabled && old.crossfadeEnabled) cancelCrossfade()
        if (settings.crossfadeEnabled && !old.crossfadeEnabled) {
            preparedStandbyIndex = -1
            native("standby-stop") { existingEngine?.standbyPlayer?.controls()?.stop() }
        }
        if (!settings.gaplessPlaybackEnabled && old.gaplessPlaybackEnabled) {
            preparedStandbyIndex = -1
            native("standby-stop") { existingEngine?.standbyPlayer?.controls()?.stop() }
        }
        if (mutableState.value.shuffleEnabled && old.smartShuffleEnabled != settings.smartShuffleEnabled) {
            synchronized(lock) {
                rebuildPlayOrder()
                publishQueueState(resetPosition = false)
            }
        }
        applyCurrentVolume()
        if (settings.gaplessPlaybackEnabled && !settings.crossfadeEnabled) prepareNext()
    }

    fun setEndOfTrackStopHandler(handler: (() -> Boolean)?) {
        endOfTrackStopHandler = handler
    }

    suspend fun fadeAndPause() = withContext(nativeWorker.dispatcher) {
        val player = existingEngine?.activePlayer ?: return@withContext
        val epoch = generation.get()
        val startVolume = player.audio().volume().coerceAtLeast(0)
        repeat(20) { step ->
            if (released || generation.get() != epoch) return@withContext
            player.audio().setVolume((startVolume * (19 - step) / 20f).toInt())
            delay(100L)
        }
        pause()
        applyCurrentVolume()
    }

    override fun setQueue(items: List<MediaItemSpec>, startIndex: Int): Unit = synchronized(lock) {
        if (released) return
        com.tanos.inami.platform.traceInteraction("playback-selection")
        val epoch = invalidateSelection()
        lastUserAction = UserAction.PAUSE
        queueSpecs = items.toList()
        currentIndex = if (items.isEmpty()) -1 else startIndex.coerceIn(items.indices)
        rebuildPlayOrder()
        publishQueueState(resetPosition = true)
        mutableState.update { it.copy(isPlaying = false, isBuffering = false, isBufferingIndicatorVisible = false, playbackError = null) }
        native("selection", epoch) { stopPlayers() }
    }

    override fun playNext(spec: MediaItemSpec): Unit = synchronized(lock) {
        val insertion = (currentIndex + 1).coerceIn(0, queueSpecs.size)
        queueSpecs = queueSpecs.toMutableList().apply { add(insertion, spec) }
        if (currentIndex < 0) currentIndex = 0
        rebuildPlayOrder()
        publishQueueState()
    }

    override fun setPendingStreamQueue(items: List<MediaItemSpec>, startIndex: Int) {
        setQueue(items, startIndex)
        play()
    }

    override fun play() {
        val spec = synchronized(lock) { queueSpecs.getOrNull(currentIndex) } ?: return
        lastUserAction = UserAction.PLAY
        val epoch = generation.get()
        if (resolutionJob?.isActive == true) {
            mutableState.update { it.copy(isBuffering = true, isBufferingIndicatorVisible = true) }
            return
        }
        native("transport", epoch) {
            val player = existingEngine?.activePlayer
            val binding = player?.let(bindings::get)
            if (player != null && binding?.generation == epoch && binding.id == spec.id && player.media().isValid) {
                player.controls().setPause(false)
                applyCurrentVolume()
            } else playCurrent(autoPlay = lastUserAction == UserAction.PLAY)
        }
    }

    override fun pause() {
        lastUserAction = UserAction.PAUSE
        crossfadeJob?.cancel()
        mutableState.update { it.copy(isPlaying = false, isBuffering = false, isBufferingIndicatorVisible = false) }
        native("transport") {
            existingEngine?.let { pool ->
                pool.activePlayer?.controls()?.setPause(true)
                pool.standbyPlayer?.controls()?.setPause(true)
            }
            applyCurrentVolume()
        }
    }

    override fun seekTo(positionMs: Long) {
        cancelCrossfade()
        native("seek") { existingEngine?.activePlayer?.controls()?.setTime(positionMs.coerceAtLeast(0)) }
        mutablePosition.update { it.copy(positionMs = positionMs.coerceAtLeast(0)) }
    }

    override fun seekToIndex(index: Int): Unit = synchronized(lock) {
        if (index !in queueSpecs.indices) return
        cancelCrossfade()
        currentIndex = index
        publishQueueState(resetPosition = true)
        playCurrent()
    }

    override fun moveQueueItem(from: Int, to: Int): Unit = synchronized(lock) {
        if (from !in queueSpecs.indices || to !in queueSpecs.indices || from == to) return
        val currentId = queueSpecs.getOrNull(currentIndex)?.id
        queueSpecs = queueSpecs.toMutableList().apply { add(to, removeAt(from)) }
        currentIndex = queueSpecs.indexOfFirst { it.id == currentId }
        rebuildPlayOrder()
        publishQueueState()
    }

    override fun removeQueueItem(index: Int): Unit = synchronized(lock) {
        if (index !in queueSpecs.indices) return
        removeItems(setOf(index))
    }

    override fun removeRecycledSongs(songIds: Set<Long>): Unit = synchronized(lock) {
        val removed = queueSpecs.indices.filter { queueSpecs[it].id.toLongOrNull() in songIds }.toSet()
        if (removed.isNotEmpty()) removeItems(removed)
    }

    private fun removeItems(removed: Set<Int>) {
        val oldIndex = currentIndex
        val order = playOrder.ifEmpty { queueSpecs.indices.toList() }
        val position = order.indexOf(oldIndex)
        val following = order.drop(position + 1) +
            if (state.value.repeatMode == RepeatMode.ALL) order.take(position.coerceAtLeast(0)) else emptyList()
        val successor = following.firstOrNull { it !in removed }
        val kept = queueSpecs.indices.filterNot { it in removed }
        queueSpecs = kept.map(queueSpecs::get)
        currentIndex = kept.indexOf(if (oldIndex in removed) successor else oldIndex)
        playOrder = order.filterNot { it in removed }.map(kept::indexOf)
        publishQueueState(resetPosition = oldIndex in removed)
        if (oldIndex in removed) {
            if (currentIndex >= 0) playCurrent(autoPlay = lastUserAction == UserAction.PLAY)
            else {
                val epoch = invalidateSelection()
                lastUserAction = UserAction.PAUSE
                mutableState.update { it.copy(isPlaying = false, isBuffering = false, isBufferingIndicatorVisible = false) }
                native("selection", epoch) { stopPlayers() }
            }
        } else {
            preparedStandbyIndex = -1
            prepareNext()
        }
    }

    override fun skipToNext() {
        synchronized(lock) {
            cancelCrossfade()
            val next = nextIndex(1) ?: return@synchronized
            currentIndex = next
            publishQueueState(resetPosition = true)
            playCurrent()
        }
    }

    override fun skipToPrevious() {
        synchronized(lock) {
            cancelCrossfade()
            if (mutablePosition.value.positionMs > 3_000) {
                seekTo(0)
                return@synchronized
            }
            val previous = nextIndex(-1) ?: return@synchronized
            currentIndex = previous
            publishQueueState(resetPosition = true)
            playCurrent()
        }
    }

    override fun setRepeatMode(mode: RepeatMode) {
        mutableState.update { it.copy(repeatMode = mode) }
    }

    override fun setShuffleEnabled(enabled: Boolean): Unit = synchronized(lock) {
        mutableState.update { it.copy(shuffleEnabled = enabled) }
        rebuildPlayOrder()
        publishQueueState()
    }

    override fun setFavorite(mediaId: Long, favorite: Boolean) {
        scope.launch {
            favoritesRepository?.setFavorite(mediaId, favorite)
        }
    }

    override fun enqueueResolved(spec: MediaItemSpec): Unit = synchronized(lock) {
        queueSpecs = queueSpecs + spec
        rebuildPlayOrder()
        publishQueueState()
    }

    override fun reResolveCurrentStream() {
        synchronized(lock) {
            val spec = queueSpecs.getOrNull(currentIndex) ?: return
            if (spec.source != SongSource.STREAM || spec.sourceUrl.isNullOrBlank()) return
            resolvedSpecs.remove(spec.id)
            queueSpecs = queueSpecs.toMutableList().apply { this[currentIndex] = spec.copy(uri = spec.sourceUrl) }
        }
        playCurrent(autoPlay = lastUserAction == UserAction.PLAY)
    }

    override fun replaceCurrentIfStream(mediaId: String, spec: MediaItemSpec): Unit = synchronized(lock) {
        if (currentIndex !in queueSpecs.indices || queueSpecs[currentIndex].id != mediaId) return
        queueSpecs = queueSpecs.toMutableList().apply { this[currentIndex] = spec }
        publishQueueState(resetPosition = true)
        playCurrent()
    }

    override fun setRadioSeed(seed: MediaItemSpec) = setQueue(listOf(seed), 0)
    override fun appendRadioItems(items: List<RecommendationCandidate>) = Unit
    override fun retrySongRadio() = Unit
    override fun dismissSongRadio() = Unit

    override fun release() {
        synchronized(lock) {
            if (released) return
            released = true
            generation.incrementAndGet()
            queueSpecs = emptyList()
            playOrder = emptyList()
            currentIndex = -1
            resolvedSpecs.clear()
            mutableState.value = PlaybackState()
            mutablePosition.value = PlaybackPositionState()
        }
        scope.cancel()
        endOfTrackStopHandler = null
        nativeWorker.close {
            val previousEngine = synchronized(engineLock) { engineInstance.also { engineInstance = null } }
            previousEngine?.close()
            bindings.clear()
        }
    }

    private fun improveArtwork(epoch: Long) {
        if (artworkEpoch == epoch) return
        val spec = synchronized(lock) { queueSpecs.getOrNull(currentIndex) } ?: return
        if (spec.source != SongSource.STREAM) return
        artworkEpoch = epoch
        artworkJob = scope.launch {
            val artwork = artworkMatcher.match(spec.artist, spec.title, spec.album, spec.durationMs, playbackSettings) ?: return@launch
            synchronized(lock) {
                if (released || generation.get() != epoch ||
                    !com.tanos.inami.data.metadata.StreamArtworkMatcher.enabled(playbackSettings) ||
                    queueSpecs.getOrNull(currentIndex)?.id != spec.id) return@synchronized
                queueSpecs = queueSpecs.map { if (it.id == spec.id) it.copy(artworkUri = artwork) else it }
                resolvedSpecs[spec.id]?.let { resolvedSpecs[spec.id] = it.copy(artworkUri = artwork) }
                publishQueueState()
            }
        }
    }

    private fun invalidateSelection(): Long {
        val epoch = generation.incrementAndGet()
        resolutionJob?.cancel()
        artworkJob?.cancel()
        artworkEpoch = null
        preloadJob?.cancel()
        commentsJob?.cancel()
        lastCommentSongId = null
        preparedStandbyIndex = -1
        cancelCrossfade()
        return epoch
    }

    private fun stopPlayers() {
        existingEngine?.let { pool ->
            listOfNotNull(pool.activePlayer, pool.standbyPlayer).forEach { player ->
                bindings.remove(player)?.let { player.events().removeMediaPlayerEventListener(it.listener) }
                player.controls().stop()
            }
        }
    }

    private fun playCurrent(autoPlay: Boolean = true) {
        val (spec, epoch) = synchronized(lock) {
            val selected = queueSpecs.getOrNull(currentIndex) ?: return
            lastUserAction = if (autoPlay) UserAction.PLAY else UserAction.PAUSE
            val epoch = invalidateSelection()
            mutableState.update { it.copy(isPlaying = false, isBuffering = autoPlay, isBufferingIndicatorVisible = autoPlay, playbackError = null) }
            selected to epoch
        }
        // Stop the previous session while a remote URL is being resolved.
        native("selection", epoch) { stopPlayers() }
        if (needsResolution(spec)) {
            resolutionJob = scope.launch {
                try {
                    val resolved = resolveSpec(spec) ?: error("Could not resolve ${spec.title}")
                    ensureActive()
                    synchronized(lock) {
                        if (released || generation.get() != epoch) return@launch
                        queueSpecs = queueSpecs.map { if (it.id == spec.id) resolved.copy(id = it.id) else it }
                        resolvedSpecs[spec.id] = resolved
                        publishQueueState()
                    }
                    loadNative(resolved.copy(id = spec.id), epoch)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    synchronized(lock) {
                        if (generation.get() == epoch && !released) unavailable(error.message ?: "Stream resolution failed")
                    }
                }
            }
        } else loadNative(spec, epoch)
    }

    private fun loadNative(spec: MediaItemSpec, epoch: Long) {
        native("selection", epoch) {
            com.tanos.inami.platform.traceInteraction("vlc-load generation=$epoch id=${spec.id} desired=$lastUserAction")
            if (lastUserAction != UserAction.PLAY) {
                stopPlayers()
                return@native
            }
            val player = engine?.activePlayer ?: return@native unavailable()
            if (generation.get() != epoch) return@native
            bindPlayer(player, spec, epoch)
            if (generation.get() != epoch) return@native
            val success = if (lastUserAction == UserAction.PLAY) {
                player.media().play(spec.toMrl(), *spec.toOptions())
            } else {
                player.media().prepare(spec.toMrl(), *spec.toOptions())
            }
            if (!success && generation.get() == epoch) unavailable("VLC could not open ${spec.title}.")
            applyCurrentVolume()
            prepareNext()
        }
    }

    private fun bindPlayer(player: MediaPlayer, spec: MediaItemSpec, epoch: Long) {
        bindings.remove(player)?.let { player.events().removeMediaPlayerEventListener(it.listener) }
        player.controls().stop()
        attachListener(player, spec, epoch)
    }

    private fun attachListener(player: MediaPlayer, spec: MediaItemSpec, epoch: Long) {
        bindings.remove(player)?.let { player.events().removeMediaPlayerEventListener(it.listener) }
        val listener = createEventListener(epoch, spec.id)
        bindings[player] = Binding(epoch, spec.id, listener)
        player.events().addMediaPlayerEventListener(listener)
    }

    private fun MediaItemSpec.isExpiredStream(): Boolean =
        streamExpiresAtMillis?.let { it <= System.currentTimeMillis() + 60_000 } == true

    /** Play here's resolver; remote songs never open without it (I01). */
    @Volatile private var remoteSources: PlaybackSourceResolver? = null
    /** The `inami-remote://` spec behind each resolved remote item, so an expired stream re-resolves remotely. */
    private val remoteOrigins = java.util.concurrent.ConcurrentHashMap<String, MediaItemSpec>()

    override fun setRemoteSourceResolver(resolver: PlaybackSourceResolver?) {
        remoteSources = resolver
        if (resolver == null) remoteOrigins.clear()
    }

    /** Where the next load of a song starts, so a source switch or a handover keeps the position. */
    @Volatile private var startAt: Pair<String, Long>? = null

    override fun reloadCurrentRemote() {
        val positionMs = mutablePosition.value.positionMs
        synchronized(lock) {
            val spec = queueSpecs.getOrNull(currentIndex) ?: return
            if (spec.source != SongSource.REMOTE) return
            val origin = remoteOrigins[spec.id] ?: return
            resolvedSpecs.remove(spec.id)
            queueSpecs = queueSpecs.toMutableList().apply { this[currentIndex] = origin }
            startAt = spec.id to positionMs
        }
        playCurrent(autoPlay = lastUserAction == UserAction.PLAY)
    }

    override fun setQueueAt(items: List<MediaItemSpec>, startIndex: Int, startPositionMs: Long) {
        startAt = items.getOrNull(startIndex)?.takeIf { startPositionMs > 0 }?.let { it.id to startPositionMs }
        setQueue(items, startIndex)
    }

    private fun needsResolution(spec: MediaItemSpec): Boolean {
        // Remote songs route by their own marker, never to online resolution (I03).
        if (spec.source == SongSource.REMOTE) return com.tanos.inami.remote.backend.RemoteUris.isRemote(spec.uri) || spec.isExpiredStream()
        if (spec.source != SongSource.STREAM) return false
        return spec.isExpiredStream() || (spec.sourceBackend != null && spec.uri == spec.sourceUrl) || spec.uri.startsWith("youtube://") ||
            spec.uri.startsWith("soulseek://") || spec.uri.contains("soundcloud.com/") ||
            spec.uri.contains("youtube.com/") || spec.uri.contains("youtu.be/")
    }

    private suspend fun resolveSpec(spec: MediaItemSpec): MediaItemSpec? {
        resolvedSpecs[spec.id]?.takeUnless { it.isExpiredStream() }?.let { return it.copy(id = spec.id) }
        if (spec.source == SongSource.REMOTE) {
            val origin = remoteOrigins.getOrPut(spec.id) { spec }
            val resolver = remoteSources
                ?: throw RemotePlaybackUnavailableException("Choose Play here on the other device to play its songs")
            return resolver.resolve(origin).copy(id = spec.id, source = SongSource.REMOTE)
        }
        val streaming = streamingService ?: return null
        val backend = runCatching { StreamSource.valueOf(spec.sourceBackend ?: "") }.getOrNull() ?: StreamSource.NEWPIPE
        val track = RemoteTrack(
            sourceId = spec.id.removePrefix("${backend.name}:"),
            sourceUrl = spec.sourceUrl ?: spec.uri,
            title = spec.title,
            artist = spec.artist,
            album = spec.album,
            durationMs = spec.durationMs,
            thumbnailUrl = spec.artworkUri,
            backend = backend,
        )
        return streaming.resolve(track, playbackSettings).getOrThrow().copy(id = spec.id)
    }

    private fun maybePreloadNext(positionMs: Long) {
        val durationMs = mutableState.value.durationMs
        if (durationMs <= 0) return
        val thresholdReached = positionMs > 10_000L || positionMs > durationMs * 0.2
        if (thresholdReached && preloadJob?.isActive != true) {
            val next = synchronized(lock) { nextIndex(1) } ?: return
            val spec = synchronized(lock) { queueSpecs.getOrNull(next) } ?: return
            if (needsResolution(spec) && !resolvedSpecs.containsKey(spec.id)) {
                val epoch = generation.get()
                preloadJob = scope.launch {
                    val resolved = resolveSpec(spec)
                    ensureActive()
                    if (resolved != null) {
                        synchronized(lock) {
                            if (released || generation.get() != epoch) return@launch
                            resolvedSpecs[spec.id] = resolved
                            if (next in queueSpecs.indices && queueSpecs[next].id == spec.id) {
                                queueSpecs = queueSpecs.toMutableList().apply { this[next] = resolved }
                                publishQueueState(resetPosition = false)
                                prepareNext()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun maybeFetchComments(positionMs: Long) {
        if (positionMs < 5_000L) return
        val current = mutableState.value.currentSong ?: return
        if (lastCommentSongId == current.id.toString()) return
        
        lastCommentSongId = current.id.toString()
        commentsJob?.cancel()
        commentsJob = scope.launch {
            val repo = commentsRepository ?: return@launch
            runCatching {
                repo.refresh(current, playbackSettings)
            }
        }
    }

    private fun handleFinished(player: MediaPlayer, epoch: Long) {
        if (!isActivePlayer(player) || generation.get() != epoch || lastUserAction != UserAction.PLAY) return
        val playTime = player.status().time()
        val duration = player.status().length()
        val handoff = synchronized(lock) {
            if (generation.get() != epoch || lastUserAction != UserAction.PLAY) return
            if (endOfTrackStopHandler?.invoke() == true) {
                lastUserAction = UserAction.PAUSE
                mutableState.update { it.copy(isPlaying = false) }
                return
            }
            if (mutableState.value.repeatMode == RepeatMode.ONE) {
                playCurrent()
                return
            }
            if (playTime < 2_000 && duration > 5_000) {
                unavailable("The stream was closed unexpectedly.")
                return
            }
            val next = nextIndex(1)
            if (next == null) {
                lastUserAction = UserAction.PAUSE
                mutableState.update { it.copy(isPlaying = false, isBuffering = false, isBufferingIndicatorVisible = false) }
                return
            }
            val gaplessReady = playbackSettings.gaplessPlaybackEnabled &&
                !playbackSettings.crossfadeEnabled && preparedStandbyIndex == next
            currentIndex = next
            publishQueueState(resetPosition = true)
            if (!gaplessReady) {
                playCurrent()
                return
            }
            val pool = existingEngine ?: return
            val spec = queueSpecs.getOrNull(currentIndex) ?: return
            pool.swapPlayers()
            Triple(pool, spec, invalidateSelection())
        }
        val (pool, spec, nextEpoch) = handoff
        if (generation.get() != nextEpoch) return
        pool.activePlayer?.let { active ->
            attachListener(active, spec, nextEpoch)
            active.controls().play()
        }
        applyCurrentVolume()
        prepareNext()
    }

    private fun nextIndex(step: Int): Int? {
        if (queueSpecs.isEmpty() || currentIndex !in queueSpecs.indices) return null
        val order = playOrder.takeIf(List<Int>::isNotEmpty) ?: queueSpecs.indices.toList()
        val position = order.indexOf(currentIndex)
        val nextPosition = position + step
        return when {
            nextPosition in order.indices -> order[nextPosition]
            mutableState.value.repeatMode == RepeatMode.ALL -> order[(nextPosition % order.size + order.size) % order.size]
            else -> null
        }
    }

    private fun rebuildPlayOrder() {
        playOrder = when {
            !mutableState.value.shuffleEnabled -> queueSpecs.indices.toList()
            playbackSettings.smartShuffleEnabled -> smartShuffleOrder()
            else -> queueSpecs.indices.shuffled()
        }
    }

    private fun publishQueueState(resetPosition: Boolean = false, positionMs: Long = 0L) {
        val queue = queueSpecs.map(MediaItemSpec::toSong)
        val current = queue.getOrNull(currentIndex)
        if (resetPosition) mutablePosition.value = PlaybackPositionState(positionMs = positionMs)
        mutableState.update {
            it.copy(
                currentSong = current,
                queue = queue,
                currentIndex = currentIndex,
                positionMs = if (resetPosition) positionMs else it.positionMs,
                durationMs = current?.durationMs ?: 0,
                playOrder = playOrder,
                playbackNotice = null,
            )
        }
    }

    private fun unavailable(message: String = "Desktop playback engine unavailable. Install VLC 3.x to enable playback.") {
        mutableState.update { it.copy(isPlaying = false, isBuffering = false, isBufferingIndicatorVisible = false, playbackError = message) }
    }

    private fun createEngine(): DesktopPlayerPool<MediaPlayer>? = runCatching {
        val vlcDirectory = cachedVlcDir
        if (vlcDirectory != null) {
            NativeLibrary.addSearchPath(RuntimeUtil.getLibVlcLibraryName(), vlcDirectory.toString())
        } else {
            NativeDiscovery().discover()
        }
        val factory = MediaPlayerFactory(
            "--no-video",
            "--quiet",
            "--no-stats",
            "--no-sub-autodetect-file",
            "--no-disable-screensaver",
            "--no-snapshot-preview",
            "--no-osd",
            "--no-media-library",
            "--no-playlist-tree",
            "--no-metadata-network-access",
            "--file-caching=1000",
            "--network-caching=1500"
        )
        runCatching {
            DesktopPlayerPool(
                createPlayer = {
                    val player = factory.mediaPlayers().newMediaPlayer()
                    try {
                        player
                    } catch (error: Throwable) {
                        player.release()
                        throw error
                    }
                },
                releasePlayer = { player ->
                    try {
                        bindings.remove(player)?.let { player.events().removeMediaPlayerEventListener(it.listener) }
                        player.controls().stop()
                    } finally {
                        player.release()
                    }
                },
                releaseFactory = factory::release,
            )
        }
            .getOrElse { error ->
                System.err.println("VLC initialization failed: ${error.message}")
                error.printStackTrace()
                factory.release()
                throw error
            }
    }.onFailure { error ->
        System.err.println("Failed to create VLC engine: ${error.message}")
        error.printStackTrace()
    }.getOrNull()

    private fun isActivePlayer(player: MediaPlayer): Boolean = !released && existingEngine?.activePlayer === player

    private fun prepareNext() {
        val epoch = generation.get()
        native("prepare-next", epoch) {
            val settings = playbackSettings
            if (!settings.gaplessPlaybackEnabled && !settings.crossfadeEnabled) {
                existingEngine?.releaseStandby()
                return@native
            }
            val nextAndSpec = synchronized(lock) {
                nextIndex(1)?.let { index -> queueSpecs.getOrNull(index)?.let { index to it } }
            } ?: return@native
            val (next, spec) = nextAndSpec
            if (preparedStandbyIndex == next || needsResolution(spec)) return@native
            val standby = existingEngine?.getOrCreateStandby() ?: return@native
            bindPlayer(standby, spec, epoch)
            val prepared = standby.media().prepare(spec.toMrl(), *spec.toOptions())
            if (generation.get() == epoch) preparedStandbyIndex = if (prepared) next else -1
        }
    }

    private fun maybeStartCrossfade(positionMs: Long) {
        val settings = playbackSettings
        val stateValue = mutableState.value
        if (!stateValue.isPlaying || !settings.crossfadeEnabled || crossfadeJob?.isActive == true) return
        val durationMs = stateValue.durationMs
        if (durationMs <= settings.crossfadeDurationMs + 1_000L) return
        if (durationMs - positionMs > settings.crossfadeDurationMs) return
        val next = synchronized(lock) { nextIndex(1) } ?: return
        crossfadeJob = scope.launch(nativeWorker.dispatcher) { crossfadeTo(next, settings) }
    }

    private suspend fun crossfadeTo(next: Int, settings: AppSettings) {
        val activeEngine = engine ?: return
        val currentPlayer = activeEngine.activePlayer ?: return
        val nextPlayer = activeEngine.getOrCreateStandby() ?: return
        val (spec, epoch) = synchronized(lock) {
            val spec = queueSpecs.getOrNull(next) ?: return
            spec to generation.get()
        }
        if (needsResolution(spec)) return
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (generation.get() != epoch) return
        try {
            bindPlayer(nextPlayer, spec, epoch)
            nextPlayer.audio().setVolume(0)
            if (!nextPlayer.media().play(spec.toMrl(), *spec.toOptions())) return
            delay(180L)
            val steps = (settings.crossfadeDurationMs / 75L).coerceIn(12L, 160L).toInt()
            val currentVolume = normalizedVolume(queueSpecs.getOrNull(currentIndex))
            val nextVolume = normalizedVolume(spec)
            repeat(steps) { step ->
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (generation.get() != epoch) return
                val progress = (step + 1f) / steps
                val (fadeOut, fadeIn) = desktopCrossfadeLevels(
                    progress = progress,
                    curve = settings.crossfadeCurve,
                    customStrength = settings.customCrossfadeCurveStrength,
                )
                currentPlayer.audio().setVolume((currentVolume * fadeOut).toInt().coerceAtLeast(0))
                nextPlayer.audio().setVolume((nextVolume * fadeIn).toInt().coerceAtLeast(0))
                delay(settings.crossfadeDurationMs / steps.toLong())
            }
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val targetPosition = nextPlayer.status().time().coerceAtLeast(0L)
            val nextEpoch = synchronized(lock) {
                if (generation.get() != epoch || queueSpecs.getOrNull(next)?.id != spec.id) return
                lastUserAction = UserAction.PLAY
                activeEngine.swapPlayers()
                currentIndex = next
                val nextEpoch = invalidateSelection()
                publishQueueState(resetPosition = true, positionMs = targetPosition)
                mutableState.update { it.copy(isPlaying = true) }
                nextEpoch
            }
            attachListener(nextPlayer, spec, nextEpoch)
            improveArtwork(nextEpoch)
            currentPlayer.controls().stop()
            currentPlayer.audio().setVolume(100)
            applyCurrentVolume()
            prepareNext()
        } finally {
            if (crossfadeJob === kotlinx.coroutines.currentCoroutineContext()[Job]) crossfadeJob = null
        }
    }

    private fun cancelCrossfade() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        native("crossfade-stop") {
            existingEngine?.standbyPlayer?.let { standby ->
                runCatching { standby.controls().stop() }
                runCatching { standby.audio().setVolume(100) }
            }
        }
        applyCurrentVolume()
    }

    private fun applyCurrentVolume() = native("volume") {
        val player = existingEngine?.activePlayer ?: return@native
        val spec = synchronized(lock) { queueSpecs.getOrNull(currentIndex) }
        val target = if (lastUserAction == UserAction.PAUSE) 0 else normalizedVolume(spec)
        player.audio().setVolume(target)
    }

    private fun normalizedVolume(spec: MediaItemSpec?): Int {
        val settings = playbackSettings
        if (!settings.volumeNormalizationEnabled || spec == null) return 100
        val gainDb = spec.trackGainDb ?: spec.albumGainDb ?: return 100
        val strength = if (settings.volumeNormalizationStrength.name == "ROUGH") 1.0 else 0.55
        return desktopNormalizedVolume(gainDb, strength)
    }

    private fun smartShuffleOrder(): List<Int> {
        if (queueSpecs.size < 2) return queueSpecs.indices.toList()
        val seed = queueSpecs.fold(17L) { value, item -> 31L * value + item.id.hashCode() }
        val random = Random(seed)
        val remaining = queueSpecs.indices.toMutableList()
        val result = mutableListOf<Int>()
        val start = currentIndex.takeIf { it in remaining } ?: remaining.random(random)
        result += start
        remaining.remove(start)
        while (remaining.isNotEmpty()) {
            val previous = queueSpecs[result.last()]
            val chosen = remaining.minBy { index ->
                val candidate = queueSpecs[index]
                val artistPenalty = if (candidate.artist.equals(previous.artist, true)) 10_000 else 0
                val albumPenalty = if (candidate.album.isNotBlank() && candidate.album.equals(previous.album, true)) 4_000 else 0
                artistPenalty + albumPenalty + random.nextInt(1_000)
            }
            result += chosen
            remaining.remove(chosen)
        }
        return result
    }

    private fun MediaItemSpec.toMrl(): String {
        return if (uri.startsWith("file:")) {
            runCatching { 
                val p = Paths.get(URI(uri))
                if (Files.exists(p)) p.toAbsolutePath().toString() else uri
            }.getOrDefault(uri)
        } else {
            uri
        }
    }

    private var lastLoggedBuffering = -1

    private fun MediaItemSpec.toOptions(): Array<String> {
        val options = mutableListOf<String>()
        httpHeaders.forEach { (name, value) ->
            if (name.equals("User-Agent", ignoreCase = true)) {
                options.add(":http-user-agent=$value")
            }
            if (name.equals("Referer", ignoreCase = true)) {
                options.add(":http-referrer=$value")
                options.add(":http-referer=$value") // Support both spellings
            }
        }
        if (source == SongSource.STREAM) {
            options.add(":network-caching=1500")
            options.add(":http-reconnect=true")
            options.add(":no-http-forward-cookies")
        }
        startAt?.takeIf { it.first == id }?.let { (_, positionMs) ->
            startAt = null
            options.add(":start-time=${positionMs / 1000.0}")
        }
        return options.toTypedArray()
    }

    private companion object {
        private val cachedVlcDir: Path? = vlcDirectory()
    }
}

internal fun desktopCrossfadeLevels(
    progress: Float,
    curve: CrossfadeCurve,
    customStrength: Float,
): Pair<Float, Float> {
    val value = progress.coerceIn(0f, 1f)
    return when (curve) {
        CrossfadeCurve.LINEAR -> 1f - value to value
        CrossfadeCurve.EQUAL_POWER ->
            cos(value * PI.toFloat() / 2f) to sin(value * PI.toFloat() / 2f)
        CrossfadeCurve.SMOOTH -> {
            val smooth = value * value * (3f - 2f * value)
            1f - smooth to smooth
        }
        CrossfadeCurve.CUSTOM -> {
            val strength = customStrength.coerceIn(0.25f, 4f)
            (1f - value).pow(strength) to value.pow(strength)
        }
    }
}

internal fun desktopNormalizedVolume(gainDb: Double, strength: Double): Int {
    val multiplier = 10.0.pow(gainDb * strength.coerceIn(0.0, 1.0) / 20.0).coerceIn(0.25, 1.0)
    return (100.0 * multiplier).toInt().coerceIn(0, 100)
}

private fun vlcDirectory(): Path? {
    val configured = sequenceOf(
        System.getProperty("inami.vlc.dir"),
        System.getenv("INAMI_VLC_HOME"),
        System.getProperty("compose.application.resources.dir")?.let { Paths.get(it).resolve("common").resolve("vlc").toString() },
        System.getProperty("compose.application.resources.dir")?.let { Paths.get(it).resolve("windows").resolve("vlc").toString() },
        System.getProperty("compose.application.resources.dir")?.let { Paths.get(it).resolve("vlc").toString() },
        System.getenv("ProgramFiles")?.let { Paths.get(it).resolve("VideoLAN").resolve("VLC").toString() },
    )
    return configured
        .filterNotNull()
        .map { java.nio.file.Paths.get(it) }
        .firstOrNull { Files.isRegularFile(it.resolve("libvlc.dll")) }
}

private fun MediaItemSpec.toSong() = Song(
    id = id.toLongOrNull() ?: id.hashCode().toLong(),
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUri = artworkUri,
    sourceUri = uri,
    source = source,
    streamSourceUrl = sourceUrl,
    streamSourceBackend = sourceBackend?.let { runCatching { StreamSource.valueOf(it) }.getOrNull() },
    mimeType = mimeType,
    trackGainDb = trackGainDb,
    albumGainDb = albumGainDb,
)

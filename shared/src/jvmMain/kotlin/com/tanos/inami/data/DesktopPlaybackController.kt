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
    private val mutableState = MutableStateFlow(PlaybackState())
    private val mutablePosition = MutableStateFlow(PlaybackPositionState())
    override val state: StateFlow<PlaybackState> = mutableState.asStateFlow()
    override val positionState: StateFlow<PlaybackPositionState> = mutablePosition.asStateFlow()

    private val resolvedSpecs = Collections.synchronizedMap(
        object : LinkedHashMap<String, MediaItemSpec>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MediaItemSpec>): Boolean = size > 64
        }
    )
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
        // Initialization moved to lazy engine and first play call
    }

    private fun createEventListener() = object : MediaPlayerEventAdapter() {
        override fun opening(mediaPlayer: MediaPlayer) {
            if (!isActivePlayer(mediaPlayer)) return
            println("VLC: Opening media...")
            mutableState.update { it.copy(isBuffering = true, isBufferingIndicatorVisible = true) }
        }

        override fun buffering(mediaPlayer: MediaPlayer, newCache: Float) {
            if (!isActivePlayer(mediaPlayer)) return
            val buffering = newCache < 100f
            val percent = newCache.toInt()
            if (buffering && percent % 10 == 0 && percent != lastLoggedBuffering) {
                lastLoggedBuffering = percent
                println("VLC: Buffering $percent%")
            }
            mutableState.update { it.copy(isBuffering = buffering, isBufferingIndicatorVisible = buffering) }
        }

        override fun playing(mediaPlayer: MediaPlayer) {
            if (!isActivePlayer(mediaPlayer)) return
            if (lastUserAction == UserAction.PAUSE) {
                println("VLC: Ignoring stale 'playing' event after pause action")
                mediaPlayer.controls().setPause(true)
                return
            }
            
            val length = mediaPlayer.status().length()
            val mrl = mediaPlayer.media().info()?.mrl()
            println("VLC: Playing (length: ${length}ms, mrl=${mrl?.take(48)}...)")
            
            // Restore volume in case it was muted by pause()
            applyCurrentVolume()
            
            mutableState.update {
                it.copy(
                    isPlaying = true,
                    isBuffering = false,
                    isBufferingIndicatorVisible = false,
                    playbackError = null,
                )
            }
        }

        override fun paused(mediaPlayer: MediaPlayer) {
            if (!isActivePlayer(mediaPlayer)) return
            if (lastUserAction == UserAction.PLAY) {
                println("VLC: Ignoring stale 'paused' event after play action")
                return
            }
            
            println("VLC: Paused")
            mutableState.update { it.copy(isPlaying = false, isBuffering = false) }
        }

        override fun stopped(mediaPlayer: MediaPlayer) {
            if (!isActivePlayer(mediaPlayer)) return
            println("VLC: Stopped")
            mutableState.update { it.copy(isPlaying = false, isBuffering = false) }
        }

        override fun timeChanged(mediaPlayer: MediaPlayer, newTime: Long) {
            if (!isActivePlayer(mediaPlayer)) return
            mutablePosition.value = PlaybackPositionState(
                positionMs = newTime.coerceAtLeast(0),
                bufferedPositionMs = newTime.coerceAtLeast(0),
                sampledAtElapsedRealtimeMs = System.nanoTime() / 1_000_000L,
            )
            maybeStartCrossfade(newTime)
            maybePreloadNext(newTime)
            maybeFetchComments(newTime)
        }

        override fun lengthChanged(mediaPlayer: MediaPlayer, newLength: Long) {
            if (!isActivePlayer(mediaPlayer)) return
            mutableState.update { current ->
                current.copy(
                    durationMs = newLength.coerceAtLeast(0),
                    currentSong = current.currentSong?.copy(durationMs = newLength.coerceAtLeast(0)),
                )
            }
        }

        override fun finished(mediaPlayer: MediaPlayer) {
            if (!isActivePlayer(mediaPlayer) || crossfadeJob?.isActive == true) return
            println("VLC: Finished")
            mediaPlayer.submit { handleFinished(mediaPlayer) }
        }

        override fun error(mediaPlayer: MediaPlayer) {
            if (!isActivePlayer(mediaPlayer)) return
            val lastMrl = mediaPlayer.media().info()?.mrl()
            println("VLC PLAYER ERROR: mrl=$lastMrl")
            cancelCrossfade()
            mutableState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    isBufferingIndicatorVisible = false,
                    playbackError = "VLC could not play this track.",
                )
            }
        }
    }

    fun applySettings(settings: AppSettings) {
        val old = playbackSettings
        playbackSettings = settings
        if (!settings.crossfadeEnabled && old.crossfadeEnabled) cancelCrossfade()
        if (settings.crossfadeEnabled && !old.crossfadeEnabled) {
            preparedStandbyIndex = -1
            existingEngine?.standbyPlayer?.controls()?.stop()
        }
        if (!settings.gaplessPlaybackEnabled && old.gaplessPlaybackEnabled) {
            preparedStandbyIndex = -1
            existingEngine?.standbyPlayer?.controls()?.stop()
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

    suspend fun fadeAndPause() {
        val player = engine?.activePlayer ?: return
        val startVolume = player.audio().volume().coerceAtLeast(0)
        repeat(20) { step ->
            player.audio().setVolume((startVolume * (19 - step) / 20f).toInt())
            delay(100L)
        }
        pause()
        applyCurrentVolume()
    }

    override fun setQueue(items: List<MediaItemSpec>, startIndex: Int): Unit = synchronized(lock) {
        cancelCrossfade()
        resolutionJob?.cancel()
        preloadJob?.cancel()
        commentsJob?.cancel()
        queueSpecs = items
        currentIndex = if (items.isEmpty()) -1 else startIndex.coerceIn(items.indices)
        rebuildPlayOrder()
        publishQueueState(resetPosition = true)
        prepareCurrent()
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
        val player = engine?.activePlayer ?: return unavailable()
        if (currentIndex !in queueSpecs.indices) return
        
        lastUserAction = UserAction.PLAY
        val spec = queueSpecs[currentIndex]
        if (needsResolution(spec)) {
            playCurrent()
            return
        }

        // Update UI state immediately for responsiveness
        mutableState.update { it.copy(isPlaying = true) }
        
        val status = player.status()
        val playerState = status.state()
        val isPaused = playerState == uk.co.caprica.vlcj.player.base.State.PAUSED
        val isTransitioning = playerState == uk.co.caprica.vlcj.player.base.State.OPENING || 
                             playerState == uk.co.caprica.vlcj.player.base.State.BUFFERING
        val hasMedia = player.media().isValid
        
        if (hasMedia && (isPaused || status.isPlaying || isTransitioning)) {
            // Already has the right media and is either playing, paused, or transitioning
            player.controls().setPause(false)
            applyCurrentVolume()
        } else {
            // Need to (re)load media
            playCurrent()
        }
    }

    override fun pause() {
        lastUserAction = UserAction.PAUSE
        cancelCrossfade()
        engine?.let { currentEngine ->
            // Mute and update the UI before pausing both owned players.
            currentEngine.activePlayer?.audio()?.setVolume(0)
            mutableState.update { it.copy(isPlaying = false) }
            currentEngine.activePlayer?.controls()?.setPause(true)
            currentEngine.standbyPlayer?.controls()?.setPause(true)
        }
        mutableState.update { it.copy(isPlaying = false) }
    }

    override fun seekTo(positionMs: Long) {
        cancelCrossfade()
        engine?.activePlayer?.controls()?.setTime(positionMs.coerceAtLeast(0))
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
        val removedCurrent = index == currentIndex
        queueSpecs = queueSpecs.toMutableList().apply { removeAt(index) }
        currentIndex = when {
            queueSpecs.isEmpty() -> -1
            index < currentIndex -> currentIndex - 1
            currentIndex >= queueSpecs.size -> queueSpecs.lastIndex
            else -> currentIndex
        }
        rebuildPlayOrder()
        publishQueueState(resetPosition = removedCurrent)
        if (removedCurrent && currentIndex >= 0) playCurrent()
    }

    override fun removeRecycledSongs(songIds: Set<Long>): Unit = synchronized(lock) {
        if (songIds.isEmpty()) return
        val currentId = queueSpecs.getOrNull(currentIndex)?.id
        queueSpecs = queueSpecs.filterNot { it.id.toLongOrNull() in songIds }
        currentIndex = queueSpecs.indexOfFirst { it.id == currentId }
        rebuildPlayOrder()
        publishQueueState()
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

    override fun reResolveCurrentStream() = Unit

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
        val previousEngine = synchronized(engineLock) {
            if (released) return
            released = true
            engineInstance.also { engineInstance = null }
        }
        scope.cancel()
        endOfTrackStopHandler = null
        synchronized(lock) {
            resolvedSpecs.clear()
            queueSpecs = emptyList()
            playOrder = emptyList()
            currentIndex = -1
            mutableState.value = PlaybackState()
            mutablePosition.value = PlaybackPositionState()
        }
        runCatching { previousEngine?.close() }
    }

    private fun prepareCurrent() {
        val spec = queueSpecs.getOrNull(currentIndex) ?: return
        if (needsResolution(spec)) return // Don't prepare unresolved URLs

        val prepared = runCatching { engine?.activePlayer?.media()?.prepare(spec.toMrl(), *spec.toOptions()) == true }.getOrDefault(false)
        if (!prepared && engine != null) mutableState.update { it.copy(playbackError = "VLC could not open ${spec.title}.") }
    }

    private var isResolving = false

    private fun playCurrent() {
        val spec = synchronized(lock) { queueSpecs.getOrNull(currentIndex) } ?: return
        lastUserAction = UserAction.PLAY
        preparedStandbyIndex = -1
        resolutionJob?.cancel()
        commentsJob?.cancel()

        if (needsResolution(spec)) {
            // Stop any current playback immediately to clear stale finished events 
            // only when we know we have to wait for resolution.
            engine?.activePlayer?.controls()?.stop()
            
            isResolving = true
            resolutionJob = scope.launch {
                try {
                    mutableState.update { it.copy(isBuffering = true, isBufferingIndicatorVisible = true, playbackError = null) }
                    val resolved = resolveSpec(spec)
                    if (resolved != null) {
                        synchronized(lock) {
                            if (released) return@launch
                            if (currentIndex in queueSpecs.indices && queueSpecs[currentIndex].id == spec.id) {
                                queueSpecs = queueSpecs.toMutableList().apply { this[currentIndex] = resolved }
                                resolvedSpecs[spec.id] = resolved
                                publishQueueState(resetPosition = false)

                                val mrl = resolved.toMrl()
                                val options = resolved.toOptions()
                                println("VLC: Playing resolved track ${resolved.title} (MRL: ${mrl.take(100)}...)")

                                val played = runCatching {
                                    if (options.isEmpty()) {
                                        engine?.activePlayer?.media()?.play(mrl) == true
                                    } else {
                                        engine?.activePlayer?.media()?.play(mrl, *options) == true
                                    }
                                }.getOrDefault(false)
                                if (!played) unavailable("VLC could not play ${resolved.title}.")
                                applyCurrentVolume()
                                prepareNext()
                            }
                        }
                    } else {
                        println("Resolution failed for ${spec.title} (ID: ${spec.id})")
                        mutableState.update { it.copy(isBuffering = false, isBufferingIndicatorVisible = false, playbackError = "Resolution failed for ${spec.title}") }
                    }
                } finally {
                    isResolving = false
                }
            }
            return
        }

        val mrl = spec.toMrl()
        val options = spec.toOptions()
        println("VLC: Playing local track ${spec.title} (MRL: $mrl)")
        
        val played = runCatching { 
            if (options.isEmpty()) {
                engine?.activePlayer?.media()?.play(mrl) == true
            } else {
                engine?.activePlayer?.media()?.play(mrl, *options) == true 
            }
        }.getOrDefault(false)
        
        if (!played) unavailable("VLC could not play ${spec.title}.")
        applyCurrentVolume()
        prepareNext()
    }

    private fun needsResolution(spec: MediaItemSpec): Boolean {
        if (spec.source != SongSource.STREAM) return false
        val uri = spec.uri
        return uri.startsWith("https://music.youtube.com") || uri.startsWith("https://www.youtube.com") || uri.startsWith("https://youtube.com") || uri.startsWith("youtube://") || uri.startsWith("soulseek://")
    }

    private suspend fun resolveSpec(spec: MediaItemSpec): MediaItemSpec? {
        resolvedSpecs[spec.id]?.let { return it }
        val streaming = streamingService ?: return null
        val backend = runCatching { StreamSource.valueOf(spec.sourceBackend ?: "") }.getOrNull() ?: StreamSource.NEWPIPE
        val track = RemoteTrack(
            sourceId = spec.id,
            sourceUrl = spec.sourceUrl ?: spec.uri,
            title = spec.title,
            artist = spec.artist,
            album = spec.album,
            durationMs = spec.durationMs,
            thumbnailUrl = spec.artworkUri,
            backend = backend,
        )
        return streaming.resolve(track, playbackSettings).getOrNull()
    }

    private fun maybePreloadNext(positionMs: Long) {
        val durationMs = mutableState.value.durationMs
        if (durationMs <= 0) return
        val thresholdReached = positionMs > 10_000L || positionMs > durationMs * 0.2
        if (thresholdReached && preloadJob?.isActive != true) {
            val next = synchronized(lock) { nextIndex(1) } ?: return
            val spec = synchronized(lock) { queueSpecs.getOrNull(next) } ?: return
            if (needsResolution(spec) && !resolvedSpecs.containsKey(spec.id)) {
                preloadJob = scope.launch {
                    val resolved = resolveSpec(spec)
                    if (resolved != null) {
                        synchronized(lock) {
                            if (released) return@launch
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

    private fun handleFinished(player: MediaPlayer): Unit = synchronized(lock) {
        if (!isActivePlayer(player)) return@synchronized
        
        if (isResolving) {
            println("VLC: Finished event ignored because resolution is in progress.")
            return@synchronized
        }
        
        if (endOfTrackStopHandler?.invoke() == true) {
            mutableState.update { it.copy(isPlaying = false) }
            return
        }
        if (mutableState.value.repeatMode == RepeatMode.ONE) {
            playCurrent()
            return
        }
        val next = nextIndex(1)
        if (next == null) {
            println("VLC: Finished (End of queue)")
            mutableState.update { it.copy(isPlaying = false) }
        } else {
            val playTime = player.status().time()
            val duration = player.status().length()
            // If the song finished in less than 2 seconds, but its duration is reported as much longer,
            // it's likely an error (stream closed early), so we show an error instead of skipping.
            if (playTime < 2000 && duration > 5000) {
                println("VLC: Finished too early (playTime=${playTime}ms, duration=${duration}ms). Treating as error.")
                mutableState.update { it.copy(isPlaying = false, playbackError = "The stream was closed unexpectedly.") }
                return@synchronized
            }

            val nextSpec = queueSpecs.getOrNull(next)
            println("VLC: Finished (Skipping to next: ${nextSpec?.title})")
            currentIndex = next
            publishQueueState(resetPosition = true)
            val gaplessReady = playbackSettings.gaplessPlaybackEnabled &&
                !playbackSettings.crossfadeEnabled && preparedStandbyIndex == next
            if (gaplessReady) {
                lastUserAction = UserAction.PLAY
                engine?.swapPlayers()
                preparedStandbyIndex = -1
                engine?.activePlayer?.controls()?.play()
                applyCurrentVolume()
                prepareNext()
            } else {
                playCurrent()
            }
        }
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
        mutableState.update { it.copy(isPlaying = false, playbackError = message) }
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
        val listener = createEventListener()
        runCatching {
            DesktopPlayerPool(
                createPlayer = {
                    val player = factory.mediaPlayers().newMediaPlayer()
                    try {
                        player.events().addMediaPlayerEventListener(listener)
                        player
                    } catch (error: Throwable) {
                        player.release()
                        throw error
                    }
                },
                releasePlayer = { player ->
                    try {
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

    private fun isActivePlayer(player: MediaPlayer): Boolean = engine?.activePlayer === player

    private fun prepareNext() {
        val settings = playbackSettings
        if (!settings.gaplessPlaybackEnabled && !settings.crossfadeEnabled) {
            existingEngine?.releaseStandby()
            return
        }
        val next = synchronized(lock) { nextIndex(1) } ?: return
        if (preparedStandbyIndex == next) return
        val spec = synchronized(lock) { queueSpecs.getOrNull(next) } ?: return
        scope.launch {
            val standby = engine?.getOrCreateStandby() ?: return@launch
            runCatching { standby.controls().stop() }
            val prepared = runCatching { standby.media().prepare(spec.toMrl(), *spec.toOptions()) == true }.getOrDefault(false)
            preparedStandbyIndex = if (prepared) next else -1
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
        crossfadeJob = scope.launch { crossfadeTo(next, settings) }
    }

    private suspend fun crossfadeTo(next: Int, settings: AppSettings) {
        val activeEngine = engine ?: return
        val currentPlayer = activeEngine.activePlayer ?: return
        val nextPlayer = activeEngine.getOrCreateStandby() ?: return
        val spec = synchronized(lock) { queueSpecs.getOrNull(next) } ?: return
        try {
            nextPlayer.audio().setVolume(0)
            if (!nextPlayer.media().play(spec.toMrl(), *spec.toOptions())) return
            delay(180L)
            val steps = (settings.crossfadeDurationMs / 75L).coerceIn(12L, 160L).toInt()
            val currentVolume = normalizedVolume(queueSpecs.getOrNull(currentIndex))
            val nextVolume = normalizedVolume(spec)
            repeat(steps) { step ->
                if (!scope.isActive) return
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
            val targetPosition = nextPlayer.status().time().coerceAtLeast(0L)
            synchronized(lock) {
                lastUserAction = UserAction.PLAY
                activeEngine.swapPlayers()
                currentPlayer.controls().stop()
                currentPlayer.audio().setVolume(100)
                currentIndex = next
                preparedStandbyIndex = -1
                publishQueueState(resetPosition = true, positionMs = targetPosition)
                mutableState.update { it.copy(isPlaying = true) }
            }
            applyCurrentVolume()
            prepareNext()
        } finally {
            crossfadeJob = null
        }
    }

    private fun cancelCrossfade() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        existingEngine?.standbyPlayer?.let { standby ->
            runCatching { standby.controls().stop() }
            runCatching { standby.audio().setVolume(100) }
        }
        applyCurrentVolume()
    }

    private fun applyCurrentVolume() {
        val player = existingEngine?.activePlayer ?: return
        val target = if (lastUserAction == UserAction.PAUSE) 0 else normalizedVolume(queueSpecs.getOrNull(currentIndex))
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

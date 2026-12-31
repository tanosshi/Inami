package com.tanos.inami.playback

import com.tanos.inami.data.SongTrimRepository
import com.tanos.inami.data.ProcessingBypass
import kotlinx.coroutines.flow.first
import android.provider.MediaStore
import com.tanos.inami.data.external.ExternalPlayRequest
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.guava.future
import com.tanos.inami.data.AmbienceToggle
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.MusicRepository
import com.google.common.util.concurrent.ListenableFuture
import android.app.ActivityManager
import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.SeekParameters
import com.tanos.inami.playback.session.CachingNotificationProvider
import com.tanos.inami.playback.session.SessionArtworkBitmapLoader
import com.tanos.inami.playback.session.SessionArtworkPlayer
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SmartShuffleRepository
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.externalaudio.ExternalAudioState
import com.tanos.inami.externalaudio.UsbAudioSupportLevel
import com.tanos.inami.playback.external.ExternalAudioOutputCoordinator
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.model.ExternalAudioSettings
import com.tanos.inami.model.DEFAULT_NOTIFICATION_PLAYER_ACTIONS
import com.tanos.inami.model.NormalizationMode
import com.tanos.inami.model.PlaybackRate
import com.tanos.inami.model.SoundShape
import com.tanos.inami.model.NotificationPlayerAction
import com.tanos.inami.playback.audio.AndroidOutputRouteMonitor
import com.tanos.inami.playback.audio.SoundShapeRuntime
import com.tanos.inami.playback.audio.SystemAudioEffectsBridge
import com.tanos.inami.playback.audio.equalizer.EqualizerRuntime
import com.tanos.inami.data.analysis.LoudnessProbe
import com.tanos.inami.data.analysis.SongAnalysisRepository
import com.tanos.inami.playback.queue.MediaItemMapper
import com.tanos.inami.playback.queue.PlaybackQueuePersistence
import com.tanos.inami.playback.session.CarLibrary
import com.tanos.inami.playback.session.InamiLibrarySessionCallback
import com.tanos.inami.playback.session.NotificationMediaButtons
import com.tanos.inami.playback.session.smallIconRes
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.model.Song

@UnstableApi
@AndroidEntryPoint
class InamiPlaybackService : MediaLibraryService(), InamiLibrarySessionCallback.Handler {

    @Inject lateinit var playerFactory: InamiPlayerFactory
    @Inject lateinit var sleepTimer: SleepTimerControllerImpl
    @Inject lateinit var interactionClock: UserInteractionClock
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var smartShuffleRepository: SmartShuffleRepository
    @Inject lateinit var loudnessProbe: LoudnessProbe
    @Inject lateinit var songAnalysisRepository: SongAnalysisRepository
    @Inject lateinit var onlinePickSchedule: OnlinePickSchedule
    @Inject lateinit var smartShuffleReadiness: SmartShuffleReadiness
    @Inject lateinit var externalAudioManager: ExternalAudioManager
    @Inject lateinit var externalAudioOutputCoordinator: ExternalAudioOutputCoordinator
    @Inject lateinit var processingBypass: ProcessingBypass
    @Inject lateinit var soundShapeRuntime: SoundShapeRuntime
    @Inject lateinit var outputRouteMonitor: AndroidOutputRouteMonitor
    @Inject lateinit var equalizerRuntime: EqualizerRuntime
    @Inject lateinit var playStatsRepository: PlayStatsRepository
    @Inject lateinit var musicRepository: MusicRepository
    @Inject lateinit var carLibrary: CarLibrary
    @Inject lateinit var sessionListeners: Set<@JvmSuppressWildcards PlaybackSessionListener>
    @Inject lateinit var localController: Lazy<PlayerControllerImpl>
    @Inject lateinit var trackGap: TrackGap
    @Inject lateinit var songTrims: SongTrimRepository
    @Inject lateinit var queuePersistence: PlaybackQueuePersistence
    @Inject lateinit var ambienceToggle: AmbienceToggle
    @Inject lateinit var telemetryRepository: TelemetryRepository
    @Inject @Dispatcher(InamiDispatcher.Default) lateinit var defaultDispatcher: CoroutineDispatcher

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val playbackAnalysis by lazy { PlaybackAnalysis(songAnalysisRepository, loudnessProbe, serviceScope) }

    private var deck: PlayerDeck? = null
    private var player: SwitchablePlayer? = null
    private var crossfade: CrossfadeController? = null
    private var trimPlayback: TrimPlayback? = null
    private val seekModeHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val restoreKeyframeSeeks = Runnable {
        deck?.all?.forEach { it.exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC) }
    }
    private var autoSleep: AutomaticSleepTimerEngine? = null
    private var processing: AudioProcessingConfig? = null
    private var volumeNormalizationEnabled = false
    private var session: MediaLibrarySession? = null
    private var artworkLoader: SessionArtworkBitmapLoader? = null
    private lateinit var notificationProvider: CachingNotificationProvider
    private var notificationActions: List<NotificationPlayerAction> = DEFAULT_NOTIFICATION_PLAYER_ACTIONS
    private var smartShuffleEnabled = false
    private var appliedNotificationButtons: List<Any> =
        listOf(DEFAULT_NOTIFICATION_PLAYER_ACTIONS, false, false, Player.REPEAT_MODE_OFF, false)
    private var becomingNoisy: BecomingNoisyReceiver? = null
    private var playOnHeadphones: PlayOnHeadphones? = null
    private var gaplessPlaybackConfig = GaplessPlaybackConfig()
    private var externalAudioSettings = ExternalAudioSettings()
    private var smartShuffleController: SmartShuffleController? = null
    private var queueRestoreJob: Job? = null
    private var playbackGraphStarted = false
    private var systemAudioEffectsEnabled = false

    @Volatile private var normalizationMode: NormalizationMode = NormalizationMode.OFF
    @Volatile private var preAmpDb: Float = 0f

    override fun onCreate() {
        super.onCreate()
        notificationProvider = CachingNotificationProvider(this)
        setMediaNotificationProvider(notificationProvider)

        val deck = PlayerDeck(create = playerFactory::create, setUp = ::setUpSpare).also { this.deck = it }
        val exo = deck.player.also { player = it }

        exo.addListener(playerListener)
        val trimPlayback = TrimPlayback(exo, songTrims, crossfade = { crossfade }).also { this.trimPlayback = it }
        queuePersistence.attach(exo, serviceScope)
        sleepTimer.attach(CrossfadeAwarePlayer(exo, beforePlayPause = { play -> if (!play) trackGap.cancel() }, skipPastFadeTarget = { null }))

        val callback = InamiLibrarySessionCallback(
            handler = this,
            ownPackage = packageName,
            library = carLibrary,
            scope = serviceScope,
        )
        val sessionPlayer = CrossfadeAwarePlayer(
            player = exo,
            beforePlayPause = { play ->
                if (!play) trackGap.cancel()
                deck.active.pauseFade.request()
                // Halfway through a crossfade the song that fades in is heard as well.
                if (crossfade?.isBusy == true) deck.spare?.pauseFade?.request()
            },
            startOfCurrentMs = trimPlayback::startOfCurrentMs,
            skipPastFadeTarget = { crossfade?.skipPastFadeTargetIndex() },
        )
        session = MediaLibrarySession.Builder(this, SessionArtworkPlayer(sessionPlayer), callback)
            .setId(SESSION_ID)
            .setSessionActivity(buildSessionActivityIntent())
            .setBitmapLoader(SessionArtworkBitmapLoader(this).also { artworkLoader = it })
            .setMediaButtonPreferences(NotificationMediaButtons.create(DEFAULT_NOTIFICATION_PLAYER_ACTIONS))
            .build()

        becomingNoisy = BecomingNoisyReceiver(this) {
            trackGap.cancel()
            deck.all.forEach { it.pauseFade.cancelRequest() }
            sleepTimer.cancel()
        }.also { it.register() }

        crossfade = CrossfadeController(
            deck = deck,
            scope = serviceScope,
            onIncomingQueued = { incoming, item ->
                incoming.volumeNormalizer.plan(item.mediaId, playbackAnalysis.loudnessOf(item), null, null)
                applyGainFor(item, incoming)
            },
            onTargetChanged = { target -> session?.setCrossfadeTarget(target) },
            // "End of current track" must pause at the natural track boundary — the next song
            // may not start playing early on the overlap player.
            isSuppressed = { sleepTimer.state.value is SleepTimerState.EndOfTrack },
            planFor = { outgoing, incoming, outgoingDurationMs, fadeMs ->
                // The analysis describes whole songs; one that is trimmed gets the fixed fade.
                if (trimPlayback.isTrimmed(outgoing) || trimPlayback.isTrimmed(incoming)) {
                    null
                } else {
                    CrossfadePlanner.plan(
                        outgoing = playbackAnalysis.analysisOf(outgoing),
                        incoming = playbackAnalysis.analysisOf(incoming),
                        outgoingDurationMs = outgoingDurationMs,
                        incomingDurationMs = incoming.mediaMetadata.durationMs ?: 0L,
                        userFadeMs = fadeMs,
                    )
                }
            },
        )

        trimPlayback.start(serviceScope)
        observeSettings(deck)
        observeGaplessPlayback(exo)
        observeCrossfade()
        observeVolumeNormalization()
        observeExternalAudioLifecycle(exo)
        observeSystemAudioEffects()
        observeAudioPathChanges(exo)
        sessionListeners.forEach { it.onSessionCreated(sessionPlayer) }
    }

    /**
     * Sleep timer, system effects and Smart Shuffle are built on the first play request, not on bind: the service is
     * started before the user acts, and a cold media-button start must not pay for machinery a paused session never uses.
     */
    private fun startPlaybackGraph() {
        if (playbackGraphStarted) return
        val exo = player ?: return
        playbackGraphStarted = true
        deck?.all?.forEach(::attachSystemEffects)
        smartShuffleController = SmartShuffleController(
            player = exo,
            repository = smartShuffleRepository,
            scope = serviceScope,
            defaultDispatcher = defaultDispatcher,
            loudnessProbe = loudnessProbe,
            pickSchedule = onlinePickSchedule,
            readiness = smartShuffleReadiness,
        ).also { controller ->
            controller.setEnabled(smartShuffleEnabled)
            controller.start()
        }
        autoSleep = AutomaticSleepTimerEngine(
            context = this,
            player = exo,
            sleepTimer = sleepTimer,
            settingsRepository = settingsRepository,
            scope = serviceScope,
            interactionClock = interactionClock,
        ).also { it.start() }
        observeWindDown()
    }

    /** The second player joins later and has to sound like the first from its first sample. */
    private fun setUpSpare(spare: InamiPlayer) {
        spare.volumeNormalizer.configure(volumeNormalizationEnabled)
        spare.exoPlayer.pauseAtEndOfMediaItems = gaplessPlaybackConfig.pauseAtEndOfMediaItems
        processing?.let { applyProcessing(it, spare) }
        if (playbackGraphStarted) attachSystemEffects(spare)
    }

    private fun attachSystemEffects(target: InamiPlayer) {
        target.systemEffects = SystemAudioEffectsBridge(this).also {
            it.attach(target.exoPlayer)
            it.setEnabled(systemAudioEffectsEnabled)
        }
    }

    private fun observeWindDown() {
        val timerNear = sleepTimer.state.map { state ->
            state is SleepTimerState.EndOfTrack ||
                (state is SleepTimerState.Running && state.remainingMs <= WIND_DOWN_MS)
        }
        val bedtimeNear = flow {
            while (true) {
                emit(autoSleep?.isBedtimeApproaching() == true)
                delay(WIND_DOWN_BEDTIME_CHECK_MS)
            }
        }
        combine(timerNear, bedtimeNear) { timer, bedtime -> timer || bedtime }
            .distinctUntilChanged()
            .onEach { near -> smartShuffleController?.setWindDown(near) }
            .launchIn(serviceScope)
    }

    // Decoder, resampling and USB stream plans are fixed at prepare; re-prepare in place so a change is heard at once.
    @kotlin.OptIn(FlowPreview::class)
    private fun observeAudioPathChanges(player: Player) {
        combine(
            settingsRepository.observeSettings().map { it.externalAudio.audioPathKey() },
            outputRouteMonitor.path.map { it.route.mixerRateHz },
        ) { settingsKey, mixerRate -> settingsKey to mixerRate }
            .distinctUntilChanged()
            .drop(1)
            .debounce(AUDIO_PATH_REAPPLY_DEBOUNCE_MS)
            .onEach { reapplyAudioPath(player) }
            .launchIn(serviceScope)
    }

    private fun reapplyAudioPath(player: Player) {
        if (player.mediaItemCount == 0 || player.playbackState == Player.STATE_IDLE) return
        val index = player.currentMediaItemIndex
        val position = player.currentPosition
        val playWhenReady = player.playWhenReady
        Log.i(AUDIO_PATH_TAG, "audioPath reapply index=$index positionMs=$position playing=$playWhenReady")
        player.stop()
        player.seekTo(index, position)
        player.prepare()
        player.playWhenReady = playWhenReady
    }

    private fun observeSystemAudioEffects() {
        combine(
            settingsRepository.observeSettings(),
            externalAudioManager.state,
            processingBypass.active,
        ) { settings, externalState, bypass ->
            // Dolby Atmos and peers re-open Android's USB route; never announce a session while the DAC is ours.
            val direct = externalState.diagnostics.directPcmActive || externalAudioOutputCoordinator.directOutputExpected()
            settings.externalAudio.systemAudioEffects && !direct && !bypass
        }
            .distinctUntilChanged()
            .onEach { enabled ->
                systemAudioEffectsEnabled = enabled
                deck?.all?.forEach { it.systemEffects?.setEnabled(enabled) }
            }
            .launchIn(serviceScope)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        session

    override fun onTaskRemoved(rootIntent: Intent?) {
        queuePersistence.saveNow()
        if (trackGap.waiting.value) return
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
            if (getSystemService(ActivityManager::class.java).appTasks.isEmpty()) localController.get().disconnectWhileIdle()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        seekModeHandler.removeCallbacks(restoreKeyframeSeeks)
        queuePersistence.saveNow()
        queuePersistence.detach()
        sessionListeners.forEach(PlaybackSessionListener::onSessionReleased)
        externalAudioManager.closeActiveStream()
        equalizerRuntime.setBitPerfectForcedBypass(false)
        smartShuffleController?.release()
        smartShuffleController = null
        playbackAnalysis.release()
        trackGap.cancel()
        serviceScope.cancel()
        becomingNoisy?.unregister()
        becomingNoisy = null
        playOnHeadphones?.setEnabled(false)
        playOnHeadphones = null
        autoSleep?.release()
        autoSleep = null
        sleepTimer.release()
        crossfade?.release()
        crossfade = null
        session?.run {
            player.removeListener(playerListener)
            release()
        }
        deck?.release()
        deck = null
        session = null
        artworkLoader?.release()
        artworkLoader = null
        player = null
        super.onDestroy()
    }


    override fun onSleepStart(durationMs: Long, fadeOut: Boolean) =
        sleepTimer.start(durationMs, fadeOut)

    override fun onSleepEndOfTrack() = sleepTimer.startEndOfTrack()

    override fun onSleepExtend(extraMs: Long) = sleepTimer.extend(extraMs)

    override fun onSleepCancel() = sleepTimer.cancel()

    override fun onToggleNormalize(enabled: Boolean) {
        normalizationMode = if (enabled) NormalizationMode.TRACK else NormalizationMode.OFF
        deck?.all?.forEach { it.loudnessEnhancer.setEnabled(normalizationMode != NormalizationMode.OFF || preAmpDb != 0f) }
        applyGainFor(player?.currentMediaItem)
    }

    override fun onToggleShuffle() {
        player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    override fun onControllerConnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
        if (controller.packageName != packageName || session.isMediaNotificationController(controller)) return
        if (queueRestoreJob != null) return
        queueRestoreJob = serviceScope.launch {
            val restored = try {
                queuePersistence.load()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(QUEUE_RESTORE_TAG, "saved queue could not be restored", failure)
                null
            } ?: return@launch
            player?.let { queuePersistence.restoreInto(it, restored) }
        }
    }

    // Android kills a playback service that never shows its notification, so a cold start from media buttons
    override fun resumptionQueue(isForPlayback: Boolean): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
        serviceScope.future {
            if (isForPlayback) startPlaybackGraph()
            val saved = if (isForPlayback) queuePersistence.loadForHeadlessPlayback(::songsToResumeWith) else queuePersistence.load()
            if (saved != null) {
                player?.let { exo ->
                    exo.shuffleModeEnabled = saved.shuffleEnabled
                    exo.repeatMode = saved.repeatMode
                    if (isForPlayback) queuePersistence.expect(exo, saved)
                }
                if (isForPlayback) {
                    // Songs without their audio address are looked up by the app's controller, so it has to be there.
                    if (queueRestoreJob == null) queueRestoreJob = Job().apply { complete() }
                    localController.get().connect()
                }
                return@future MediaSession.MediaItemsWithStartPosition(saved.items, saved.startIndex, saved.startPositionMs)
            }
            val songs = songsToResumeWith()
            check(songs.isNotEmpty()) { "Nothing to resume" }
            MediaSession.MediaItemsWithStartPosition(songs, 0, C.TIME_UNSET)
        }

    /** Songs on this phone, which play without a connection: the latest played, or else the latest added. */
    private suspend fun songsToResumeWith(): List<MediaItem> {
        val recentIds = playStatsRepository.observeRecentPlays(startSec = null, endSec = null, limit = RESUMPTION_LOOKBACK)
            .first()
            .map { it.songId }
            .distinct()
        return onThisPhone(musicRepository.getPlayableSongs(recentIds))
            .ifEmpty { onThisPhone(musicRepository.observeRecentlyAddedSongs(RESUMPTION_LOOKBACK).first()) }
    }

    private fun onThisPhone(songs: List<Song>): List<MediaItem> = songs.asSequence()
        .filterNot { LibraryStreams.isStream(it.sourceUri) }
        .take(RESUMPTION_QUEUE_SIZE)
        .map(MediaItemMapper::fromSong)
        .toList()

    override fun requestedQueue(item: MediaItem): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
        serviceScope.future {
            startPlaybackGraph()
            val spoken = item.requestMetadata.searchQuery
            if (spoken == null) {
                val (items, index) = requireNotNull(carLibrary.queueFor(item.mediaId)) { "Not in the library any more" }
                return@future MediaSession.MediaItemsWithStartPosition(items, index, C.TIME_UNSET)
            }
            if (spoken.isBlank()) {
                // "Play music": go on with what is there.
                val exo = player
                if (exo == null || exo.mediaItemCount == 0) return@future resumptionQueue(isForPlayback = true).await()
                return@future MediaSession.MediaItemsWithStartPosition(
                    List(exo.mediaItemCount, exo::getMediaItemAt),
                    exo.currentMediaItemIndex,
                    exo.currentPosition,
                )
            }
            val extras = item.requestMetadata.extras
            val songs = carLibrary.search(
                ExternalPlayRequest.Search(
                    query = spoken,
                    focus = extras?.getString(MediaStore.EXTRA_MEDIA_FOCUS),
                    artist = extras?.getString(MediaStore.EXTRA_MEDIA_ARTIST),
                    album = extras?.getString(MediaStore.EXTRA_MEDIA_ALBUM),
                    title = extras?.getString(MediaStore.EXTRA_MEDIA_TITLE),
                ),
                toPlay = true,
            )
            check(songs.isNotEmpty()) { "Nothing in the library matches" }
            MediaSession.MediaItemsWithStartPosition(songs.map(MediaItemMapper::fromSong), 0, C.TIME_UNSET)
        }

    // The next controller seek is exact so a skipped part never cuts into music; scrubbing keeps faster keyframe seeks.
    override fun onExactNextSeek() {
        val current = player ?: return
        seekModeHandler.removeCallbacks(restoreKeyframeSeeks)
        current.active.setSeekParameters(SeekParameters.EXACT)
        seekModeHandler.postDelayed(restoreKeyframeSeeks, EXACT_SEEK_WINDOW_MS)
    }

    override fun onExternalControl(source: String, action: String) {
        telemetryRepository.record("mediaControl", "$source:$action")
    }

    override fun onToggleAmbience() {
        ambienceToggle.toggle()
    }

    override fun onCycleAutoplay() {
        player?.let { current ->
            current.repeatMode = when (current.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    private fun prefetchNextArtwork(player: Player) {
        val loader = artworkLoader ?: return
        val next = player.nextMediaItemIndex
        if (next != C.INDEX_UNSET) loader.prefetch(player.getMediaItemAt(next).mediaMetadata)
    }

    private fun updateNotificationButtons(player: Player) {
        val ambienceOn = NotificationPlayerAction.AMBIENCE in notificationActions && ambienceToggle.isOn.value
        val key = listOf(notificationActions, player.shuffleModeEnabled, smartShuffleEnabled, player.repeatMode, ambienceOn)
        if (key == appliedNotificationButtons) return
        appliedNotificationButtons = key
        session?.setMediaButtonPreferences(
            NotificationMediaButtons.create(
                actions = notificationActions,
                shuffleEnabled = player.shuffleModeEnabled,
                smartShuffleEnabled = smartShuffleEnabled,
                repeatMode = player.repeatMode,
                ambienceOn = ambienceOn,
            ),
        )
    }

    private fun observeSettings(deck: PlayerDeck) {
        val player = deck.player
        combine(settingsRepository.observeSettings(), processingBypass.active) { settings, bypass ->
            AudioProcessingConfig(
                skipSilence = settings.skipSilence && !bypass,
                fadeOnPause = settings.fadeOnPause && !bypass,
                rate = if (bypass) PlaybackRate() else settings.playbackRate,
                normalizationMode = if (bypass) NormalizationMode.OFF else settings.normalizationMode,
                preAmpDb = if (bypass) 0f else settings.preAmpDb,
                shape = if (bypass) SoundShape() else settings.soundShape,
                bitPerfectBypass = bypass,
            )
        }
            .distinctUntilChanged()
            .onEach { config ->
                processing = config
                deck.all.forEach { applyProcessing(config, it) }
                normalizationMode = config.normalizationMode
                preAmpDb = config.preAmpDb
                soundShapeRuntime.shape = config.shape
                equalizerRuntime.setBitPerfectForcedBypass(config.bitPerfectBypass)
                applyGainFor(player.currentMediaItem)
            }
            .launchIn(serviceScope)

        settingsRepository.observeSettings()
            .map { it.smartShuffleEnabled }
            .distinctUntilChanged()
            .onEach { enabled ->
                smartShuffleEnabled = enabled
                smartShuffleController?.setEnabled(enabled)
                updateNotificationButtons(player)
            }
            .launchIn(serviceScope)

        settingsRepository.observeSettings()
            .map { it.playAlongsideApps }
            .distinctUntilChanged()
            // Without audio focus no other app pauses or lowers Inami, and Inami does not pause them.
            .onEach { alongside -> deck.handleAudioFocus = !alongside }
            .launchIn(serviceScope)

        settingsRepository.observeSettings()
            .map { it.playOnHeadphones }
            .distinctUntilChanged()
            .onEach { enabled ->
                if (enabled && playOnHeadphones == null) {
                    playOnHeadphones = PlayOnHeadphones(
                        context = this,
                        isPaused = { player.mediaItemCount > 0 && !player.playWhenReady },
                        play = {
                            if (player.playbackState == Player.STATE_IDLE) player.prepare()
                            player.play()
                        },
                    )
                }
                playOnHeadphones?.setEnabled(enabled)
            }
            .launchIn(serviceScope)

        settingsRepository.observeSettings()
            .map { it.notificationPlayerActions }
            .distinctUntilChanged()
            .onEach { actions ->
                notificationActions = actions
                updateNotificationButtons(player)
            }
            .launchIn(serviceScope)

        settingsRepository.observeSettings()
            .map { it.notificationSmallIcon }
            .distinctUntilChanged()
            .onEach { icon ->
                notificationProvider.setSmallIcon(icon.smallIconRes())
                triggerNotificationUpdate()
            }
            .launchIn(serviceScope)

        ambienceToggle.isOn
            .onEach { updateNotificationButtons(player) }
            .launchIn(serviceScope)
    }

    private fun applyProcessing(config: AudioProcessingConfig, target: InamiPlayer) {
        target.exoPlayer.skipSilenceEnabled = config.skipSilence
        target.pauseFade.enabled = config.fadeOnPause
        target.exoPlayer.playbackParameters = PlaybackParameters(config.rate.speed, config.rate.pitch)
        target.loudnessEnhancer.setEnabled(config.normalizationMode != NormalizationMode.OFF || config.preAmpDb != 0f)
    }

    private val playerListener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) crossfade?.onQueueChanged()
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            crossfade?.onPlaybackParametersChanged(playbackParameters)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            crossfade?.onTransition(mediaItem, reason)
            planNormalization()
            applyGainFor(mediaItem)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            crossfade?.onPositionDiscontinuity(reason)
            if (reason == Player.DISCONTINUITY_REASON_SEEK && trackGap.waiting.value) player?.play()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) startPlaybackGraph()
            crossfade?.onPlayWhenReadyChanged(playWhenReady)
            handleExternalAudioPlayWhenReady(playWhenReady)
            if (!shouldResumeAfterTrackGap(playWhenReady, reason, player?.playbackState, gaplessPlaybackConfig)) {
                when {
                    playWhenReady -> trackGap.onPlaying(serviceScope)
                    reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> trackGap.cancel()
                }
                return
            }
            if (sleepTimer.state.value is SleepTimerState.EndOfTrack) {
                sleepTimer.cancel()
                return
            }
            Log.i(
                GAPLESS_PLAYBACK_TAG,
                "player=primary event=nonGaplessPauseScheduled delayMs=${gaplessPlaybackConfig.gapMs} " +
                    "index=${player?.currentMediaItemIndex}",
            )
            trackGap.start(serviceScope, gaplessPlaybackConfig.gapMs) {
                val current = player ?: return@start
                if (
                    !shouldResumeAfterTrackGap(
                        current.playWhenReady,
                        reason,
                        current.playbackState,
                        gaplessPlaybackConfig,
                    )
                ) {
                    trackGap.cancel()
                } else {
                    Log.i(
                        GAPLESS_PLAYBACK_TAG,
                        "player=primary event=nonGaplessResume index=${current.currentMediaItemIndex}",
                    )
                    current.play()
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_BUFFERING && player?.playWhenReady == true) startPlaybackGraph()
            crossfade?.onPlaybackStateChanged(playbackState)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            player?.let(::updateNotificationButtons)
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED)) {
                prefetchNextArtwork(player)
            }
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) {
                planNormalization()
            }
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED)) {
                playbackAnalysis.prefetchAround(player) {
                    planNormalization()
                    crossfade?.onAnalysisLoaded()
                }
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            player?.let(::updateNotificationButtons)
        }
    }

    private fun observeExternalAudioLifecycle(player: Player) {
        combine(settingsRepository.observeSettings(), externalAudioManager.state) { settings, state ->
            ExternalAudioLifecycleSnapshot(settings.externalAudio, state)
        }
            .distinctUntilChanged()
            .onEach { snapshot ->
                externalAudioSettings = snapshot.settings
                val preferredDeviceId = snapshot.settings.preferredDeviceId
                if (snapshot.state.selectedDeviceId == null &&
                    preferredDeviceId != null &&
                    externalAudioManager.restorePreferredDevice(preferredDeviceId)
                ) {
                    return@onEach
                }

                val selected = snapshot.state.devices.firstOrNull {
                    it.id == snapshot.state.selectedDeviceId
                }

                if (snapshot.settings.mode != ExternalAudioMode.ANDROID_AUDIO && player.playWhenReady) {
                    when {
                        selected != null &&
                            !selected.hasPermission &&
                            snapshot.state.permissionPendingDeviceId == null &&
                            snapshot.state.diagnostics.lastError !=
                            com.tanos.inami.externalaudio.ExternalAudioError.PermissionDenied ->
                            externalAudioManager.requestPermission(selected.id)
                        selected?.hasPermission == true &&
                            selected.supportLevel == UsbAudioSupportLevel.DESCRIPTORS_PARSED ->
                            externalAudioManager.probe(selected.id)
                    }
                }
            }
            .launchIn(serviceScope)
    }

    private fun handleExternalAudioPlayWhenReady(playWhenReady: Boolean) {
        // Pausing never closes the stream under the player: the engine just stops clocking the DAC when
        if (!playWhenReady) return
        if (externalAudioSettings.mode == ExternalAudioMode.ANDROID_AUDIO) return
        val state = externalAudioManager.state.value
        val selected = state.devices.firstOrNull { it.id == state.selectedDeviceId } ?: return
        when {
            !selected.hasPermission &&
                state.permissionPendingDeviceId == null &&
                state.diagnostics.lastError != com.tanos.inami.externalaudio.ExternalAudioError.PermissionDenied ->
                externalAudioManager.requestPermission(selected.id)
            selected.supportLevel == UsbAudioSupportLevel.DESCRIPTORS_PARSED ->
                externalAudioManager.probe(selected.id)
        }
    }

    private data class ExternalAudioLifecycleSnapshot(
        val settings: ExternalAudioSettings,
        val state: ExternalAudioState,
    )

    private fun observeVolumeNormalization() {
        combine(settingsRepository.observeSettings(), processingBypass.active) { settings, bypass ->
            !bypass && settings.volumeNormalizationEnabled
        }
            .distinctUntilChanged()
            .onEach { enabled ->
                volumeNormalizationEnabled = enabled
                deck?.all?.forEach { it.volumeNormalizer.configure(enabled) }
            }
            .launchIn(serviceScope)
    }

    private fun observeGaplessPlayback(player: Player) {
        settingsRepository.observeSettings()
            .map {
                GaplessPlaybackConfig(
                    gaplessEnabled = it.gaplessPlaybackEnabled,
                    crossfadeEnabled = it.crossfadeEnabled &&
                        it.externalAudio.mode == ExternalAudioMode.ANDROID_AUDIO,
                    gapMs = maxOf(it.songGapSeconds * 1_000L, NON_GAPLESS_TRACK_GAP_MS),
                )
            }
            .distinctUntilChanged()
            .onEach { config ->
                gaplessPlaybackConfig = config
                deck?.all?.forEach { it.exoPlayer.pauseAtEndOfMediaItems = config.pauseAtEndOfMediaItems }
                Log.i(
                    GAPLESS_PLAYBACK_TAG,
                    "player=primary event=config gaplessEnabled=${config.gaplessEnabled} " +
                        "crossfadeEnabled=${config.crossfadeEnabled} " +
                        "pauseAtEnd=${config.pauseAtEndOfMediaItems}",
                )
                if (!config.pauseAtEndOfMediaItems && trackGap.waiting.value) player.play()
            }
            .launchIn(serviceScope)
    }

    private fun observeCrossfade() {
        settingsRepository.observeSettings()
            .map {
                CrossfadeConfig(
                    enabled = it.crossfadeEnabled &&
                        it.externalAudio.mode == ExternalAudioMode.ANDROID_AUDIO,
                    durationMs = it.crossfadeDurationMs,
                )
            }
            .distinctUntilChanged()
            .onEach { config ->
                crossfade?.configure(config.enabled, config.durationMs)
            }
            .launchIn(serviceScope)
    }

    private data class AudioProcessingConfig(
        val skipSilence: Boolean,
        val fadeOnPause: Boolean,
        val rate: PlaybackRate,
        val shape: SoundShape,
        val normalizationMode: NormalizationMode,
        val preAmpDb: Float,
        val bitPerfectBypass: Boolean,
    )

    private data class CrossfadeConfig(
        val enabled: Boolean,
        val durationMs: Int,
    )

    private fun planNormalization() {
        val exo = player ?: return
        val normalizer = deck?.active?.volumeNormalizer ?: return
        val current = exo.currentMediaItem
        val next = playbackAnalysis.nextItem(exo)
        normalizer.plan(
            current?.mediaId,
            playbackAnalysis.loudnessOf(current),
            next?.mediaId,
            playbackAnalysis.loudnessOf(next),
        )
    }

    private fun applyGainFor(item: MediaItem?) {
        applyGainFor(item, deck?.active ?: return)
    }

    private fun applyGainFor(item: MediaItem?, target: InamiPlayer) {
        val processor = target.gainProcessor
        if (item == null || normalizationMode == NormalizationMode.OFF) {
            processor.setGain(dbGain = null, peak = null, preAmpDb = preAmpDb)
            target.loudnessEnhancer.setTargetGainDb(preAmpDb)
            return
        }
        val extras = item.mediaMetadata.extras
        val trackGain: Float? = extras?.takeIf { it.containsKey(MediaItemMapper.EXTRA_TRACK_GAIN_DB) }
            ?.getFloat(MediaItemMapper.EXTRA_TRACK_GAIN_DB)
        val albumGain: Float? = extras?.takeIf { it.containsKey(MediaItemMapper.EXTRA_ALBUM_GAIN_DB) }
            ?.getFloat(MediaItemMapper.EXTRA_ALBUM_GAIN_DB)
        val gainDb: Float? = when (normalizationMode) {
            NormalizationMode.ALBUM -> albumGain ?: trackGain
            NormalizationMode.TRACK -> trackGain
            NormalizationMode.OFF -> null
        }
        val peak: Float? = extras?.takeIf { it.containsKey(MediaItemMapper.EXTRA_TRACK_PEAK) }
            ?.getFloat(MediaItemMapper.EXTRA_TRACK_PEAK)
        processor.setGain(dbGain = gainDb, peak = peak, preAmpDb = preAmpDb)
        target.loudnessEnhancer.setTargetGainDb((gainDb ?: 0f) + preAmpDb)
    }

    private fun buildSessionActivityIntent(): PendingIntent {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent().setPackage(packageName)
        return PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    companion object {
        private const val QUEUE_RESTORE_TAG = "QueueRestore"
        private const val RESUMPTION_LOOKBACK = 200
        private const val RESUMPTION_QUEUE_SIZE = 50
        private const val EXACT_SEEK_WINDOW_MS = 1_500L
        private const val WIND_DOWN_MS = 15 * 60_000L
        private const val WIND_DOWN_BEDTIME_CHECK_MS = 60_000L
        const val SESSION_ID = "inami_session"
    }
}

internal const val NON_GAPLESS_TRACK_GAP_MS = 200L

internal data class GaplessPlaybackConfig(
    val gaplessEnabled: Boolean = true,
    val crossfadeEnabled: Boolean = false,
    val gapMs: Long = NON_GAPLESS_TRACK_GAP_MS,
) {
    val pauseAtEndOfMediaItems: Boolean
        get() = !gaplessEnabled && !crossfadeEnabled
}

internal fun shouldResumeAfterTrackGap(
    playWhenReady: Boolean,
    reason: Int,
    playbackState: Int?,
    config: GaplessPlaybackConfig,
): Boolean =
    config.pauseAtEndOfMediaItems &&
        !playWhenReady &&
        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
        playbackState != null &&
        playbackState != Player.STATE_ENDED

private const val AUDIO_PATH_REAPPLY_DEBOUNCE_MS = 400L
private const val AUDIO_PATH_TAG = "InamiPlayback"

private fun ExternalAudioSettings.audioPathKey(): List<Any?> = listOf(
    softwareDecoder,
    phoneSoftwareDecoder,
    phoneResamplerQuality,
    mode,
    dsdNativeDop,
    dsdPcmRate,
    dsdBoost,
    phoneDsdPcmRate,
    phoneDsdBoost,
    matchOutputRate,
    resamplerQuality,
    resampleUnsupportedRates,
    sampleRateMode,
    preferredSampleRate,
    bufferProfile,
    bitPerfectEnabled,
)

internal val MusicAudioAttributes: AudioAttributes =
    AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        // Multichannel and Dolby Atmos content may be rendered by the device spatializer
        .setSpatializationBehavior(C.SPATIALIZATION_BEHAVIOR_AUTO)
        .build()

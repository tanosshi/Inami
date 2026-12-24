package com.tanos.inami.playback

import kotlinx.coroutines.flow.first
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
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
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
import com.tanos.inami.model.UsbVolumeMode
import com.tanos.inami.playback.external.ExternalAudioOutputCoordinator
import com.tanos.inami.playback.external.ExternalAudioRouting
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.model.ExternalAudioSettings
import com.tanos.inami.model.DEFAULT_NOTIFICATION_PLAYER_ACTIONS
import com.tanos.inami.model.NormalizationMode
import com.tanos.inami.model.NotificationPlayerAction
import com.tanos.inami.playback.audio.GainAudioProcessor
import com.tanos.inami.playback.audio.AndroidOutputRouteMonitor
import com.tanos.inami.playback.audio.LoudnessEnhancerController
import com.tanos.inami.playback.audio.SystemAudioEffectsBridge
import com.tanos.inami.playback.audio.VolumeNormalizationProcessor
import com.tanos.inami.playback.audio.equalizer.EqualizerRuntime
import com.tanos.inami.data.analysis.LoudnessProbe
import com.tanos.inami.data.analysis.SongAnalysisRepository
import com.tanos.inami.playback.queue.MediaItemMapper
import com.tanos.inami.playback.queue.PlaybackQueuePersistence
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
    @Inject lateinit var outputRouteMonitor: AndroidOutputRouteMonitor
    @Inject lateinit var equalizerRuntime: EqualizerRuntime
    @Inject lateinit var playStatsRepository: PlayStatsRepository
    @Inject lateinit var musicRepository: MusicRepository
    @Inject lateinit var sessionListeners: Set<@JvmSuppressWildcards PlaybackSessionListener>
    @Inject lateinit var localController: Lazy<PlayerControllerImpl>
    @Inject lateinit var queuePersistence: PlaybackQueuePersistence
    @Inject lateinit var ambienceToggle: AmbienceToggle
    @Inject lateinit var telemetryRepository: TelemetryRepository
    @Inject @Dispatcher(InamiDispatcher.Default) lateinit var defaultDispatcher: CoroutineDispatcher

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val playbackAnalysis by lazy { PlaybackAnalysis(songAnalysisRepository, loudnessProbe, serviceScope) }

    private var player: ExoPlayer? = null
    private var crossfade: CrossfadeController? = null
    private val seekModeHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val restoreKeyframeSeeks = Runnable {
        if (crossfade?.isAdvancing != true) player?.setSeekParameters(SeekParameters.CLOSEST_SYNC)
    }
    private var autoSleep: AutomaticSleepTimerEngine? = null
    private var gainProcessor: GainAudioProcessor? = null
    private var volumeNormalizer: VolumeNormalizationProcessor? = null
    private var session: MediaLibrarySession? = null
    private var artworkLoader: SessionArtworkBitmapLoader? = null
    private lateinit var notificationProvider: CachingNotificationProvider
    private var notificationActions: List<NotificationPlayerAction> = DEFAULT_NOTIFICATION_PLAYER_ACTIONS
    private var smartShuffleEnabled = false
    private var appliedNotificationButtons: List<Any> =
        listOf(DEFAULT_NOTIFICATION_PLAYER_ACTIONS, false, false, Player.REPEAT_MODE_OFF, false)
    private val loudnessEnhancer = LoudnessEnhancerController()
    private var systemAudioEffects: SystemAudioEffectsBridge? = null
    private var becomingNoisy: BecomingNoisyReceiver? = null
    private var gaplessPlaybackConfig = GaplessPlaybackConfig()
    private var resumeAfterGapJob: Job? = null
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

        val built = playerFactory.create()
        val exo = built.exoPlayer.also { player = it }
        gainProcessor = built.gainProcessor
        volumeNormalizer = built.volumeNormalizer
        loudnessEnhancer.attach(exo)

        exo.addListener(playerListener)
        queuePersistence.attach(exo, serviceScope)
        sleepTimer.attach(exo)

        val callback = InamiLibrarySessionCallback(handler = this, ownPackage = packageName)
        val sessionPlayer = CrossfadeAwarePlayer(exo) { crossfade?.skipPastFadeTargetIndex() }
        session = MediaLibrarySession.Builder(this, SessionArtworkPlayer(sessionPlayer), callback)
            .setId(SESSION_ID)
            .setSessionActivity(buildSessionActivityIntent())
            .setBitmapLoader(SessionArtworkBitmapLoader(this).also { artworkLoader = it })
            .setMediaButtonPreferences(NotificationMediaButtons.create(DEFAULT_NOTIFICATION_PLAYER_ACTIONS))
            .build()

        becomingNoisy = BecomingNoisyReceiver(this) {
            sleepTimer.cancel()
        }.also { it.register() }

        crossfade = CrossfadeController(
            primary = exo,
            scope = serviceScope,
            secondaryFactory = { playerFactory.create(handleAudioFocus = false) },
            onSecondaryPrepared = { secondary, item ->
                volumeNormalizer?.let(secondary.volumeNormalizer::copyConfigurationFrom)
                secondary.volumeNormalizer.plan(item.mediaId, playbackAnalysis.loudnessOf(item), null, null)
                applyGainFor(item, secondary.gainProcessor, updateLoudnessEnhancer = false)
            },
            onTargetChanged = { target -> session?.setCrossfadeTarget(target) },
            // "End of current track" must pause at the natural track boundary — the next song
            // may not start playing early on the overlap player.
            isSuppressed = { sleepTimer.state.value is SleepTimerState.EndOfTrack },
            planFor = { outgoing, incoming, outgoingDurationMs, fadeMs ->
                CrossfadePlanner.plan(
                    outgoing = playbackAnalysis.analysisOf(outgoing),
                    incoming = playbackAnalysis.analysisOf(incoming),
                    outgoingDurationMs = outgoingDurationMs,
                    incomingDurationMs = incoming.mediaMetadata.durationMs ?: 0L,
                    userFadeMs = fadeMs,
                )
            },
        )

        observeSettings(exo)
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
        systemAudioEffects = SystemAudioEffectsBridge(this).also {
            it.attach(exo)
            it.setEnabled(systemAudioEffectsEnabled)
        }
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
            isCrossfadeAdvance = { crossfade?.isAdvancing == true },
        ).also { it.start() }
        observeWindDown()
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
    private fun observeAudioPathChanges(player: ExoPlayer) {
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

    private fun reapplyAudioPath(player: ExoPlayer) {
        if (player.mediaItemCount == 0 || player.playbackState == Player.STATE_IDLE) return
        if (crossfade?.isAdvancing == true) return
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
        combine(settingsRepository.observeSettings(), externalAudioManager.state) { settings, externalState ->
            // Dolby Atmos and peers re-open Android's USB route; never announce a session while the DAC is ours.
            val direct = externalState.diagnostics.directPcmActive || externalAudioOutputCoordinator.directOutputExpected()
            settings.externalAudio.systemAudioEffects &&
                !direct &&
                !settings.shouldBypassProcessingForDirectBitPerfect(externalState)
        }
            .distinctUntilChanged()
            .onEach { enabled ->
                systemAudioEffectsEnabled = enabled
                systemAudioEffects?.setEnabled(enabled)
            }
            .launchIn(serviceScope)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        session

    override fun onTaskRemoved(rootIntent: Intent?) {
        queuePersistence.saveNow()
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
        serviceScope.cancel()
        becomingNoisy?.unregister()
        becomingNoisy = null
        autoSleep?.release()
        autoSleep = null
        sleepTimer.release()
        loudnessEnhancer.release()
        systemAudioEffects?.release()
        systemAudioEffects = null
        crossfade?.release()
        crossfade = null
        session?.run {
            player.removeListener(playerListener)
            player.release()
            release()
        }
        session = null
        artworkLoader?.release()
        artworkLoader = null
        player = null
        gainProcessor = null
        volumeNormalizer = null
        super.onDestroy()
    }


    override fun onSleepStart(durationMs: Long, fadeOut: Boolean) =
        sleepTimer.start(durationMs, fadeOut)

    override fun onSleepEndOfTrack() = sleepTimer.startEndOfTrack()

    override fun onSleepExtend(extraMs: Long) = sleepTimer.extend(extraMs)

    override fun onSleepCancel() = sleepTimer.cancel()

    override fun onToggleNormalize(enabled: Boolean) {
        normalizationMode = if (enabled) NormalizationMode.TRACK else NormalizationMode.OFF
        loudnessEnhancer.setEnabled(normalizationMode != NormalizationMode.OFF || preAmpDb != 0f)
        player?.let { applyGainFor(it.currentMediaItem) }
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
            val saved = if (isForPlayback) queuePersistence.loadForHeadlessPlayback() else queuePersistence.load()
            if (saved != null) {
                player?.let { exo ->
                    exo.shuffleModeEnabled = saved.shuffleEnabled
                    exo.repeatMode = saved.repeatMode
                }
                return@future MediaSession.MediaItemsWithStartPosition(saved.items, saved.startIndex, saved.startPositionMs)
            }
            val recentIds = playStatsRepository.observeRecentPlays(startSec = null, endSec = null, limit = RESUMPTION_LOOKBACK)
                .first()
                .map { it.songId }
                .distinct()
                .take(RESUMPTION_QUEUE_SIZE)
            val byId = musicRepository.getSongs(recentIds).associateBy { it.id }
            val songs = recentIds.mapNotNull(byId::get)
                .ifEmpty { musicRepository.observeRecentlyAddedSongs(RESUMPTION_QUEUE_SIZE).first() }
            check(songs.isNotEmpty()) { "Nothing to resume" }
            MediaSession.MediaItemsWithStartPosition(songs.map(MediaItemMapper::fromSong), 0, C.TIME_UNSET)
        }

    // The next controller seek is exact so a skipped part never cuts into music; scrubbing keeps faster keyframe seeks.
    override fun onExactNextSeek() {
        val current = player ?: return
        seekModeHandler.removeCallbacks(restoreKeyframeSeeks)
        current.setSeekParameters(SeekParameters.EXACT)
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

    private fun observeSettings(player: ExoPlayer) {
        combine(settingsRepository.observeSettings(), externalAudioManager.state) { settings, externalState ->
            val bypass = settings.shouldBypassProcessingForDirectBitPerfect(externalState)
            AudioProcessingConfig(
                skipSilence = settings.skipSilence && !bypass,
                normalizationMode = if (bypass) NormalizationMode.OFF else settings.normalizationMode,
                preAmpDb = if (bypass) 0f else settings.preAmpDb,
                bitPerfectBypass = bypass,
            )
        }
            .distinctUntilChanged()
            .onEach { config ->
                player.setSkipSilenceEnabled(config.skipSilence)
                normalizationMode = config.normalizationMode
                preAmpDb = config.preAmpDb
                equalizerRuntime.setBitPerfectForcedBypass(config.bitPerfectBypass)
                loudnessEnhancer.setEnabled(
                    config.normalizationMode != NormalizationMode.OFF || config.preAmpDb != 0f,
                )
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

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            crossfade?.onPrimaryTransition(mediaItem, reason)
            planNormalization()
            applyGainFor(mediaItem)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            crossfade?.onPrimaryPositionDiscontinuity(
                newIndex = newPosition.mediaItemIndex,
                newPositionMs = newPosition.positionMs,
                reason = reason,
            )
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) startPlaybackGraph()
            crossfade?.onPrimaryPlayWhenReadyChanged(playWhenReady)
            handleExternalAudioPlayWhenReady(playWhenReady)
            if (!shouldResumeAfterTrackGap(playWhenReady, reason, player?.playbackState, gaplessPlaybackConfig)) {
                if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    resumeAfterGapJob?.cancel()
                }
                return
            }
            resumeAfterGapJob?.cancel()
            Log.i(
                GAPLESS_PLAYBACK_TAG,
                "player=primary event=nonGaplessPauseScheduled delayMs=$NON_GAPLESS_TRACK_GAP_MS " +
                    "index=${player?.currentMediaItemIndex}",
            )
            resumeAfterGapJob = serviceScope.launch {
                delay(NON_GAPLESS_TRACK_GAP_MS)
                val current = player ?: return@launch
                if (
                    shouldResumeAfterTrackGap(
                        current.playWhenReady,
                        reason,
                        current.playbackState,
                        gaplessPlaybackConfig,
                    )
                ) {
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
            crossfade?.onPrimaryPlaybackStateChanged(playbackState)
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

    private fun observeExternalAudioLifecycle(player: ExoPlayer) {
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
        combine(settingsRepository.observeSettings(), externalAudioManager.state) { settings, externalState ->
            val bypass = settings.shouldBypassProcessingForDirectBitPerfect(externalState)
            !bypass && settings.volumeNormalizationEnabled
        }
            .distinctUntilChanged()
            .onEach { enabled -> volumeNormalizer?.configure(enabled) }
            .launchIn(serviceScope)
    }

    private fun observeGaplessPlayback(player: ExoPlayer) {
        settingsRepository.observeSettings()
            .map {
                GaplessPlaybackConfig(
                    gaplessEnabled = it.gaplessPlaybackEnabled,
                    crossfadeEnabled = it.crossfadeEnabled &&
                        it.externalAudio.mode == ExternalAudioMode.ANDROID_AUDIO,
                )
            }
            .distinctUntilChanged()
            .onEach { config ->
                gaplessPlaybackConfig = config
                player.pauseAtEndOfMediaItems = config.pauseAtEndOfMediaItems
                Log.i(
                    GAPLESS_PLAYBACK_TAG,
                    "player=primary event=config gaplessEnabled=${config.gaplessEnabled} " +
                        "crossfadeEnabled=${config.crossfadeEnabled} " +
                        "pauseAtEnd=${config.pauseAtEndOfMediaItems}",
                )
                if (!config.pauseAtEndOfMediaItems) resumeAfterGapJob?.cancel()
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
        val normalizationMode: NormalizationMode,
        val preAmpDb: Float,
        val bitPerfectBypass: Boolean,
    )

    private fun AppSettings.shouldBypassProcessingForDirectBitPerfect(
        externalState: ExternalAudioState,
    ): Boolean {
        // Software volume rules bit-perfect out anyway, so it must not cost ReplayGain, normalization and EQ.
        if (!externalAudio.bitPerfectEnabled ||
            ExternalAudioRouting.effectiveVolumeMode(externalAudio) == UsbVolumeMode.SOFTWARE ||
            externalState.diagnostics.fallbackReason != null
        ) {
            return false
        }
        return ExternalAudioRouting.directExpected(
            externalAudio,
            externalState,
            externalAudioOutputCoordinator.snapshot.value.session,
        )
    }

    private data class CrossfadeConfig(
        val enabled: Boolean,
        val durationMs: Int,
    )

    private fun planNormalization() {
        val exo = player ?: return
        val normalizer = volumeNormalizer ?: return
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
        val processor = gainProcessor ?: return
        applyGainFor(item, processor, updateLoudnessEnhancer = true)
    }

    private fun applyGainFor(
        item: MediaItem?,
        processor: GainAudioProcessor,
        updateLoudnessEnhancer: Boolean,
    ) {
        if (item == null || normalizationMode == NormalizationMode.OFF) {
            processor.setGain(dbGain = null, peak = null, preAmpDb = preAmpDb)
            if (updateLoudnessEnhancer) loudnessEnhancer.setTargetGainDb(preAmpDb)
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
        if (updateLoudnessEnhancer) loudnessEnhancer.setTargetGainDb((gainDb ?: 0f) + preAmpDb)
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
        const val NOTIFICATION_CHANNEL_ID = "inami_playback"
        const val SESSION_ID = "inami_session"
    }
}

internal const val NON_GAPLESS_TRACK_GAP_MS = 200L

internal data class GaplessPlaybackConfig(
    val gaplessEnabled: Boolean = true,
    val crossfadeEnabled: Boolean = false,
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

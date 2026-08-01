package com.tanos.inami.playback

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SmartShuffleRepository
import com.tanos.inami.model.CrossfadeCurve
import com.tanos.inami.model.DEFAULT_NOTIFICATION_PLAYER_ACTIONS
import com.tanos.inami.model.NormalizationMode
import com.tanos.inami.model.NotificationPlayerAction
import com.tanos.inami.playback.audio.GainAudioProcessor
import com.tanos.inami.playback.audio.LoudnessEnhancerController
import com.tanos.inami.playback.audio.VolumeNormalizationProcessor
import com.tanos.inami.playback.queue.MediaItemMapper
import com.tanos.inami.playback.session.InamiLibrarySessionCallback
import com.tanos.inami.playback.session.NotificationMediaButtons
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

@UnstableApi
@AndroidEntryPoint
class InamiPlaybackService : MediaLibraryService(), InamiLibrarySessionCallback.Handler {

    @Inject lateinit var playerFactory: InamiPlayerFactory
    @Inject lateinit var sleepTimer: SleepTimerControllerImpl
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var smartShuffleRepository: SmartShuffleRepository
    @Inject @Dispatcher(InamiDispatcher.Default) lateinit var defaultDispatcher: CoroutineDispatcher

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var player: ExoPlayer? = null
    private var crossfade: CrossfadeController? = null
    private var autoSleep: AutomaticSleepTimerEngine? = null
    private var gainProcessor: GainAudioProcessor? = null
    private var volumeNormalizer: VolumeNormalizationProcessor? = null
    private var session: MediaLibrarySession? = null
    private var notificationActions: List<NotificationPlayerAction> = DEFAULT_NOTIFICATION_PLAYER_ACTIONS
    private var smartShuffleEnabled = false
    private val loudnessEnhancer = LoudnessEnhancerController()
    private var becomingNoisy: BecomingNoisyReceiver? = null
    private var gaplessPlaybackConfig = GaplessPlaybackConfig()
    private var resumeAfterGapJob: Job? = null
    private var smartShuffleController: SmartShuffleController? = null

    @Volatile private var normalizationMode: NormalizationMode = NormalizationMode.OFF
    @Volatile private var preAmpDb: Float = 0f

    override fun onCreate() {
        super.onCreate()

        val built = playerFactory.create()
        val exo = built.exoPlayer.also { player = it }
        gainProcessor = built.gainProcessor
        volumeNormalizer = built.volumeNormalizer
        loudnessEnhancer.attach(exo)

        exo.addListener(playerListener)
        sleepTimer.attach(exo)

        smartShuffleController = SmartShuffleController(
            player = exo,
            repository = smartShuffleRepository,
            scope = serviceScope,
            defaultDispatcher = defaultDispatcher,
        ).also(SmartShuffleController::start)

        val callback = InamiLibrarySessionCallback(handler = this)
        session = MediaLibrarySession.Builder(this, exo, callback)
            .setId(SESSION_ID)
            .setSessionActivity(buildSessionActivityIntent())
            .setMediaButtonPreferences(NotificationMediaButtons.create(DEFAULT_NOTIFICATION_PLAYER_ACTIONS))
            .build()

        becomingNoisy = BecomingNoisyReceiver(this) {
            sleepTimer.cancel()
        }.also { it.register() }

        crossfade = CrossfadeController(
            primary = exo,
            scope = serviceScope,
            secondaryFactory = { playerFactory.create(handleAudioFocus = false).exoPlayer },
            onTargetChanged = { mediaId -> session?.setCrossfadeTarget(mediaId) },
            // "End of current track" must pause at the natural track boundary — the next song
            // may not start playing early on the overlap player.
            isSuppressed = { sleepTimer.state.value is SleepTimerState.EndOfTrack },
        )

        autoSleep = AutomaticSleepTimerEngine(
            context = this,
            player = exo,
            sleepTimer = sleepTimer,
            settingsRepository = settingsRepository,
            scope = serviceScope,
            isCrossfadeAdvance = { crossfade?.isAdvancing == true },
        ).also { it.start() }

        observeSettings(exo)
        observeGaplessPlayback(exo)
        observeCrossfade()
        observeVolumeNormalization()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        smartShuffleController?.release()
        smartShuffleController = null
        serviceScope.cancel()
        becomingNoisy?.unregister()
        becomingNoisy = null
        autoSleep?.release()
        autoSleep = null
        sleepTimer.release()
        loudnessEnhancer.release()
        crossfade?.release()
        crossfade = null
        session?.run {
            player.removeListener(playerListener)
            player.release()
            release()
        }
        session = null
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

    override fun onCycleAutoplay() {
        player?.let { current ->
            current.repeatMode = when (current.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    private fun updateNotificationButtons(player: Player) {
        session?.setMediaButtonPreferences(
            NotificationMediaButtons.create(
                actions = notificationActions,
                shuffleEnabled = player.shuffleModeEnabled,
                smartShuffleEnabled = smartShuffleEnabled,
                repeatMode = player.repeatMode,
            ),
        )
    }

    private fun observeSettings(player: ExoPlayer) {
        settingsRepository.observeSettings()
            .map { Triple(it.skipSilence, it.normalizationMode, it.preAmpDb) }
            .distinctUntilChanged()
            .onEach { (skipSilence, mode, preAmp) ->
                player.setSkipSilenceEnabled(skipSilence)
                normalizationMode = mode
                preAmpDb = preAmp
                // Enable the hardware LoudnessEnhancer whenever normalization (or a pre-amp boost)
                loudnessEnhancer.setEnabled(mode != NormalizationMode.OFF || preAmp != 0f)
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
    }

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            crossfade?.onPrimaryTransition(mediaItem, reason)
            volumeNormalizer?.onNewSong()
            applyGainFor(mediaItem)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            crossfade?.onPrimaryPlayWhenReadyChanged(playWhenReady)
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
            crossfade?.onPrimaryPlaybackStateChanged(playbackState)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            player?.let(::updateNotificationButtons)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            player?.let(::updateNotificationButtons)
        }
    }

    private fun observeVolumeNormalization() {
        settingsRepository.observeSettings()
            .map { it.volumeNormalizationEnabled to it.volumeNormalizationStrength }
            .distinctUntilChanged()
            .onEach { (enabled, strength) -> volumeNormalizer?.configure(enabled, strength) }
            .launchIn(serviceScope)
    }

    private fun observeGaplessPlayback(player: ExoPlayer) {
        settingsRepository.observeSettings()
            .map {
                GaplessPlaybackConfig(
                    gaplessEnabled = it.gaplessPlaybackEnabled,
                    crossfadeEnabled = it.crossfadeEnabled,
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
                    enabled = it.crossfadeEnabled,
                    durationMs = it.crossfadeDurationMs,
                    curve = it.crossfadeCurve,
                    customStrength = it.customCrossfadeCurveStrength,
                )
            }
            .distinctUntilChanged()
            .onEach { config ->
                crossfade?.configure(
                    config.enabled,
                    config.durationMs,
                    config.curve,
                    config.customStrength,
                )
            }
            .launchIn(serviceScope)
    }

    private data class CrossfadeConfig(
        val enabled: Boolean,
        val durationMs: Int,
        val curve: CrossfadeCurve,
        val customStrength: Float,
    )

    private fun applyGainFor(item: MediaItem?) {
        val processor = gainProcessor ?: return
        if (item == null || normalizationMode == NormalizationMode.OFF) {
            processor.setGain(dbGain = null, peak = null, preAmpDb = preAmpDb)
            loudnessEnhancer.setTargetGainDb(preAmpDb)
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
        loudnessEnhancer.setTargetGainDb((gainDb ?: 0f) + preAmpDb)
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

internal val MusicAudioAttributes: AudioAttributes =
    AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

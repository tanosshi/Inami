package com.tanos.inami.playback.headgesture

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.media3.common.Player
import com.tanos.inami.data.AmbienceToggle
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.model.HeadGestureAction
import com.tanos.inami.model.HeadGesturePreset
import com.tanos.inami.model.HeadGestureSettings
import com.tanos.inami.playback.PlaybackSessionListener
import com.tanos.inami.playback.SleepTimerController
import com.tanos.inami.playback.SleepTimerState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs head gestures while music plays on the saved buds and turns them into actions on the session
 * player, so a gesture skip behaves like a headset skip, crossfade included. It holds the earbud
 * sensor only while needed: playing (or within [PAUSE_GRACE_MS] of a pause, so a play/pause gesture
 * can resume) with the feature on and the buds playing audio. While the setup flow holds the tracker
 * as [TEACH_OWNER], gestures are reported but not executed.
 */
@Singleton
class HeadGestureEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tracker: BudsHeadTracker,
    private val settingsRepository: SettingsRepository,
    private val ambience: AmbienceToggle,
    private val favorites: FavoritesRepository,
    private val sleepTimer: SleepTimerController,
    private val telemetry: TelemetryRepository,
) : PlaybackSessionListener {

    data class Fired(val preset: HeadGesturePreset, val executed: Boolean)

    private val mutableFired = MutableSharedFlow<Fired>(extraBufferCapacity = 4)

    /** Every recognised gesture, executed or not; the Head gestures screen shows it on the stage. */
    val fired: SharedFlow<Fired> = mutableFired.asSharedFlow()

    private var scope: CoroutineScope? = null
    private var player: Player? = null
    private val playWhenReady = MutableStateFlow(false)

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            this@HeadGestureEngine.playWhenReady.value = playWhenReady
        }
    }

    private data class Run(
        val presets: Map<String, HeadGesturePreset>,
        val templates: List<HeadGestureDetector.Template>,
        val settings: HeadGestureSettings,
        val vibrate: Boolean,
    )

    override fun onSessionCreated(player: Player) {
        this.player = player
        playWhenReady.value = player.playWhenReady
        player.addListener(listener)
        // One thread: the detector, its ticker and the sample collector share state.
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
        scope = engineScope
        engineScope.launch { observe(engineScope) }
    }

    override fun onSessionReleased() {
        player?.removeListener(listener)
        player = null
        scope?.cancel()
        scope = null
        tracker.release(OWNER)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun observe(engineScope: CoroutineScope) {
        val listening = playWhenReady
            .transformLatest { playing ->
                if (playing) {
                    emit(true)
                } else {
                    delay(PAUSE_GRACE_MS)
                    emit(false)
                }
            }
            .stateIn(engineScope, SharingStarted.Eagerly, false)
        combine(
            settingsRepository.observeSettings().map { it.headGestures }.distinctUntilChanged(),
            listening,
            tracker.device,
        ) { settings, isListening, device ->
            val ready = settings.enabled && settings.hasActiveGesture && isListening &&
                device != null && device.address == settings.budsAddress && device.audioConnected &&
                tracker.hasPermission()
            if (ready) settings.toRun() else null
        }
            .distinctUntilChanged()
            .collectLatest { run ->
                if (run == null) {
                    tracker.release(OWNER)
                } else {
                    tracker.acquire(OWNER)
                    detect(run)
                }
            }
    }

    private fun HeadGestureSettings.toRun(): Run {
        val active = gestures.filter { it.enabled && it.action != HeadGestureAction.NONE }
        return Run(
            presets = active.associateBy { it.id },
            templates = active.map { HeadGestureDetector.template(it, sensitivity) },
            settings = this,
            vibrate = vibrateOnGesture,
        )
    }

    private suspend fun detect(run: Run): Nothing = coroutineScope {
        val detector = HeadGestureDetector(run.templates, HeadGestureTiming.params(run.settings))
        var ignoreUntilMs = 0L
        var session = Int.MIN_VALUE
        var fit = BudFits.resolve(run.settings, null)
        fun settle() {
            ignoreUntilMs = SystemClock.elapsedRealtime() + SETTLE_MS
            detector.reset()
        }
        launch {
            tracker.state.map { it is HeadTrackerState.Streaming }.distinctUntilChanged().collect { if (it) settle() }
        }
        launch {
            tracker.diagnostics.map { it.wearing }.distinctUntilChanged().collect { if (it == true) settle() }
        }
        launch {
            while (isActive) {
                delay(TICK_MS)
                detector.tick(SystemClock.elapsedRealtime())?.let { fire(run, it) }
            }
        }
        tracker.samples.collect { sample ->
            val justSettled = sample.session != session
            if (justSettled) {
                session = sample.session
                settle()
            }
            if (sample.side != fit.side || justSettled) {
                fit = BudFits.resolve(run.settings, sample.side, BudFits.gravityInBud(sample.orientation))
            }
            if (sample.timeMs < ignoreUntilMs) return@collect
            val head = HeadFrame.headOrientation(sample.orientation, fit.budToHead)
            detector.onSample(sample.timeMs, head)?.let { fire(run, it) }
        }
    }

    private suspend fun fire(run: Run, id: String) {
        val preset = run.presets[id] ?: return
        if (tracker.diagnostics.value.wearing == false) return
        val execute = TEACH_OWNER !in tracker.owners.value
        if (execute) {
            withContext(Dispatchers.Main) { perform(preset.action) }
            if (run.vibrate) vibrate()
            telemetry.record("headGestures", "fired:${preset.action.name}")
        }
        mutableFired.tryEmit(Fired(preset, execute))
    }

    private suspend fun perform(action: HeadGestureAction) {
        val player = player ?: return
        when (action) {
            HeadGestureAction.NONE -> Unit
            HeadGestureAction.NEXT -> player.seekToNext()
            HeadGestureAction.PREVIOUS ->
                if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem() else player.seekTo(0)
            HeadGestureAction.PLAY_PAUSE -> if (player.playWhenReady) {
                player.pause()
            } else {
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                player.play()
            }
            HeadGestureAction.RESTART_SONG -> player.seekTo(0)
            HeadGestureAction.SEEK_FORWARD -> {
                val duration = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                player.seekTo((player.currentPosition + SEEK_STEP_MS).coerceAtMost(duration))
            }
            HeadGestureAction.SEEK_BACK -> player.seekTo((player.currentPosition - SEEK_STEP_MS).coerceAtLeast(0))
            HeadGestureAction.TOGGLE_FAVORITE -> {
                val songId = player.currentMediaItem?.mediaId?.toLongOrNull() ?: return
                withContext(Dispatchers.IO) { favorites.setFavorite(songId, !favorites.isFavorite(songId)) }
            }
            HeadGestureAction.TOGGLE_SHUFFLE -> player.shuffleModeEnabled = !player.shuffleModeEnabled
            HeadGestureAction.CYCLE_REPEAT -> player.repeatMode = when (player.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            HeadGestureAction.VOLUME_UP -> adjustVolume(AudioManager.ADJUST_RAISE)
            HeadGestureAction.VOLUME_DOWN -> adjustVolume(AudioManager.ADJUST_LOWER)
            HeadGestureAction.TOGGLE_AMBIENCE -> ambience.toggle()
            HeadGestureAction.NEXT_AMBIENCE_SOUND -> ambience.nextSound()
            HeadGestureAction.SLEEP_TIMER ->
                if (sleepTimer.state.value is SleepTimerState.Inactive) sleepTimer.start(SLEEP_TIMER_MS) else sleepTimer.cancel()
        }
    }

    private fun adjustVolume(direction: Int) {
        context.getSystemService(AudioManager::class.java)?.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
    }

    private fun vibrate() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        } ?: return
        if (!vibrator.hasVibrator()) return
        val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
        } else {
            VibrationEffect.createOneShot(VIBRATION_MS, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrator.vibrate(effect)
    }

    companion object {
        /** Owner the setup and test flow acquires the tracker with; gestures don't execute meanwhile. */
        const val TEACH_OWNER = "head-gestures-teach"
        const val SEEK_STEP_MS = 10_000L
        const val SLEEP_TIMER_MS = 30 * 60_000L
        private const val OWNER = "head-gesture-engine"
        private const val PAUSE_GRACE_MS = 30_000L
        private const val SETTLE_MS = 1_000L
        private const val TICK_MS = 80L
        private const val VIBRATION_MS = 40L
    }
}

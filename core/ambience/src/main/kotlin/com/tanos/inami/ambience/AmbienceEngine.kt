package com.tanos.inami.ambience

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.externalaudio.ExternalAudioConnectionState
import com.tanos.inami.externalaudio.ExternalAudioManager
import com.tanos.inami.model.AmbienceSettings
import com.tanos.inami.model.AmbienceSound
import com.tanos.inami.playback.PlaybackSessionListener
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import com.tanos.inami.data.AmbienceToggle
import com.tanos.inami.data.TelemetryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Plays Ambience on two players that crossfade at every clip boundary. Everything runs on the main thread. It never
 * requests audio focus, so it never pauses music; it lowers itself or holds while media plays, and holds during calls.
 */
@Singleton
internal class AmbienceEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalog: AmbienceCatalog,
    private val settingsRepository: SettingsRepository,
    externalAudioManager: ExternalAudioManager,
    private val telemetry: TelemetryRepository,
    private val shortcuts: AmbienceShortcuts,
) : AmbienceController, AmbienceToggle, PlaybackSessionListener {

    private class Deck(val player: ExoPlayer) {
        var clip = -1
        var weight = 0f
    }

    /** Its clock starts once the incoming player is really audible, so an AudioTrack start-up delay can't dip the sound. */
    private class Crossfade(val from: Int, val to: Int, val targetMs: Long, val requestedAtMs: Long) {
        var startMs = -1L
        var durationMs = targetMs
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(AmbienceState())
    override val state: StateFlow<AmbienceState> = _state.asStateFlow()
    override val isOn: StateFlow<Boolean> = state.map { it.isOn }.distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, false)
    private val _musicPlaying = MutableStateFlow(false)
    val musicPlaying: StateFlow<Boolean> = _musicPlaying.asStateFlow()
    private val _settings = MutableStateFlow(AmbienceSettings())
    val settings: StateFlow<AmbienceSettings> = _settings.asStateFlow()

    private var lastRecorded = AmbienceState()
    private var playingSinceMs = 0L

    init {
        scope.launch { state.collect(::recordTransition) }
        scope.launch {
            state.map { current -> current.sound.takeIf { current.status == AmbienceStatus.PLAYING } }
                .distinctUntilChanged()
                .filterNotNull()
                .collect { sound -> withContext(Dispatchers.IO) { shortcuts.record(sound) } }
        }
    }

    private fun recordTransition(state: AmbienceState) {
        val previous = lastRecorded
        lastRecorded = state
        val now = android.os.SystemClock.elapsedRealtime()
        val playing = state.status == AmbienceStatus.PLAYING
        if (playing && playingSinceMs == 0L) {
            playingSinceMs = now
        } else if (!playing && playingSinceMs != 0L) {
            telemetry.recordDuration("ambience", "playingMs", now - playingSinceMs)
            telemetry.recordDuration("ambienceSoundMs", previous.sound.name, now - playingSinceMs)
            playingSinceMs = 0L
        }
        if (state.status != previous.status) {
            val reason = state.holdReason?.takeIf { state.status == AmbienceStatus.HELD }?.let { ":${it.name}" }.orEmpty()
            telemetry.record("ambience", "${state.status.name.lowercase()}$reason")
            if (playing) telemetry.record("ambienceSound", state.sound.name)
        } else if (state.isOn && state.sound != previous.sound) {
            if (playingSinceMs != 0L) {
                telemetry.recordDuration("ambienceSoundMs", previous.sound.name, now - playingSinceMs)
                playingSinceMs = now
            }
            telemetry.record("ambienceSound", state.sound.name)
        }
        if (state.timerEndsAtMs != null && previous.timerEndsAtMs == null) telemetry.record("ambience", "timer")
        if (state.withMedia && !previous.withMedia) telemetry.record("ambience", "withMedia")
        if (state.blockedByDirectOutput && !previous.blockedByDirectOutput) {
            telemetry.record("ambience", "blockedByDirectOutput")
        }
    }

    private val decks = arrayOfNulls<Deck>(2)
    private var activeDeck = 0
    private var crossfade: Crossfade? = null
    private var clips: List<AmbienceClip> = emptyList()
    private var sequencer: AmbienceSequencer? = null
    private var loadedSound: AmbienceSound? = null

    private var envelope = 0f
    private var envelopeTarget = 0f
    private var envelopePerMs = 0f
    private var afterFade: (() -> Unit)? = null
    private var level = 0f
    private var targetLevel = 0f
    private var lastTickMs = 0L
    private var consecutiveErrors = 0

    private var otherMediaPlaying = false
    private var inCall = false
    private var directOutputActive = false
    private var musicPlayer: Player? = null

    private var tickJob: Job? = null
    private var releaseJob: Job? = null
    private var timerJob: Job? = null
    private var persistJob: Job? = null

    private val signals = AmbienceSignals(
        context = context,
        onMediaChanged = { otherMediaPlaying = it; reconcile() },
        onCallChanged = { inCall = it; reconcile() },
        onBecomingNoisy = { if (_state.value.isOn) pause() },
        onScreenOff = { if (_settings.value.stopWhenLocked && _state.value.isOn) stop() },
    )

    private val musicListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _musicPlaying.value = isPlaying
            if (isPlaying && _state.value.isOn) playedOverMusic = true
            reconcile()
        }
    }

    private var playedOverMusic = false

    /** The music that played over this Ambience and is paused now. Headphone buttons belong to it, not to Ambience. */
    val pausedMusic: Player?
        get() = musicPlayer?.takeIf { playedOverMusic && !it.isPlaying && it.mediaItemCount > 0 }

    init {
        scope.launch {
            settingsRepository.observeSettings().map { it.ambience }.distinctUntilChanged().collect(::applySettings)
        }
        scope.launch {
            state.map(AmbienceTileService::tileSubtitle).distinctUntilChanged().drop(1).collect {
                AmbienceTileService.refresh(context)
            }
        }
        scope.launch {
            externalAudioManager.state
                .map { it.connectionState in DIRECT_OUTPUT_STATES }
                .distinctUntilChanged()
                .collect(::onDirectOutput)
        }
    }

    override fun onSessionCreated(player: Player) {
        musicPlayer?.removeListener(musicListener)
        musicPlayer = player
        player.addListener(musicListener)
        _musicPlaying.value = player.isPlaying
        reconcile()
    }

    override fun onSessionReleased() {
        musicPlayer?.removeListener(musicListener)
        musicPlayer = null
        _musicPlaying.value = false
        reconcile()
    }

    override fun play(sound: AmbienceSound?): Boolean {
        if (directOutputActive) return true
        val target = sound ?: _state.value.sound
        if (target != _settings.value.sound) persist { it.copy(sound = target) }
        if (!AmbienceService.start(context)) return false
        releaseJob?.cancel()
        afterFade = null
        signals.start(watchScreenOff = _settings.value.stopWhenLocked)
        val wasPaused = _state.value.status == AmbienceStatus.PAUSED
        if (_musicPlaying.value) playedOverMusic = true
        _state.update { it.copy(sound = target, status = AmbienceStatus.PLAYING, holdReason = null) }
        val deck = decks[activeDeck]
        if (wasPaused && loadedSound == target && deck != null && deck.clip >= 0) {
            deck.player.play()
            fadeTo(1f, RESUME_FADE_MS)
        } else {
            load(target)
        }
        reconcile()
        return true
    }

    override fun pause() {
        val current = _state.value
        if (!current.isOn) return
        timerJob?.cancel()
        signals.stop()
        _state.update { it.copy(status = AmbienceStatus.PAUSED, holdReason = null, withMedia = false, timerEndsAtMs = null) }
        fadeTo(0f, PAUSE_FADE_MS) {
            pauseDecks()
            releaseJob = scope.launch {
                delay(RELEASE_AFTER_PAUSE_MS)
                if (_state.value.status == AmbienceStatus.PAUSED) releaseDecks()
            }
        }
    }

    override fun stop() = stop(STOP_FADE_MS)

    private fun stop(fadeMs: Long) {
        val current = _state.value
        if (current.status == AmbienceStatus.STOPPED) return
        playedOverMusic = false
        timerJob?.cancel()
        releaseJob?.cancel()
        signals.stop()
        _state.update {
            it.copy(status = AmbienceStatus.STOPPED, holdReason = null, withMedia = false, timerEndsAtMs = null)
        }
        if (envelope > 0f) fadeTo(0f, fadeMs, ::releaseDecks) else releaseDecks()
    }

    override fun toggle() {
        toggleOrOpen()
    }

    override fun nextSound() {
        val sounds = AmbienceSound.entries
        val next = sounds[(sounds.indexOf(_state.value.sound) + 1) % sounds.size]
        select(next)
        if (!_state.value.isOn) play()
    }

    override fun toggleOrOpen(): Boolean = if (_state.value.isOn) {
        stop()
        true
    } else {
        play()
    }

    override fun select(sound: AmbienceSound) {
        persist { it.copy(sound = sound) }
        val current = _state.value
        when {
            current.sound == sound -> Unit
            current.isOn -> {
                _state.update { it.copy(sound = sound) }
                load(sound)
            }
            else -> {
                if (current.status == AmbienceStatus.PAUSED) releaseDecks()
                _state.update { it.copy(sound = sound) }
            }
        }
    }

    override fun setVolume(percent: Int) {
        val value = percent.coerceIn(0, 100)
        _settings.update { it.copy(volumePercent = value) }
        updateTargetLevel()
        persist(debounce = true) { it.copy(volumePercent = value) }
    }

    override fun setVolumeWithMedia(percent: Int) {
        val value = percent.coerceIn(0, 100)
        _settings.update { it.copy(volumeWithMediaPercent = value) }
        updateTargetLevel()
        persist(debounce = true) { it.copy(volumeWithMediaPercent = value) }
    }

    override fun startTimer(durationMs: Long) {
        if (!_state.value.isOn) return
        timerJob?.cancel()
        _state.update { it.copy(timerEndsAtMs = System.currentTimeMillis() + durationMs) }
        timerJob = scope.launch {
            delay((durationMs - TIMER_FADE_MS).coerceAtLeast(0L))
            stop(TIMER_FADE_MS.coerceAtMost(durationMs))
        }
    }

    override fun cancelTimer() {
        timerJob?.cancel()
        _state.update { it.copy(timerEndsAtMs = null) }
    }

    private fun applySettings(settings: AmbienceSettings) {
        _settings.value = settings
        if (!_state.value.isOn && _state.value.status != AmbienceStatus.PAUSED) {
            _state.update { it.copy(sound = settings.sound) }
        }
        signals.setScreenOffWatched(settings.stopWhenLocked)
        reconcile()
    }

    private fun onDirectOutput(active: Boolean) {
        directOutputActive = active
        _state.update { it.copy(blockedByDirectOutput = active) }
        if (active && _state.value.status != AmbienceStatus.STOPPED) stop()
    }

    private fun reconcile() {
        val current = _state.value
        if (!current.isOn) return
        val mediaPlaying = _musicPlaying.value || otherMediaPlaying
        val hold = when {
            inCall -> AmbienceHoldReason.CALL
            mediaPlaying && !_settings.value.keepPlayingWithMedia -> AmbienceHoldReason.MEDIA
            else -> null
        }
        if (hold != null) {
            if (current.status != AmbienceStatus.HELD || current.holdReason != hold) {
                _state.update { it.copy(status = AmbienceStatus.HELD, holdReason = hold, withMedia = false) }
                fadeTo(0f, HOLD_FADE_MS, ::pauseDecks)
            }
            return
        }
        if (current.status == AmbienceStatus.HELD) {
            decks[activeDeck]?.takeIf { it.clip >= 0 }?.player?.play() ?: loadedSound?.let(::load)
            afterFade = null
            fadeTo(1f, RESUME_FADE_MS)
        }
        _state.update { it.copy(status = AmbienceStatus.PLAYING, holdReason = null, withMedia = mediaPlaying) }
        updateTargetLevel()
    }

    private fun updateTargetLevel() {
        val settings = _settings.value
        val percent = if (_state.value.withMedia) settings.volumeWithMediaPercent else settings.volumePercent
        val linear = percent / 100f
        targetLevel = linear * linear
        ensureTicking()
    }

    private fun load(sound: AmbienceSound) {
        val newClips = runCatching { catalog.clips(sound) }.getOrElse {
            Log.w(TAG, "No clips for $sound", it)
            stop()
            return
        }
        finishCrossfadeNow()
        clips = newClips
        loadedSound = sound
        val order = AmbienceSequencer(newClips).also { sequencer = it }
        val first = order.first()
        val active = decks[activeDeck]
        val audible = envelope > 0f && active != null && active.clip >= 0
        if (audible) {
            val next = 1 - activeDeck
            prepare(next, first, playWhenReady = true)
            crossfade = Crossfade(activeDeck, next, SWITCH_CROSSFADE_MS, SystemClock.elapsedRealtime())
        } else {
            val held = _state.value.status == AmbienceStatus.HELD
            decks.forEachIndexed { index, deck -> if (deck != null && index != activeDeck) resetDeck(deck) }
            prepare(activeDeck, first, playWhenReady = !held)
            requireDeck(activeDeck).weight = 1f
            envelope = 0f
            if (!held) fadeTo(1f, START_FADE_MS)
        }
        ensureTicking()
    }

    private fun prepare(deckIndex: Int, clipIndex: Int, playWhenReady: Boolean) {
        val deck = requireDeck(deckIndex)
        deck.clip = clipIndex
        deck.weight = 0f
        deck.player.volume = 0f
        deck.player.setMediaItem(MediaItem.fromUri(clips[clipIndex].uri))
        deck.player.prepare()
        deck.player.playWhenReady = playWhenReady
    }

    private fun requireDeck(index: Int): Deck = decks[index] ?: createDeck(index).also { decks[index] = it }

    private fun createDeck(index: Int): Deck {
        val renderers = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        val player = ExoPlayer.Builder(context, renderers)
            .setAudioAttributes(AMBIENCE_ATTRIBUTES, false)
            .setHandleAudioBecomingNoisy(false)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(2_000, 8_000, 250, 500)
                    .build(),
            )
            .build()
        player.volume = 0f
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) consecutiveErrors = 0
                if (playbackState == Player.STATE_ENDED && index == activeDeck && crossfade == null) advanceNow()
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w(TAG, "Ambience clip failed", error)
                consecutiveErrors++
                if (consecutiveErrors > MAX_CONSECUTIVE_ERRORS) {
                    stop()
                } else if (index == activeDeck) {
                    advanceNow()
                }
            }
        })
        return Deck(player)
    }

    private fun advanceNow() {
        val order = sequencer ?: return
        val active = decks[activeDeck] ?: return
        if (active.clip < 0 || _state.value.status != AmbienceStatus.PLAYING) return
        val next = 1 - activeDeck
        val nextDeck = decks[next]
        if (nextDeck == null || nextDeck.clip < 0) prepare(next, order.next(active.clip), playWhenReady = true)
        requireDeck(next).player.play()
        Log.d(TAG, "clip ended before its crossfade, recovering")
        crossfade = Crossfade(activeDeck, next, RECOVERY_CROSSFADE_MS, SystemClock.elapsedRealtime())
        ensureTicking()
    }

    private fun scheduleNextClip(nowMs: Long) {
        if (_state.value.status != AmbienceStatus.PLAYING) return
        val order = sequencer ?: return
        val active = decks[activeDeck] ?: return
        val player = active.player
        if (active.clip < 0 || player.playbackState != Player.STATE_READY) return
        val remaining = active.remainingMs() ?: return
        val next = 1 - activeDeck
        if (remaining <= PRELOAD_AHEAD_MS && (decks[next]?.clip ?: -1) < 0) {
            prepare(next, order.next(active.clip), playWhenReady = false)
        }
        val nextDeck = decks[next] ?: return
        val ready = nextDeck.clip >= 0 && nextDeck.player.playbackState == Player.STATE_READY
        if (remaining <= CLIP_CROSSFADE_MS + START_LEAD_MS && ready) {
            nextDeck.player.play()
            crossfade = Crossfade(activeDeck, next, CLIP_CROSSFADE_MS, nowMs)
            Log.d(TAG, "crossfade ${active.clip} -> ${nextDeck.clip}, ${remaining}ms left")
        }
    }

    private fun Deck.remainingMs(): Long? {
        if (clip < 0) return null
        if (player.playbackState == Player.STATE_ENDED) return 0L
        val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: clips.getOrNull(clip)?.durationMs ?: return null
        return (duration - player.currentPosition).coerceAtLeast(0L)
    }

    private fun anchorCrossfade(fade: Crossfade, now: Long) {
        val incoming = decks[fade.to]?.player
        val audible = incoming != null && incoming.isPlaying && incoming.currentPosition > 0
        if (!audible && now - fade.requestedAtMs < ANCHOR_TIMEOUT_MS) return
        fade.startMs = now
        val outgoingLeft = decks[fade.from]?.remainingMs()
        if (outgoingLeft != null) {
            fade.durationMs = minOf(fade.targetMs, outgoingLeft - END_MARGIN_MS).coerceAtLeast(MIN_CROSSFADE_MS)
        }
    }

    private fun finishCrossfadeNow() {
        val fade = crossfade ?: return
        crossfade = null
        decks[fade.from]?.let(::resetDeck)
        activeDeck = fade.to
        decks[fade.to]?.weight = 1f
    }

    private fun fadeTo(target: Float, durationMs: Long, then: (() -> Unit)? = null) {
        envelopeTarget = target
        envelopePerMs = 1f / durationMs.coerceAtLeast(1L)
        afterFade = then
        ensureTicking()
    }

    private fun ensureTicking() {
        if (tickJob?.isActive == true) return
        lastTickMs = SystemClock.elapsedRealtime()
        tickJob = scope.launch {
            while (isActive) {
                val nextDelay = tick() ?: break
                delay(nextDelay)
            }
        }
    }

    private fun tick(): Long? {
        val now = SystemClock.elapsedRealtime()
        val elapsed = (now - lastTickMs).coerceIn(0L, MAX_TICK_GAP_MS)
        lastTickMs = now

        if (envelope != envelopeTarget) {
            val step = elapsed * envelopePerMs
            envelope = if (envelope < envelopeTarget) {
                (envelope + step).coerceAtMost(envelopeTarget)
            } else {
                (envelope - step).coerceAtLeast(envelopeTarget)
            }
        }
        if (level != targetLevel) {
            val step = elapsed / LEVEL_RAMP_MS.toFloat()
            level = if (level < targetLevel) (level + step).coerceAtMost(targetLevel) else (level - step).coerceAtLeast(targetLevel)
        }

        val fade = crossfade
        if (fade != null) {
            if (fade.startMs < 0) anchorCrossfade(fade, now)
            val progress = if (fade.startMs < 0) 0f else ((now - fade.startMs).toFloat() / fade.durationMs).coerceIn(0f, 1f)
            decks[fade.from]?.weight = cos(progress * PI / 2).toFloat()
            decks[fade.to]?.weight = sin(progress * PI / 2).toFloat()
            if (progress >= 1f) finishCrossfadeNow()
        } else {
            scheduleNextClip(now)
        }
        applyVolumes()

        if (envelope == envelopeTarget && envelopeTarget == 0f) {
            afterFade?.let { action ->
                afterFade = null
                action()
            }
        }

        val fading = envelope != envelopeTarget || level != targetLevel || crossfade != null
        val running = _state.value.status == AmbienceStatus.PLAYING
        return when {
            fading -> FAST_TICK_MS
            running -> SLOW_TICK_MS
            else -> null
        }
    }

    private fun applyVolumes() {
        decks.forEach { deck -> deck?.player?.volume = (deck.weight * envelope * level).coerceIn(0f, 1f) }
    }

    private fun pauseDecks() {
        finishCrossfadeNow()
        decks.forEach { it?.player?.pause() }
    }

    private fun resetDeck(deck: Deck) {
        deck.player.stop()
        deck.player.clearMediaItems()
        deck.player.volume = 0f
        deck.clip = -1
        deck.weight = 0f
    }

    private fun releaseDecks() {
        crossfade = null
        decks.forEachIndexed { index, deck ->
            deck?.player?.release()
            decks[index] = null
        }
        activeDeck = 0
        loadedSound = null
        sequencer = null
        envelope = 0f
        envelopeTarget = 0f
        afterFade = null
    }

    private fun persist(debounce: Boolean = false, transform: (AmbienceSettings) -> AmbienceSettings) {
        if (debounce) persistJob?.cancel()
        val job = scope.launch {
            if (debounce) delay(PERSIST_DEBOUNCE_MS)
            settingsRepository.updateAmbience(transform)
        }
        if (debounce) persistJob = job
    }

    private companion object {
        const val TAG = "AmbienceEngine"
        const val START_FADE_MS = 1_500L
        const val RESUME_FADE_MS = 900L
        const val PAUSE_FADE_MS = 600L
        const val STOP_FADE_MS = 1_000L
        const val HOLD_FADE_MS = 700L
        const val TIMER_FADE_MS = 8_000L
        const val CLIP_CROSSFADE_MS = 5_000L
        const val START_LEAD_MS = 800L
        const val ANCHOR_TIMEOUT_MS = 1_500L
        const val END_MARGIN_MS = 80L
        const val SWITCH_CROSSFADE_MS = 1_800L
        const val RECOVERY_CROSSFADE_MS = 400L
        const val MIN_CROSSFADE_MS = 400L
        const val PRELOAD_AHEAD_MS = 12_000L
        const val LEVEL_RAMP_MS = 600L
        const val FAST_TICK_MS = 32L
        const val SLOW_TICK_MS = 250L
        const val MAX_TICK_GAP_MS = 200L
        const val RELEASE_AFTER_PAUSE_MS = 30_000L
        const val PERSIST_DEBOUNCE_MS = 400L
        const val MAX_CONSECUTIVE_ERRORS = 3

        val AMBIENCE_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SONIFICATION)
            .build()

        val DIRECT_OUTPUT_STATES = setOf(
            ExternalAudioConnectionState.CONFIGURING,
            ExternalAudioConnectionState.STREAMING,
            ExternalAudioConnectionState.PAUSED,
            ExternalAudioConnectionState.RECOVERING,
        )
    }
}

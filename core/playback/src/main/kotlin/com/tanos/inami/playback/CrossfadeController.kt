package com.tanos.inami.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.tanos.inami.model.CrossfadeCurve
import com.tanos.inami.playback.queue.MediaItemMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.pow

@UnstableApi
class CrossfadeController(
    private val primary: ExoPlayer,
    private val scope: CoroutineScope,
    private val secondaryFactory: () -> InamiPlayer,
    private val onSecondaryPrepared: (InamiPlayer, MediaItem) -> Unit = { _, _ -> },
    private val onTargetChanged: (CrossfadeTarget?) -> Unit = {},
    /** When true the crossfade must stand down (e.g. sleep timer armed for end of track). */
    private val isSuppressed: () -> Boolean = { false },
) {
    @Volatile private var enabled = false
    @Volatile private var durationMs = DEFAULT_DURATION_MS
    @Volatile private var curve = CrossfadeCurve.EQUAL_POWER
    @Volatile private var customCurveStrength = 1.5f

    private var tickerJob: Job? = null
    private var secondaryCleanupJob: Job? = null
    private var secondaryOwner: InamiPlayer? = null
    private val secondary: ExoPlayer?
        get() = secondaryOwner?.exoPlayer
    private var handoffGeneration = 0L
    private var primedIndex = C.INDEX_UNSET
    private var primedMediaId: String? = null

    private var fading = false
    private var announcedMediaId: String? = null
    private var announcedWhilePlaying = false
    private var handoffTransitionRequested = false
    private var fadeStartedAtMs = 0L
    private var activeFadeDurationMs = 0L
    private var primaryBaseVolume = 1f

    private var handoff = false
    private var handoffStartedAtMs = 0L
    private var handoffSeekAtMs = 0L
    private var handoffSeekAttempts = 0
    private var handoffRampStartedAtMs = 0L
    private var handoffRampMode = CrossfadeHandoffRampMode.NONE
    private var handoffStableTicks = 0
    private var handoffPrimaryAdvanceTicks = 0
    private var handoffPrimaryAudibleSinceMs = 0L
    private var lastHandoffPrimaryPositionMs = C.TIME_UNSET
    private var lastHandoffTraceAtMs = 0L
    private var expectedPrimarySeekIndex = C.INDEX_UNSET
    private var expectedPrimarySeekPositionMs = C.TIME_UNSET
    private var lastTrace: String? = null

    fun configure(enabled: Boolean, durationMs: Int, curve: CrossfadeCurve, customCurveStrength: Float = 1.5f) {
        this.enabled = enabled
        this.durationMs = durationMs.toLong().coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)
        this.curve = curve
        this.customCurveStrength = customCurveStrength.coerceIn(0.25f, 4f)
        trace("configured enabled=$enabled durationMs=${this.durationMs} curve=$curve")
        if (enabled) {
            startTicker()
        } else {
            stopTicker()
            stopOverlap(restorePrimaryVolume = true)
        }
    }

    fun onPrimaryTransition(mediaItem: MediaItem?, reason: Int) {
        val isExpectedAutoTransition =
            fading &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    (handoffTransitionRequested && reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)) &&
                !primedMediaId.isNullOrBlank() &&
                primedMediaId == mediaItem?.mediaId

        if (isExpectedAutoTransition) {
            if (primary.playWhenReady) {
                beginHandoff()
            } else {
                stopOverlap(restorePrimaryVolume = true)
            }
        } else {
            stopOverlap(restorePrimaryVolume = fading || handoff)
        }
    }

    fun onPrimaryPositionDiscontinuity(newIndex: Int, newPositionMs: Long, reason: Int) {
        if (reason != Player.DISCONTINUITY_REASON_SEEK) return
        val expectedSeek =
            newIndex == expectedPrimarySeekIndex &&
                expectedPrimarySeekPositionMs != C.TIME_UNSET &&
                abs(newPositionMs - expectedPrimarySeekPositionMs) <= INTERNAL_SEEK_TOLERANCE_MS
        clearExpectedPrimarySeek()
        if (!expectedSeek && (fading || handoff || handoffTransitionRequested || primedIndex != C.INDEX_UNSET)) {
            trace("external seek invalidated overlap index=$newIndex positionMs=$newPositionMs")
            stopOverlap(restorePrimaryVolume = fading || handoff || handoffTransitionRequested)
        }
    }

    fun onPrimaryPlaybackStateChanged(playbackState: Int) {
        if (playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED) return
        val overlapStillAudible = secondary?.isPlaying == true &&
            (fading || handoff || handoffTransitionRequested)
        if (overlapStillAudible) {
            trace("primary state=$playbackState ignored while overlap remains audible generation=$handoffGeneration")
            return
        }
        stopOverlap(restorePrimaryVolume = true)
    }

    fun onPrimaryPlayWhenReadyChanged(playWhenReady: Boolean) {
        when (CrossfadePausePolicy.nextAction(playWhenReady, fading, handoff)) {
            CrossfadePauseAction.NONE -> Unit
            CrossfadePauseAction.PROMOTE_TARGET -> promoteTargetWhilePaused()
            CrossfadePauseAction.COMPLETE_HANDOFF -> stopOverlap(restorePrimaryVolume = true)
        }
    }

    fun release() {
        stopTicker()
        stopOverlap(restorePrimaryVolume = true)
        runCatching { secondaryOwner?.exoPlayer?.release() }
        secondaryOwner = null
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            trace("ticker started")
            while (isActive) {
                try {
                    tick()
                } catch (error: Throwable) {
                    Log.e(TRACE_TAG, "ticker failed", error)
                }
                delay(
                    when {
                        handoff -> HANDOFF_TICK_MS
                        fading -> FADE_TICK_MS
                        else -> IDLE_TICK_MS
                    },
                )
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    /** True while the crossfade has effectively taken over track advancement. */
    val isAdvancing: Boolean
        get() = handoff || handoffTransitionRequested

    /**
     * Where "next" should land while a fade is audible. The listener already hears the upcoming song, so skipping
     * means leaving it too: returns the item after the fade target, or null when the normal skip is right.
     */
    fun skipPastFadeTargetIndex(): Int? {
        if (!fading || handoffTransitionRequested || handoff) return null
        val target = primedIndex.takeIf { isPrimedTargetValid() } ?: return null
        val next = primary.currentTimeline.takeUnless { it.isEmpty }
            ?.getNextWindowIndex(target, primary.repeatMode.takeIf { it != Player.REPEAT_MODE_ONE } ?: Player.REPEAT_MODE_OFF, primary.shuffleModeEnabled)
            ?: return null
        if (next == C.INDEX_UNSET) return null
        trace("skip during fade; skipping target index=$target to index=$next")
        stopOverlap(restorePrimaryVolume = true)
        return next
    }

    private fun tick() {
        if (!enabled) return

        if (isSuppressed()) {
            // Let the current track run to its natural end (AUTO transition) so features
            // like the end-of-track sleep timer keep working; discard any primed overlap.
            stopOverlap(restorePrimaryVolume = fading || handoff)
            return
        }

        if (!primary.playWhenReady) {
            stopOverlap(restorePrimaryVolume = fading || handoff)
            return
        }

        if (primedIndex != C.INDEX_UNSET && !isPrimedTargetValid()) {
            trace("primed target invalidated index=$primedIndex mediaId=$primedMediaId")
            stopOverlap(restorePrimaryVolume = fading || handoff || handoffTransitionRequested)
        }

        if (handoff) {
            updateHandoff()
            return
        }

        if (fading) {
            updateFade()
            return
        }

        if (!primary.isPlaying || primary.repeatMode == Player.REPEAT_MODE_ONE) {
            unprime()
            return
        }

        val nextIndex = primary.nextMediaItemIndex
        val trackDurationMs = primary.duration
        if (nextIndex == C.INDEX_UNSET || trackDurationMs == C.TIME_UNSET || trackDurationMs <= 0L) {
            unprime()
            return
        }

        val remainingMs = (trackDurationMs - primary.currentPosition).coerceAtLeast(0L)
        if (CrossfadeTrigger.shouldPreload(remainingMs, durationMs)) {
            prime(nextIndex)
        } else {
            unprime()
        }

        if (primedIndex == nextIndex && canBeginFade(remainingMs)) {
            beginFade(remainingMs)
        }
    }

    private fun prime(nextIndex: Int) {
        val item = runCatching { primary.getMediaItemAt(nextIndex) }.getOrNull() ?: return
        if (!SmartShuffleFallbackPolicy.canCrossfadeInto(MediaItemMapper.isPendingStream(item))) {
            unprime()
            return
        }
        if (primedIndex == nextIndex && primedMediaId == item.mediaId) return

        stopOverlap(restorePrimaryVolume = false)
        val overlap = runCatching { ensureSecondary() }.getOrElse {
            Log.e(TRACE_TAG, "failed to create overlap player", it)
            stopOverlap(restorePrimaryVolume = false)
            return
        }
        val prepareResult = runCatching {
            secondaryOwner?.let { onSecondaryPrepared(it, item) }
            overlap.volume = 0f
            overlap.setMediaItem(item)
            overlap.prepare()
            // Prepare and buffer without silently consuming the start of the next song.
            overlap.playWhenReady = false
        }

        if (prepareResult.isSuccess) {
            primedIndex = nextIndex
            primedMediaId = item.mediaId
            trace("primed index=$nextIndex mediaId=${item.mediaId}")
        } else {
            Log.e(TRACE_TAG, "failed to prepare overlap player", prepareResult.exceptionOrNull())
            stopOverlap(restorePrimaryVolume = false)
        }
    }

    private fun canBeginFade(remainingMs: Long): Boolean {
        val overlap = secondary ?: return false
        val canStart = CrossfadeTrigger.canStart(
            remainingMs = remainingMs,
            fadeDurationMs = durationMs,
            overlapReady = overlap.playbackState == Player.STATE_READY,
        )
        return canStart
    }

    private fun beginFade(remainingMs: Long) {
        val overlap = secondary ?: return
        primaryBaseVolume = primary.volume.coerceIn(0f, 1f)
        activeFadeDurationMs = minOf(durationMs, remainingMs).coerceAtLeast(1L)
        fadeStartedAtMs = SystemClock.elapsedRealtime()
        fading = true
        handoffTransitionRequested = false
        announcedMediaId = primedMediaId
        overlap.volume = 0f
        overlap.playWhenReady = true
        announceTarget(overlap)
        trace("fade started durationMs=$activeFadeDurationMs target=$primedMediaId")
        updateFade()
    }

    private fun announceTarget(overlap: ExoPlayer) {
        val mediaId = announcedMediaId ?: return
        announcedWhilePlaying = overlap.isPlaying
        onTargetChanged(
            CrossfadeTarget(
                mediaId = mediaId,
                positionMs = overlap.currentPosition.coerceAtLeast(0L),
                sampledAtElapsedRealtimeMs = SystemClock.elapsedRealtime(),
                durationMs = overlap.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L,
            ),
        )
    }

    private fun updateFade() {
        if (!isPrimedTargetValid()) {
            trace("primed target invalidated during fade index=$primedIndex mediaId=$primedMediaId")
            stopOverlap(restorePrimaryVolume = true)
            return
        }
        val overlap = secondary ?: run {
            stopOverlap(restorePrimaryVolume = true)
            return
        }
        if (overlap.playbackState == Player.STATE_IDLE || overlap.playbackState == Player.STATE_ENDED) {
            stopOverlap(restorePrimaryVolume = true)
            return
        }

        // Re-anchor once audio actually flows so the app's clock excludes the overlap's start-up latency.
        if (!announcedWhilePlaying && overlap.isPlaying) announceTarget(overlap)

        val elapsedMs = (SystemClock.elapsedRealtime() - fadeStartedAtMs).coerceAtLeast(0L)
        val fraction = CrossfadeTrigger.progress(elapsedMs, activeFadeDurationMs)
        primary.volume = (primaryBaseVolume * fadeOutVolume(curve, fraction, customCurveStrength)).coerceIn(0f, 1f)
        overlap.volume = (primaryBaseVolume * fadeInVolume(curve, fraction, customCurveStrength)).coerceIn(0f, 1f)

        // Do not wait indefinitely for the primary player's natural boundary. Once the
        // requested fade duration is complete, make the next item current at the exact
        // position already being heard from the overlap player.
        if (fraction >= 1f && !handoffTransitionRequested) {
            val targetIndex = primedIndex
            if (targetIndex == C.INDEX_UNSET || targetIndex >= primary.mediaItemCount) {
                stopOverlap(restorePrimaryVolume = true)
                return
            }
            handoffTransitionRequested = true
            primary.volume = 0f
            overlap.volume = primaryBaseVolume
            seekPrimaryForHandoff(targetIndex, overlap.currentPosition.coerceAtLeast(0L))
            trace("fade complete; advancing index=$targetIndex positionMs=${overlap.currentPosition}")
        }
    }

    private fun promoteTargetWhilePaused() {
        val overlap = secondary ?: run {
            stopOverlap(restorePrimaryVolume = true)
            return
        }
        val targetIndex = primedIndex
        if (targetIndex == C.INDEX_UNSET || targetIndex >= primary.mediaItemCount) {
            stopOverlap(restorePrimaryVolume = true)
            return
        }

        overlap.playWhenReady = false
        handoffTransitionRequested = true
        primary.volume = 0f
        seekPrimaryForHandoff(targetIndex, overlap.currentPosition.coerceAtLeast(0L))
        trace("paused fade promoted index=$targetIndex positionMs=${overlap.currentPosition}")
    }

    private fun beginHandoff() {
        val overlap = secondary ?: run {
            stopOverlap(restorePrimaryVolume = true)
            return
        }
        handoff = true
        handoffStartedAtMs = SystemClock.elapsedRealtime()
        handoffSeekAtMs = handoffStartedAtMs
        handoffSeekAttempts = 1
        handoffRampStartedAtMs = 0L
        handoffRampMode = CrossfadeHandoffRampMode.NONE
        handoffStableTicks = 0
        handoffPrimaryAdvanceTicks = 0
        handoffPrimaryAudibleSinceMs = 0L
        lastHandoffPrimaryPositionMs = C.TIME_UNSET
        lastHandoffTraceAtMs = 0L
        primary.volume = 0f
        overlap.volume = primaryBaseVolume
        trace("handoff started generation=$handoffGeneration seekAttempts=$handoffSeekAttempts")
        updateHandoff()
    }

    private fun updateHandoff() {
        val overlap = secondary ?: run {
            stopOverlap(restorePrimaryVolume = true)
            return
        }
        val nowMs = SystemClock.elapsedRealtime()
        if (overlap.playbackState == Player.STATE_IDLE || overlap.playbackState == Player.STATE_ENDED) {
            trace("overlap ended during handoff generation=$handoffGeneration")
            stopOverlap(restorePrimaryVolume = true)
            return
        }

        val primaryPositionMs = primary.currentPosition.coerceAtLeast(0L)
        val secondaryPositionMs = overlap.currentPosition.coerceAtLeast(0L)
        val driftMs = primaryPositionMs - secondaryPositionMs
        val primaryReady = primary.playbackState == Player.STATE_READY
        val primaryPlaying = primary.isPlaying
        val primaryAdvanced = lastHandoffPrimaryPositionMs != C.TIME_UNSET &&
            primaryPositionMs > lastHandoffPrimaryPositionMs
        handoffPrimaryAdvanceTicks = if (primaryReady && primaryPlaying && primaryAdvanced) {
            handoffPrimaryAdvanceTicks + 1
        } else {
            0
        }
        // A freshly sought player reports READY and a moving clock before its AudioTrack is actually audible.
        // Ramping then dips the volume for a moment, which is heard as a cut, so wait for real output first.
        handoffPrimaryAudibleSinceMs = when {
            handoffPrimaryAdvanceTicks == 0 -> 0L
            handoffPrimaryAudibleSinceMs == 0L -> nowMs
            else -> handoffPrimaryAudibleSinceMs
        }
        lastHandoffPrimaryPositionMs = primaryPositionMs
        handoffStableTicks = if (
            primaryReady && primaryPlaying && abs(driftMs) <= CrossfadeHandoffPolicy.RAMP_START_DRIFT_MS
        ) {
            handoffStableTicks + 1
        } else {
            0
        }
        val primaryAdvancing = handoffPrimaryAdvanceTicks >= PRIMARY_ADVANCE_TICKS_REQUIRED &&
            handoffPrimaryAudibleSinceMs != 0L &&
            nowMs - handoffPrimaryAudibleSinceMs >= PRIMARY_AUDIBLE_WARMUP_MS
        val timedOut = nowMs - handoffStartedAtMs >= HANDOFF_TIMEOUT_MS
        traceHandoffSample(
            nowMs = nowMs,
            overlap = overlap,
            primaryPositionMs = primaryPositionMs,
            secondaryPositionMs = secondaryPositionMs,
            driftMs = driftMs,
        )

        if (handoffRampMode == CrossfadeHandoffRampMode.NONE) {
            when (
                CrossfadeHandoffPolicy.nextAction(
                    primaryReady = primaryReady,
                    primaryPlaying = primaryPlaying,
                    primaryAdvancing = primaryAdvancing,
                    driftMs = driftMs,
                    stableTicks = handoffStableTicks,
                    seekAttempts = handoffSeekAttempts,
                    millisSinceLastSeek = (nowMs - handoffSeekAtMs).coerceAtLeast(0L),
                    timedOut = timedOut,
                )
            ) {
                CrossfadeHandoffAction.WAIT -> {
                    primary.volume = 0f
                    overlap.volume = primaryBaseVolume
                    if (timedOut && (!primaryReady || !primaryPlaying || !primaryAdvancing)) {
                        trace("handoff timeout waiting for usable primary generation=$handoffGeneration")
                    }
                    return
                }

                CrossfadeHandoffAction.RETRY_EXACT_SEEK -> {
                    seekPrimaryForHandoff(primary.currentMediaItemIndex, secondaryPositionMs)
                    handoffSeekAtMs = nowMs
                    handoffSeekAttempts += 1
                    handoffStableTicks = 0
                    handoffPrimaryAdvanceTicks = 0
                    handoffPrimaryAudibleSinceMs = 0L
                    lastHandoffPrimaryPositionMs = C.TIME_UNSET
                    primary.volume = 0f
                    overlap.volume = primaryBaseVolume
                    trace(
                        "handoff exact-seek retry=$handoffSeekAttempts positionMs=$secondaryPositionMs " +
                            "generation=$handoffGeneration",
                    )
                    return
                }

                CrossfadeHandoffAction.START_RAMP -> startHandoffRamp(
                    mode = CrossfadeHandoffRampMode.NORMAL,
                    nowMs = nowMs,
                    driftMs = driftMs,
                )

                CrossfadeHandoffAction.START_SAFE_RAMP -> startHandoffRamp(
                    mode = CrossfadeHandoffRampMode.SAFE,
                    nowMs = nowMs,
                    driftMs = driftMs,
                )
            }
        }

        if (!primaryReady || !primaryPlaying || !primaryAdvancing) {
            handoffRampMode = CrossfadeHandoffRampMode.NONE
            handoffRampStartedAtMs = 0L
            handoffStableTicks = 0
            primary.volume = 0f
            overlap.volume = primaryBaseVolume
            trace("handoff ramp cancelled; primary no longer usable generation=$handoffGeneration")
            return
        }
        updateHandoffRamp(overlap, nowMs)
    }

    private fun startHandoffRamp(
        mode: CrossfadeHandoffRampMode,
        nowMs: Long,
        driftMs: Long,
    ) {
        handoffRampMode = mode
        handoffRampStartedAtMs = nowMs
        trace(
            "handoff ${mode.name.lowercase()} ramp started driftMs=$driftMs stableTicks=$handoffStableTicks " +
                "generation=$handoffGeneration",
        )
    }

    private fun updateHandoffRamp(overlap: ExoPlayer, nowMs: Long) {
        val durationMs = when (handoffRampMode) {
            CrossfadeHandoffRampMode.NORMAL -> HANDOFF_RAMP_MS
            CrossfadeHandoffRampMode.SAFE -> HANDOFF_SAFE_RAMP_MS
            CrossfadeHandoffRampMode.NONE -> return
        }
        val fraction = ((nowMs - handoffRampStartedAtMs).toFloat() / durationMs).coerceIn(0f, 1f)
        primary.volume = handoffPrimaryVolume(primaryBaseVolume, fraction)
        overlap.volume = handoffSecondaryVolume(primaryBaseVolume, fraction)
        if (fraction >= 1f) finishAudibleHandoff(overlap)
    }

    private fun finishAudibleHandoff(overlap: ExoPlayer) {
        primary.volume = primaryBaseVolume
        overlap.volume = 0f
        primary.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        clearExpectedPrimarySeek()
        fading = false
        handoff = false
        handoffTransitionRequested = false
        fadeStartedAtMs = 0L
        activeFadeDurationMs = 0L
        handoffStartedAtMs = 0L
        handoffSeekAtMs = 0L
        handoffSeekAttempts = 0
        handoffRampStartedAtMs = 0L
        handoffRampMode = CrossfadeHandoffRampMode.NONE
        handoffStableTicks = 0
        handoffPrimaryAdvanceTicks = 0
        handoffPrimaryAudibleSinceMs = 0L
        lastHandoffPrimaryPositionMs = C.TIME_UNSET
        primedIndex = C.INDEX_UNSET
        primedMediaId = null
        if (announcedMediaId != null) {
            announcedMediaId = null
            announcedWhilePlaying = false
            onTargetChanged(null)
        }
        trace("handoff audible ramp complete; cleanup scheduled generation=$handoffGeneration")
        scheduleSecondaryCleanup()
    }

    private fun traceHandoffSample(
        nowMs: Long,
        overlap: ExoPlayer,
        primaryPositionMs: Long,
        secondaryPositionMs: Long,
        driftMs: Long,
    ) {
        if (nowMs - lastHandoffTraceAtMs < HANDOFF_TRACE_INTERVAL_MS) return
        lastHandoffTraceAtMs = nowMs
        Log.d(
            TRACE_TAG,
            "event=handoffSample generation=$handoffGeneration primaryState=${primary.playbackState} " +
                "secondaryState=${overlap.playbackState} primaryPlaying=${primary.isPlaying} " +
                "secondaryPlaying=${overlap.isPlaying} primaryPosition=$primaryPositionMs " +
                "secondaryPosition=$secondaryPositionMs driftMs=$driftMs primaryVolume=${primary.volume} " +
                "secondaryVolume=${overlap.volume} seekAttempts=$handoffSeekAttempts " +
                "stableTicks=$handoffStableTicks advanceTicks=$handoffPrimaryAdvanceTicks " +
                "rampMode=$handoffRampMode",
        )
    }

    private fun scheduleSecondaryCleanup() {
        secondaryCleanupJob?.cancel()
        val generation = handoffGeneration
        secondaryCleanupJob = scope.launch {
            delay(SECONDARY_RELEASE_GRACE_MS)
            if (
                !CrossfadeCleanupPolicy.canRun(
                    scheduledGeneration = generation,
                    currentGeneration = handoffGeneration,
                    fading = fading,
                    handoff = handoff,
                    secondaryPrimed = primedIndex != C.INDEX_UNSET,
                )
            ) {
                return@launch
            }
            secondary?.let { overlap ->
                runCatching {
                    overlap.volume = 0f
                    overlap.playWhenReady = false
                    overlap.stop()
                    overlap.clearMediaItems()
                }
            }
            trace("secondary cleanup executed generation=$generation")
            secondaryCleanupJob = null
        }
    }

    private fun unprime() {
        if (!fading && !handoff && primedIndex != C.INDEX_UNSET) {
            stopOverlap(restorePrimaryVolume = false)
        }
    }

    private fun isPrimedTargetValid(): Boolean =
        primedIndex in 0 until primary.mediaItemCount &&
            primary.getMediaItemAt(primedIndex).mediaId == primedMediaId

    private fun seekPrimaryForHandoff(index: Int, positionMs: Long) {
        expectedPrimarySeekIndex = index
        expectedPrimarySeekPositionMs = positionMs
        primary.setSeekParameters(SeekParameters.EXACT)
        primary.seekTo(index, positionMs)
    }

    private fun clearExpectedPrimarySeek() {
        expectedPrimarySeekIndex = C.INDEX_UNSET
        expectedPrimarySeekPositionMs = C.TIME_UNSET
    }

    private fun stopOverlap(restorePrimaryVolume: Boolean) {
        secondaryCleanupJob?.cancel()
        secondaryCleanupJob = null
        handoffGeneration += 1
        clearExpectedPrimarySeek()
        val wasActive = fading || handoff
        val restoreSeekParameters = handoffTransitionRequested || handoffSeekAttempts > 0
        secondary?.let { overlap ->
            runCatching {
                overlap.playWhenReady = false
                overlap.stop()
                overlap.clearMediaItems()
                overlap.volume = 0f
            }
        }

        fading = false
        handoff = false
        handoffTransitionRequested = false
        fadeStartedAtMs = 0L
        activeFadeDurationMs = 0L
        handoffStartedAtMs = 0L
        handoffSeekAtMs = 0L
        handoffSeekAttempts = 0
        handoffRampStartedAtMs = 0L
        handoffRampMode = CrossfadeHandoffRampMode.NONE
        handoffStableTicks = 0
        handoffPrimaryAdvanceTicks = 0
        handoffPrimaryAudibleSinceMs = 0L
        lastHandoffPrimaryPositionMs = C.TIME_UNSET
        lastHandoffTraceAtMs = 0L
        primedIndex = C.INDEX_UNSET
        primedMediaId = null

        if (announcedMediaId != null) {
            announcedMediaId = null
            announcedWhilePlaying = false
            onTargetChanged(null)
        }

        if (restoreSeekParameters) primary.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        if (restorePrimaryVolume && wasActive) primary.volume = primaryBaseVolume
    }

    private fun ensureSecondary(): ExoPlayer {
        val owner = secondaryOwner ?: secondaryFactory().also { secondaryOwner = it }
        return owner.exoPlayer
    }

    private fun trace(message: String) {
        if (message == lastTrace) return
        lastTrace = message
        Log.i(TRACE_TAG, message)
    }

    private companion object {
        const val DEFAULT_DURATION_MS = 6_000L
        const val MIN_DURATION_MS = 500L
        const val MAX_DURATION_MS = 20_000L
        const val IDLE_TICK_MS = 100L
        const val FADE_TICK_MS = 32L
        const val HANDOFF_TICK_MS = 8L
        const val HANDOFF_RAMP_MS = 140L
        const val HANDOFF_SAFE_RAMP_MS = 220L
        const val PRIMARY_AUDIBLE_WARMUP_MS = 300L
        const val SECONDARY_RELEASE_GRACE_MS = 160L
        const val HANDOFF_TRACE_INTERVAL_MS = 80L
        const val HANDOFF_TIMEOUT_MS = 5_000L
        const val PRIMARY_ADVANCE_TICKS_REQUIRED = 2
        const val INTERNAL_SEEK_TOLERANCE_MS = 250L
        const val TRACE_TAG = "InamiCrossfade"
    }
}

/** Pure transition rules kept separate so timing regressions can be unit tested. */
internal object CrossfadeTrigger {
    private const val PRELOAD_LEAD_MS = 3_000L

    fun shouldPreload(remainingMs: Long, fadeDurationMs: Long): Boolean =
        remainingMs in 1L..(fadeDurationMs + PRELOAD_LEAD_MS)

    fun canStart(
        remainingMs: Long,
        fadeDurationMs: Long,
        overlapReady: Boolean,
    ): Boolean {
        if (remainingMs !in 1L..fadeDurationMs || !overlapReady) return false
        // READY already means Media3 has its configured startup buffer. Requiring a
        // second, larger threshold here can permanently deadlock a paused preload.
        return true
    }

    fun progress(elapsedMs: Long, fadeDurationMs: Long): Float =
        (elapsedMs.coerceAtLeast(0L).toFloat() / fadeDurationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
}

internal enum class CrossfadePauseAction {
    NONE,
    PROMOTE_TARGET,
    COMPLETE_HANDOFF,
}

internal object CrossfadePausePolicy {
    fun nextAction(
        playWhenReady: Boolean,
        fading: Boolean,
        handoff: Boolean,
    ): CrossfadePauseAction = when {
        playWhenReady -> CrossfadePauseAction.NONE
        handoff -> CrossfadePauseAction.COMPLETE_HANDOFF
        fading -> CrossfadePauseAction.PROMOTE_TARGET
        else -> CrossfadePauseAction.NONE
    }
}

internal enum class CrossfadeHandoffRampMode {
    NONE,
    NORMAL,
    SAFE,
}

internal enum class CrossfadeHandoffAction {
    WAIT,
    RETRY_EXACT_SEEK,
    START_RAMP,
    START_SAFE_RAMP,
}

internal object CrossfadeHandoffPolicy {
    const val RAMP_START_DRIFT_MS = 10L
    const val REQUIRED_STABLE_TICKS = 3
    private const val RETRY_SETTLE_MS = 150L
    private const val MAX_SEEK_ATTEMPTS = 2

    fun nextAction(
        primaryReady: Boolean,
        primaryPlaying: Boolean,
        primaryAdvancing: Boolean,
        driftMs: Long,
        stableTicks: Int,
        seekAttempts: Int,
        millisSinceLastSeek: Long,
        timedOut: Boolean,
    ): CrossfadeHandoffAction {
        if (!primaryReady || !primaryPlaying || !primaryAdvancing) return CrossfadeHandoffAction.WAIT
        if (abs(driftMs) <= RAMP_START_DRIFT_MS) {
            return if (stableTicks >= REQUIRED_STABLE_TICKS) {
                CrossfadeHandoffAction.START_RAMP
            } else {
                CrossfadeHandoffAction.WAIT
            }
        }
        if (timedOut || seekAttempts >= MAX_SEEK_ATTEMPTS) {
            return CrossfadeHandoffAction.START_SAFE_RAMP
        }
        if (millisSinceLastSeek < RETRY_SETTLE_MS) return CrossfadeHandoffAction.WAIT
        return CrossfadeHandoffAction.RETRY_EXACT_SEEK
    }
}

internal object CrossfadeCleanupPolicy {
    fun canRun(
        scheduledGeneration: Long,
        currentGeneration: Long,
        fading: Boolean,
        handoff: Boolean,
        secondaryPrimed: Boolean,
    ): Boolean = scheduledGeneration == currentGeneration &&
        !fading &&
        !handoff &&
        !secondaryPrimed
}

internal fun handoffPrimaryVolume(baseVolume: Float, fraction: Float): Float =
    (baseVolume.coerceIn(0f, 1f) * fraction.coerceIn(0f, 1f)).coerceIn(0f, 1f)

internal fun handoffSecondaryVolume(baseVolume: Float, fraction: Float): Float =
    (baseVolume.coerceIn(0f, 1f) * (1f - fraction.coerceIn(0f, 1f))).coerceIn(0f, 1f)

internal fun fadeOutVolume(curve: CrossfadeCurve, fraction: Float, customStrength: Float = 1.5f): Float = when (curve) {
    CrossfadeCurve.LINEAR -> 1f - fraction
    CrossfadeCurve.EQUAL_POWER -> cos(fraction * (Math.PI / 2.0)).toFloat()
    CrossfadeCurve.SMOOTH -> 1f - smoothstep(fraction)
    CrossfadeCurve.CUSTOM -> (1f - fraction).coerceIn(0f, 1f).pow(customStrength.coerceIn(0.25f, 4f))
}

internal fun fadeInVolume(curve: CrossfadeCurve, fraction: Float, customStrength: Float = 1.5f): Float = when (curve) {
    CrossfadeCurve.LINEAR -> fraction
    CrossfadeCurve.EQUAL_POWER -> sin(fraction * (Math.PI / 2.0)).toFloat()
    CrossfadeCurve.SMOOTH -> smoothstep(fraction)
    CrossfadeCurve.CUSTOM -> fraction.coerceIn(0f, 1f).pow(customStrength.coerceIn(0.25f, 4f))
}

private fun smoothstep(fraction: Float): Float = fraction * fraction * (3f - 2f * fraction)

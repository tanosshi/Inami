package com.tanos.inami.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import com.tanos.inami.playback.queue.MediaItemMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

@UnstableApi
internal class CrossfadeController(
    private val primary: ExoPlayer,
    private val scope: CoroutineScope,
    private val secondaryFactory: () -> InamiPlayer,
    private val onSecondaryPrepared: (InamiPlayer, MediaItem) -> Unit = { _, _ -> },
    private val onTargetChanged: (CrossfadeTarget?) -> Unit = {},
    /** When true the crossfade must stand down (e.g. sleep timer armed for end of track). */
    private val isSuppressed: () -> Boolean = { false },
    /**
     * A crossfade shaped to these two songs from the audio index, or null to use the fixed one. Must only read cached
     * data: it runs on every idle tick.
     */
    private val planFor: (outgoing: MediaItem, incoming: MediaItem, outgoingDurationMs: Long, fadeMs: Long) -> CrossfadePlan? =
        { _, _, _, _ -> null },
) {
    @Volatile private var enabled = false
    @Volatile private var durationMs = DEFAULT_DURATION_MS

    private var tickerJob: Job? = null
    private var secondaryCleanupJob: Job? = null
    private var secondaryOwner: InamiPlayer? = null
    private val secondary: ExoPlayer?
        get() = secondaryOwner?.exoPlayer
    private var handoffGeneration = 0L
    private var primedIndex = C.INDEX_UNSET
    private var primedMediaId: String? = null

    private var planKey: String? = null
    private var plan: CrossfadePlan? = null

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
    private var handoffPrimaryOutputStarted = false
    private var handoffOutputEpochMs = 0L
    private var handoffSeekBiasMs = 0L
    private var lastHandoffPrimaryPositionMs = C.TIME_UNSET
    private var expectedPrimarySeekIndex = C.INDEX_UNSET
    private var expectedPrimarySeekPositionMs = C.TIME_UNSET

    @Volatile private var primaryOutputStartedAtMs = 0L

    @Volatile private var cachedSeekLeadMs = 0L
    @Volatile private var handoffSeekIssuedAtMs = 0L

    private var handoffSeekTargetMs = C.TIME_UNSET

    private val audioOutputListener = object : AnalyticsListener {
        override fun onAudioPositionAdvancing(
            eventTime: AnalyticsListener.EventTime,
            playoutStartSystemTimeMs: Long,
        ) {
            val nowMs = SystemClock.elapsedRealtime()
            val startedAtMs = playoutStartElapsedMs(nowMs, playoutStartSystemTimeMs)
            val issuedAtMs = handoffSeekIssuedAtMs
            if (issuedAtMs != 0L) {
                handoffSeekIssuedAtMs = 0L
                cachedSeekLeadMs = (startedAtMs - issuedAtMs).coerceIn(0L, MAX_HANDOFF_SEEK_BIAS_MS)
            }
            primaryOutputStartedAtMs = nowMs
        }
    }

    init {
        primary.addAnalyticsListener(audioOutputListener)
    }

    fun configure(enabled: Boolean, durationMs: Int) {
        this.enabled = enabled
        this.durationMs = durationMs.toLong().coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)
        if (enabled) {
            startTicker()
        } else {
            stopTicker()
            stopOverlap(restorePrimaryVolume = true)
        }
    }

    /** A song that is fading in keeps pace with the one it replaces. */
    fun onPlaybackParametersChanged(parameters: PlaybackParameters) {
        val overlap = secondary ?: return
        if (overlap.playbackParameters == parameters) return
        overlap.playbackParameters = parameters
        if (fading) announceTarget(overlap)
    }

    fun onPrimaryTransition(mediaItem: MediaItem?, reason: Int) {
        val toTarget = !primedMediaId.isNullOrBlank() && primedMediaId == mediaItem?.mediaId
        if (CrossfadeHandoffPolicy.isEchoOfHandoff(handoff, toTarget, reason)) return
        val isExpectedAutoTransition =
            fading &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    (handoffTransitionRequested && reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)) &&
                toTarget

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
            stopOverlap(restorePrimaryVolume = fading || handoff || handoffTransitionRequested)
        }
    }

    fun onPrimaryPlaybackStateChanged(playbackState: Int) {
        if (playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED) return
        val overlapStillAudible = secondary?.isPlaying == true &&
            (fading || handoff || handoffTransitionRequested)
        if (overlapStillAudible) {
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
        runCatching { primary.removeAnalyticsListener(audioOutputListener) }
        runCatching { secondaryOwner?.exoPlayer?.release() }
        secondaryOwner = null
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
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

    val isBusy: Boolean get() = fading || isAdvancing

    /** The queued songs start or end elsewhere now, so what was planned for them is wrong. */
    fun onTrimsChanged() {
        planKey = null
        plan = null
        unprime()
    }

    val isAdvancing: Boolean
        get() = handoff || handoffTransitionRequested

    fun skipPastFadeTargetIndex(): Int? {
        if (!fading || handoffTransitionRequested || handoff) return null
        val target = primedIndex.takeIf { isPrimedTargetValid() } ?: return null
        val next = primary.currentTimeline.takeUnless { it.isEmpty }
            ?.getNextWindowIndex(target, primary.repeatMode.takeIf { it != Player.REPEAT_MODE_ONE } ?: Player.REPEAT_MODE_OFF, primary.shuffleModeEnabled)
            ?: return null
        if (next == C.INDEX_UNSET) return null
        stopOverlap(restorePrimaryVolume = true)
        return next
    }

    private fun tick() {
        if (!enabled) return

        if (isSuppressed()) {
            stopOverlap(restorePrimaryVolume = fading || handoff)
            return
        }

        if (!primary.playWhenReady) {
            stopOverlap(restorePrimaryVolume = fading || handoff)
            return
        }

        if (primedIndex != C.INDEX_UNSET && !isPrimedTargetValid()) {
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
        // Everything up to here is song time. A fade lasts as long as set, however fast the song runs through it.
        val speed = primary.playbackParameters.speed
        val fadeSongMs = (durationMs * speed).toLong()
        val shaped = shapedPlan(nextIndex, trackDurationMs, remainingMs, fadeSongMs)
        val startRemainingMs = shaped?.startRemainingMs ?: fadeSongMs
        if (CrossfadeTrigger.shouldPreload(remainingMs, startRemainingMs)) {
            prime(nextIndex, shaped?.incomingStartMs ?: C.TIME_UNSET)
        } else {
            unprime()
        }

        if (primedIndex == nextIndex && canBeginFade(remainingMs, startRemainingMs)) {
            beginFade((remainingMs / speed).toLong(), ((shaped?.fadeMs ?: fadeSongMs) / speed).toLong())
        }
    }

    /**
     * The shaped plan for the current pair, decided the first time it is asked for. A plan whose fade should already
     * have started by the time the data is there is dropped for good, and the fixed crossfade runs instead.
     */
    private fun shapedPlan(nextIndex: Int, trackDurationMs: Long, remainingMs: Long, fadeSongMs: Long): CrossfadePlan? {
        val current = primary.currentMediaItem ?: return null
        val next = runCatching { primary.getMediaItemAt(nextIndex) }.getOrNull() ?: return null
        val key = "${current.mediaId}>${next.mediaId}@$fadeSongMs"
        if (key == planKey) return plan
        val candidate = runCatching { planFor(current, next, trackDurationMs, fadeSongMs) }.getOrNull()
        val decided = candidate?.takeIf { remainingMs > it.startRemainingMs }
        if (candidate == null && remainingMs > fadeSongMs + PLAN_DECISION_LEAD_MS) {
            return null
        }
        planKey = key
        plan = decided
        Log.i(TRACE_TAG, "plan $key -> ${decided?.let { "${it.fadeMs}ms from ${it.startRemainingMs}ms, ${it.reason}" } ?: "fixed"}")
        return decided
    }

    /** New measurements: an undecided pair may now get a shaped fade. */
    fun onAnalysisLoaded() {
        if (plan == null && primedIndex == C.INDEX_UNSET && !fading && !handoff) planKey = null
    }

    private fun prime(nextIndex: Int, startPositionMs: Long) {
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
            // Both players have to pass over the same silence, or the handoff finds them at different places.
            overlap.skipSilenceEnabled = primary.skipSilenceEnabled
            overlap.playbackParameters = primary.playbackParameters
            overlap.setMediaItem(item, startPositionMs)
            overlap.prepare()
            overlap.playWhenReady = false
        }

        if (prepareResult.isSuccess) {
            primedIndex = nextIndex
            primedMediaId = item.mediaId
        } else {
            Log.e(TRACE_TAG, "failed to prepare overlap player", prepareResult.exceptionOrNull())
            stopOverlap(restorePrimaryVolume = false)
        }
    }

    private fun canBeginFade(remainingMs: Long, startRemainingMs: Long): Boolean {
        val overlap = secondary ?: return false
        val canStart = CrossfadeTrigger.canStart(
            remainingMs = remainingMs,
            fadeDurationMs = startRemainingMs,
            overlapReady = overlap.playbackState == Player.STATE_READY,
        )
        return canStart
    }

    private fun beginFade(remainingMs: Long, fadeMs: Long) {
        val overlap = secondary ?: return
        primaryBaseVolume = primary.volume.coerceIn(0f, 1f)
        activeFadeDurationMs = minOf(fadeMs, remainingMs - END_MARGIN_MS).coerceAtLeast(1L)
        fadeStartedAtMs = SystemClock.elapsedRealtime()
        fading = true
        handoffTransitionRequested = false
        announcedMediaId = primedMediaId
        overlap.volume = 0f
        overlap.playWhenReady = true
        announceTarget(overlap)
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
                speed = overlap.playbackParameters.speed,
            ),
        )
    }

    private fun updateFade() {
        if (!isPrimedTargetValid()) {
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

        if (!announcedWhilePlaying && overlap.isPlaying) announceTarget(overlap)

        val elapsedMs = (SystemClock.elapsedRealtime() - fadeStartedAtMs).coerceAtLeast(0L)
        val fraction = CrossfadeTrigger.progress(elapsedMs, activeFadeDurationMs)
        primary.volume = (primaryBaseVolume * fadeOutVolume(fraction)).coerceIn(0f, 1f)
        overlap.volume = (primaryBaseVolume * fadeInVolume(fraction)).coerceIn(0f, 1f)

        if (fraction >= 1f && !handoffTransitionRequested) {
            val targetIndex = primedIndex
            if (targetIndex == C.INDEX_UNSET || targetIndex >= primary.mediaItemCount) {
                stopOverlap(restorePrimaryVolume = true)
                return
            }
            handoffTransitionRequested = true
            primary.volume = 0f
            overlap.volume = primaryBaseVolume
            seekPrimaryForHandoff(
                targetIndex,
                overlap.currentPosition.coerceAtLeast(0L) + seekLeadSongMs(),
            )
        }
    }

    /** How far the song moves on while the primary is still busy seeking. */
    private fun seekLeadSongMs(): Long = (cachedSeekLeadMs * primary.playbackParameters.speed).toLong()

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
        seekPrimaryForHandoff(
            targetIndex,
            overlap.currentPosition.coerceAtLeast(0L) + seekLeadSongMs(),
        )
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
        handoffSeekBiasMs = seekLeadSongMs()
        handoffSeekIssuedAtMs = 0L
        handoffPrimaryOutputStarted = !handoffTransitionRequested
        if (!handoffTransitionRequested) {
            handoffOutputEpochMs = 0L
            handoffSeekTargetMs = C.TIME_UNSET
        }
        lastHandoffPrimaryPositionMs = C.TIME_UNSET
        primary.volume = 0f
        overlap.volume = primaryBaseVolume
        updateHandoff()
    }

    private fun updateHandoff() {
        val overlap = secondary ?: run {
            stopOverlap(restorePrimaryVolume = true)
            return
        }
        val nowMs = SystemClock.elapsedRealtime()
        if (overlap.playbackState == Player.STATE_IDLE || overlap.playbackState == Player.STATE_ENDED) {
            stopOverlap(restorePrimaryVolume = true)
            return
        }

        val primaryPositionMs = primary.currentPosition.coerceAtLeast(0L)
        val secondaryPositionMs = overlap.currentPosition.coerceAtLeast(0L)
        val driftMs = primaryPositionMs - secondaryPositionMs
        val alignmentDriftMs = driftMs
        val primaryReady = primary.playbackState == Player.STATE_READY
        val primaryPlaying = primary.isPlaying
        val positionDeltaMs = if (lastHandoffPrimaryPositionMs == C.TIME_UNSET) {
            C.TIME_UNSET
        } else {
            primaryPositionMs - lastHandoffPrimaryPositionMs
        }
        val primaryAdvanced = positionDeltaMs != C.TIME_UNSET && positionDeltaMs > 0L
        handoffPrimaryAdvanceTicks = if (primaryReady && primaryPlaying && primaryAdvanced) {
            handoffPrimaryAdvanceTicks + 1
        } else {
            0
        }
        lastHandoffPrimaryPositionMs = primaryPositionMs
        val playedSinceSeekMs = if (handoffSeekTargetMs == C.TIME_UNSET) {
            HANDOFF_SETTLE_MEDIA_MS
        } else {
            primaryPositionMs - handoffSeekTargetMs
        }
        handoffStableTicks = if (
            primaryReady && primaryPlaying && abs(alignmentDriftMs) <= CrossfadeHandoffPolicy.RAMP_START_DRIFT_MS
        ) {
            handoffStableTicks + 1
        } else {
            0
        }
        val clockSettled = playedSinceSeekMs >= HANDOFF_SETTLE_MEDIA_MS
        val primaryAdvancing = handoffPrimaryAdvanceTicks >= PRIMARY_ADVANCE_TICKS_REQUIRED &&
            (hasPrimaryOutputStarted() && clockSettled || nowMs - handoffSeekAtMs >= PRIMARY_OUTPUT_WAIT_MS)
        val timedOut = nowMs - handoffStartedAtMs >= HANDOFF_TIMEOUT_MS

        if (handoffRampMode == CrossfadeHandoffRampMode.NONE) {
            when (
                CrossfadeHandoffPolicy.nextAction(
                    primaryReady = primaryReady,
                    primaryPlaying = primaryPlaying,
                    primaryAdvancing = primaryAdvancing,
                    driftMs = alignmentDriftMs,
                    stableTicks = handoffStableTicks,
                    seekAttempts = handoffSeekAttempts,
                    millisSinceLastSeek = (nowMs - handoffSeekAtMs).coerceAtLeast(0L),
                    timedOut = timedOut,
                )
            ) {
                CrossfadeHandoffAction.WAIT -> {
                    primary.volume = 0f
                    overlap.volume = primaryBaseVolume
                    return
                }

                CrossfadeHandoffAction.RETRY_EXACT_SEEK -> {
                    // so this retry puts the primary's first sample exactly where the overlap's audio is.
                    handoffSeekBiasMs = (handoffSeekBiasMs - driftMs)
                        .coerceIn(-MAX_HANDOFF_SEEK_BIAS_MS, MAX_HANDOFF_SEEK_BIAS_MS)
                    val targetMs = (secondaryPositionMs + handoffSeekBiasMs).coerceAtLeast(0L)
                    seekPrimaryForHandoff(primary.currentMediaItemIndex, targetMs)
                    handoffSeekAtMs = nowMs
                    handoffSeekAttempts += 1
                    handoffStableTicks = 0
                    handoffPrimaryAdvanceTicks = 0
                    lastHandoffPrimaryPositionMs = C.TIME_UNSET
                    primary.volume = 0f
                    overlap.volume = primaryBaseVolume
                    return
                }

                CrossfadeHandoffAction.START_RAMP -> startHandoffRamp(
                    mode = CrossfadeHandoffRampMode.NORMAL,
                    nowMs = nowMs,
                )

                CrossfadeHandoffAction.START_SAFE_RAMP -> startHandoffRamp(
                    mode = CrossfadeHandoffRampMode.SAFE,
                    nowMs = nowMs,
                )
            }
        }

        if (!primaryReady || !primaryPlaying || !primaryAdvancing) {
            handoffRampMode = CrossfadeHandoffRampMode.NONE
            handoffRampStartedAtMs = 0L
            handoffStableTicks = 0
            primary.volume = 0f
            overlap.volume = primaryBaseVolume
            return
        }
        updateHandoffRamp(overlap, nowMs)
    }

    private fun startHandoffRamp(
        mode: CrossfadeHandoffRampMode,
        nowMs: Long,
    ) {
        handoffRampMode = mode
        handoffRampStartedAtMs = nowMs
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
        handoffPrimaryOutputStarted = false
        handoffOutputEpochMs = 0L
        handoffSeekBiasMs = 0L
        lastHandoffPrimaryPositionMs = C.TIME_UNSET
        primedIndex = C.INDEX_UNSET
        primedMediaId = null
        if (announcedMediaId != null) {
            announcedMediaId = null
            announcedWhilePlaying = false
            onTargetChanged(null)
        }
        scheduleSecondaryCleanup()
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
        handoffSeekTargetMs = positionMs
        handoffSeekIssuedAtMs = SystemClock.elapsedRealtime()
        // The policy may only judge the new position once it can have landed.
        handoffSeekAtMs = handoffSeekIssuedAtMs
        handoffPrimaryOutputStarted = false
        lastHandoffPrimaryPositionMs = C.TIME_UNSET
        handoffOutputEpochMs = SystemClock.elapsedRealtime()
        primary.setSeekParameters(SeekParameters.EXACT)
        primary.seekTo(index, positionMs)
    }

    private fun hasPrimaryOutputStarted(): Boolean {
        if (handoffPrimaryOutputStarted) return true
        if (primaryOutputStartedAtMs < handoffOutputEpochMs) return false
        handoffPrimaryOutputStarted = true
        return true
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
        handoffPrimaryOutputStarted = false
        handoffOutputEpochMs = 0L
        lastHandoffPrimaryPositionMs = C.TIME_UNSET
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

    private companion object {
        const val DEFAULT_DURATION_MS = 6_000L
        const val PLAN_DECISION_LEAD_MS = 25_000L
        const val MIN_DURATION_MS = 500L
        const val MAX_DURATION_MS = 20_000L
        const val IDLE_TICK_MS = 100L
        const val FADE_TICK_MS = 32L

        /** The handoff has to come before the outgoing song's own end, where the primary would move on by itself. */
        const val END_MARGIN_MS = 150L
        const val HANDOFF_TICK_MS = 8L
        const val HANDOFF_RAMP_MS = 140L
        const val HANDOFF_SAFE_RAMP_MS = 220L
        const val PRIMARY_OUTPUT_WAIT_MS = 1_500L
        const val MAX_HANDOFF_SEEK_BIAS_MS = 500L
        const val HANDOFF_SETTLE_MEDIA_MS = 300L
        const val SECONDARY_RELEASE_GRACE_MS = 160L
        const val HANDOFF_TIMEOUT_MS = 5_000L
        const val PRIMARY_ADVANCE_TICKS_REQUIRED = 2
        const val INTERNAL_SEEK_TOLERANCE_MS = 250L
        const val TRACE_TAG = "InamiCrossfade"
    }
}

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
        // second, larger threshold here can permanently deadlock a paused preload.
        return true
    }

    fun progress(elapsedMs: Long, fadeDurationMs: Long): Float =
        (elapsedMs.coerceAtLeast(0L).toFloat() / fadeDurationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
}

private fun playoutStartElapsedMs(nowElapsedMs: Long, playoutStartSystemTimeMs: Long): Long =
    (nowElapsedMs - (System.currentTimeMillis() - playoutStartSystemTimeMs)).coerceAtMost(nowElapsedMs)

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
    private const val MAX_SEEK_ATTEMPTS = 4

    /**
     * When the outgoing song ends while the handoff seek is on its way, the player reports the same song a second time,
     * as a repeat. Taking that for a new song would silence the overlap before the primary can be heard.
     */
    fun isEchoOfHandoff(handoff: Boolean, toTarget: Boolean, reason: Int): Boolean =
        handoff && toTarget && reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT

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

internal fun fadeOutVolume(fraction: Float): Float = 1f - smoothstep(fraction)

internal fun fadeInVolume(fraction: Float): Float = smoothstep(fraction)

private fun smoothstep(fraction: Float): Float = fraction.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

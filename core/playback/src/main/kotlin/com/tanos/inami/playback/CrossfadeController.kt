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
    private val secondaryFactory: () -> ExoPlayer,
    private val onTargetChanged: (String?) -> Unit = {},
    /** When true the crossfade must stand down (e.g. sleep timer armed for end of track). */
    private val isSuppressed: () -> Boolean = { false },
) {
    @Volatile private var enabled = false
    @Volatile private var durationMs = DEFAULT_DURATION_MS
    @Volatile private var curve = CrossfadeCurve.EQUAL_POWER
    @Volatile private var customCurveStrength = 1.5f

    private var tickerJob: Job? = null
    private var secondary: ExoPlayer? = null
    private var primedIndex = C.INDEX_UNSET
    private var primedMediaId: String? = null

    private var fading = false
    private var announcedMediaId: String? = null
    private var handoffTransitionRequested = false
    private var fadeStartedAtMs = 0L
    private var activeFadeDurationMs = 0L
    private var primaryBaseVolume = 1f

    private var handoff = false
    private var handoffStartedAtMs = 0L
    private var handoffSeekAtMs = 0L
    private var handoffSeekAttempts = 0
    private var handoffRampStartedAtMs = 0L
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

    fun onPrimaryPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
            stopOverlap(restorePrimaryVolume = true)
        }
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
        runCatching { secondary?.release() }
        secondary = null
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
                delay(if (fading || handoff) ACTIVE_TICK_MS else IDLE_TICK_MS)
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
        onTargetChanged(announcedMediaId)
        overlap.volume = 0f
        overlap.playWhenReady = true
        trace("fade started durationMs=$activeFadeDurationMs target=$primedMediaId")
        updateFade()
    }

    private fun updateFade() {
        val overlap = secondary ?: run {
            stopOverlap(restorePrimaryVolume = true)
            return
        }
        if (overlap.playbackState == Player.STATE_IDLE || overlap.playbackState == Player.STATE_ENDED) {
            stopOverlap(restorePrimaryVolume = true)
            return
        }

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
            primary.setSeekParameters(SeekParameters.EXACT)
            primary.seekTo(targetIndex, overlap.currentPosition.coerceAtLeast(0L))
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
        primary.setSeekParameters(SeekParameters.EXACT)
        primary.seekTo(targetIndex, overlap.currentPosition.coerceAtLeast(0L))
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
        if (overlap.playbackState == Player.STATE_IDLE ||
            overlap.playbackState == Player.STATE_ENDED ||
            nowMs - handoffStartedAtMs >= HANDOFF_TIMEOUT_MS
        ) {
            completeHandoff()
            return
        }

        val secondaryPositionMs = overlap.currentPosition.coerceAtLeast(0L)
        val driftMs = primary.currentPosition - secondaryPositionMs
        if (handoffRampStartedAtMs == 0L) {
            when (
                CrossfadeHandoffPolicy.nextAction(
                    primaryReady = primary.playbackState == Player.STATE_READY,
                    primaryPlaying = primary.isPlaying,
                    driftMs = driftMs,
                    seekAttempts = handoffSeekAttempts,
                    millisSinceLastSeek = (nowMs - handoffSeekAtMs).coerceAtLeast(0L),
                )
            ) {
                CrossfadeHandoffAction.WAIT -> {
                    primary.volume = 0f
                    overlap.volume = primaryBaseVolume
                    return
                }

                CrossfadeHandoffAction.RETRY_EXACT_SEEK -> {
                    primary.setSeekParameters(SeekParameters.EXACT)
                    primary.seekTo(secondaryPositionMs)
                    handoffSeekAtMs = nowMs
                    handoffSeekAttempts += 1
                    handoffRampStartedAtMs = 0L
                    primary.volume = 0f
                    overlap.volume = primaryBaseVolume
                    trace("handoff exact-seek retry=$handoffSeekAttempts positionMs=$secondaryPositionMs")
                    return
                }

                CrossfadeHandoffAction.FALLBACK -> {
                    trace("handoff sync unavailable; completing without another seek driftMs=$driftMs")
                    completeHandoff()
                    return
                }

                CrossfadeHandoffAction.START_RAMP -> Unit
            }
        }

        if (handoffRampStartedAtMs == 0L) handoffRampStartedAtMs = nowMs
        val fraction =
            ((nowMs - handoffRampStartedAtMs).toFloat() / HANDOFF_RAMP_MS).coerceIn(0f, 1f)
        primary.volume = (primaryBaseVolume * fraction).coerceIn(0f, 1f)
        overlap.volume = (primaryBaseVolume * (1f - fraction)).coerceIn(0f, 1f)
        if (fraction >= 1f) completeHandoff()
    }

    private fun completeHandoff() {
        stopOverlap(restorePrimaryVolume = true)
    }

    private fun unprime() {
        if (!fading && !handoff && primedIndex != C.INDEX_UNSET) {
            stopOverlap(restorePrimaryVolume = false)
        }
    }

    private fun stopOverlap(restorePrimaryVolume: Boolean) {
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
        primedIndex = C.INDEX_UNSET
        primedMediaId = null

        if (announcedMediaId != null) {
            announcedMediaId = null
            onTargetChanged(null)
        }

        if (restoreSeekParameters) primary.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        if (restorePrimaryVolume && wasActive) primary.volume = primaryBaseVolume
    }

    private fun ensureSecondary(): ExoPlayer =
        secondary ?: secondaryFactory().also { secondary = it }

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
        const val ACTIVE_TICK_MS = 40L
        const val HANDOFF_RAMP_MS = ACTIVE_TICK_MS
        const val HANDOFF_TIMEOUT_MS = 5_000L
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

internal enum class CrossfadeHandoffAction {
    WAIT,
    RETRY_EXACT_SEEK,
    START_RAMP,
    FALLBACK,
}

internal object CrossfadeHandoffPolicy {
    private const val RAMP_START_DRIFT_MS = 40L
    private const val RETRY_SETTLE_MS = 350L
    private const val MAX_SEEK_ATTEMPTS = 2

    fun nextAction(
        primaryReady: Boolean,
        primaryPlaying: Boolean,
        driftMs: Long,
        seekAttempts: Int,
        millisSinceLastSeek: Long,
    ): CrossfadeHandoffAction {
        if (!primaryReady || !primaryPlaying) return CrossfadeHandoffAction.WAIT
        if (abs(driftMs) <= RAMP_START_DRIFT_MS) return CrossfadeHandoffAction.START_RAMP
        if (seekAttempts >= MAX_SEEK_ATTEMPTS) return CrossfadeHandoffAction.FALLBACK
        if (millisSinceLastSeek < RETRY_SETTLE_MS) return CrossfadeHandoffAction.WAIT
        return CrossfadeHandoffAction.RETRY_EXACT_SEEK
    }
}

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

package com.tanos.inami.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.tanos.inami.playback.queue.MediaItemMapper
import com.tanos.inami.playback.queue.copyQueueAround
import com.tanos.inami.playback.queue.items
import com.tanos.inami.playback.queue.queueDifference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Fades from one song to the next on two players. The next song starts on the spare player, which has the whole queue,
 * and simply stays there: once the fade is over the two players change places, so nothing audible is seeked, lined up
 * or handed over.
 */
@UnstableApi
internal class CrossfadeController(
    private val deck: PlayerDeck,
    private val scope: CoroutineScope,
    /** The song is queued on the player that will fade it in, and its loudness can be set before the first sample. */
    private val onIncomingQueued: (InamiPlayer, MediaItem) -> Unit = { _, _ -> },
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
    private class Target(var index: Int, val uid: Any, val mediaId: String) {
        /** The spare player has the queue and loads the song. */
        var prepared = false
    }

    private val player = deck.player
    private val window = Timeline.Window()

    private var enabled = false
    private var durationMs = DEFAULT_DURATION_MS

    private var tickerJob: Job? = null
    private var loading: Job? = null
    private var settling: Job? = null

    private var target: Target? = null
    private var queueVersion = 0
    private var queueStale = false

    /** The songs in the spare player were made with trims that no longer apply. */
    private var spareOutdated = false

    private var planKey: String? = null
    private var plan: CrossfadePlan? = null

    private var fading = false
    private var fadeStartedAtMs = 0L
    private var activeFadeDurationMs = 0L
    private var announcedMediaId: String? = null
    private var announcedWhilePlaying = false

    val isBusy: Boolean get() = fading

    fun configure(enabled: Boolean, durationMs: Int) {
        this.enabled = enabled
        this.durationMs = durationMs.toLong().coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)
        if (enabled) {
            startTicker()
        } else {
            standDown()
        }
    }

    fun release() = standDown()

    private fun standDown() {
        tickerJob?.cancel()
        tickerJob = null
        stopOverlap()
        settleNow()
        deck.releaseSpare()
    }

    /** A song that is fading in keeps pace with the one it replaces. */
    fun onPlaybackParametersChanged(parameters: PlaybackParameters) {
        if (target == null) return
        val incoming = deck.spare?.exoPlayer ?: return
        if (incoming.playbackParameters == parameters) return
        incoming.playbackParameters = parameters
        if (fading) announceTarget(incoming)
    }

    fun onQueueChanged() {
        queueVersion++
        if (target != null) queueStale = true
    }

    fun onTransition(mediaItem: MediaItem?, reason: Int) {
        settleNow()
        val wanted = target ?: return
        if (fading && reason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && mediaItem?.mediaId == wanted.mediaId) {
            // The outgoing song ended a moment too early. The next one is already playing on the other player.
            player.fade = 0f
            deck.spare?.exoPlayer?.volume = player.volume
            promoteSoon()
        } else {
            stopOverlap()
        }
    }

    fun onPositionDiscontinuity(reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) stopOverlap()
    }

    fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
            Player.STATE_ENDED -> if (fading) promoteSoon() else stopOverlap()
            Player.STATE_IDLE -> stopOverlap()
        }
    }

    fun onPlayWhenReadyChanged(playWhenReady: Boolean) {
        if (playWhenReady) {
            settleNow()
        } else if (fading) {
            deck.spare?.exoPlayer?.playWhenReady = false
            promoteSoon()
        }
    }

    /** The queued songs start or end elsewhere now, so what was planned for them is wrong. */
    fun onTrimsChanged() {
        planKey = null
        plan = null
        spareOutdated = true
        if (!fading) stopOverlap()
    }

    /** New measurements: an undecided pair may now get a shaped fade. */
    fun onAnalysisLoaded() {
        if (plan == null && target == null) planKey = null
    }

    fun skipPastFadeTargetIndex(): Int? {
        if (!fading) return null
        val index = targetIndex().takeIf { it != C.INDEX_UNSET } ?: return null
        val repeatMode = player.repeatMode.takeIf { it != Player.REPEAT_MODE_ONE } ?: Player.REPEAT_MODE_OFF
        val next = player.currentTimeline.getNextWindowIndex(index, repeatMode, player.shuffleModeEnabled)
        if (next == C.INDEX_UNSET) return null
        stopOverlap()
        return next
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                try {
                    tick()
                } catch (error: Exception) {
                    Log.e(TRACE_TAG, "ticker failed", error)
                }
                delay(if (fading) FADE_TICK_MS else IDLE_TICK_MS)
            }
        }
    }

    private fun tick() {
        if (!enabled) return
        if (isSuppressed()) return stopOverlap()
        if (!player.playWhenReady) return if (fading) promote() else stopOverlap()
        val wanted = target
        if (wanted != null && targetIndex() == C.INDEX_UNSET) return stopOverlap()
        if (wanted?.prepared == true && queueStale) copyQueueToIncoming()
        if (fading) return updateFade()

        if (!player.isPlaying || player.repeatMode == Player.REPEAT_MODE_ONE) return stopOverlap()
        val nextIndex = player.nextMediaItemIndex
        val trackDurationMs = player.duration
        if (nextIndex == C.INDEX_UNSET || trackDurationMs == C.TIME_UNSET || trackDurationMs <= 0L) return stopOverlap()

        val remainingMs = (trackDurationMs - player.currentPosition).coerceAtLeast(0L)
        // Everything up to here is song time. A fade lasts as long as set, however fast the song runs through it.
        val speed = player.playbackParameters.speed
        val fadeSongMs = (durationMs * speed).toLong()
        val shaped = shapedPlan(nextIndex, trackDurationMs, remainingMs, fadeSongMs)
        val startRemainingMs = shaped?.startRemainingMs ?: fadeSongMs
        if (!CrossfadeTrigger.shouldPreload(remainingMs, startRemainingMs)) return stopOverlap()
        if (wanted == null) return prime(nextIndex, shaped?.incomingStartMs ?: C.TIME_UNSET)
        // Primed again on the next tick, once the player has really stopped.
        if (targetIndex() != nextIndex) return stopOverlap()

        val ready = wanted.prepared && deck.spare?.exoPlayer?.playbackState == Player.STATE_READY
        if (CrossfadeTrigger.canStart(remainingMs, startRemainingMs, ready)) {
            beginFade((remainingMs / speed).toLong(), ((shaped?.fadeMs ?: fadeSongMs) / speed).toLong())
        }
    }

    /**
     * The shaped plan for the current pair, decided the first time it is asked for. A plan whose fade should already
     * have started by the time the data is there is dropped for good, and the fixed crossfade runs instead.
     */
    private fun shapedPlan(nextIndex: Int, trackDurationMs: Long, remainingMs: Long, fadeSongMs: Long): CrossfadePlan? {
        val current = player.currentMediaItem ?: return null
        val next = runCatching { player.getMediaItemAt(nextIndex) }.getOrNull() ?: return null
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

    private fun prime(nextIndex: Int, startPositionMs: Long) {
        val item = player.getMediaItemAt(nextIndex)
        if (!SmartShuffleFallbackPolicy.canCrossfadeInto(MediaItemMapper.isPendingStream(item))) return
        settleNow()
        val incoming = runCatching { deck.requireSpare() }
            .onFailure { Log.e(TRACE_TAG, "failed to create the second player", it) }
            .getOrNull() ?: return
        val wanted = Target(nextIndex, player.currentTimeline.getWindow(nextIndex, window).uid, item.mediaId)
        target = wanted
        queueStale = false
        loading = scope.launch {
            try {
                val spare = incoming.exoPlayer
                fillQueue(spare)
                val index = targetIndex()
                if (index == C.INDEX_UNSET) {
                    target = null
                    return@launch
                }
                queueStale = false
                copyModes(spare)
                spare.volume = 0f
                spare.playWhenReady = false
                // Both have to skip the same silence, or the song would run differently from the one before.
                spare.skipSilenceEnabled = deck.active.exoPlayer.skipSilenceEnabled
                spare.playbackParameters = player.playbackParameters
                if (startPositionMs == C.TIME_UNSET) spare.seekToDefaultPosition(index) else spare.seekTo(index, startPositionMs)
                onIncomingQueued(incoming, spare.getMediaItemAt(index))
                spare.prepare()
                wanted.prepared = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TRACE_TAG, "failed to prepare the next song", error)
                spareOutdated = true
                target = null
            }
        }
    }

    /**
     * Gives the stopped spare player the queue. It keeps what it had from its last turn, so usually there is little to
     * do; a long queue goes in piece by piece, because making its sources all at once would drop frames.
     */
    private suspend fun fillQueue(spare: ExoPlayer) {
        if (spareOutdated) {
            spare.clearMediaItems()
            spareOutdated = false
        }
        var version: Int
        do {
            version = queueVersion
            val difference = queueDifference(player.items(), spare.items())
            if (difference.removed > 0) {
                spare.removeMediaItems(difference.start, difference.start + difference.removed)
            }
            var at = difference.start
            for (songs in difference.added.chunked(FILL_CHUNK)) {
                if (at > difference.start) delay(FILL_PAUSE_MS)
                if (version != queueVersion) break
                spare.addMediaItems(at, songs)
                at += songs.size
            }
        } while (version != queueVersion)
    }

    private fun copyQueueToIncoming() {
        val index = targetIndex()
        val incoming = deck.spare?.exoPlayer ?: return
        if (index == C.INDEX_UNSET) return
        queueStale = false
        copyQueueAround(player, index, incoming)
        copyModes(incoming)
    }

    private fun copyModes(incoming: ExoPlayer) {
        if (incoming.shuffleOrder !== player.shuffleOrder) incoming.setShuffleOrder(player.shuffleOrder)
        incoming.shuffleModeEnabled = player.shuffleModeEnabled
        incoming.repeatMode = player.repeatMode
    }

    /** Where the song that fades in is in the queue now; songs may have been added before it. */
    private fun targetIndex(): Int {
        val wanted = target ?: return C.INDEX_UNSET
        val timeline = player.currentTimeline
        if (wanted.index < timeline.windowCount &&
            timeline.getWindow(wanted.index, window).mediaItem.mediaId == wanted.mediaId
        ) {
            return wanted.index
        }
        val moved = (0 until timeline.windowCount).firstOrNull { timeline.getWindow(it, window).uid == wanted.uid }
            ?: return C.INDEX_UNSET
        wanted.index = moved
        return moved
    }

    private fun beginFade(remainingMs: Long, fadeMs: Long) {
        val incoming = deck.spare?.exoPlayer ?: return
        activeFadeDurationMs = minOf(fadeMs, remainingMs - END_MARGIN_MS).coerceAtLeast(1L)
        fadeStartedAtMs = SystemClock.elapsedRealtime()
        fading = true
        announcedMediaId = target?.mediaId
        incoming.volume = 0f
        incoming.playWhenReady = true
        announceTarget(incoming)
        updateFade()
    }

    private fun announceTarget(incoming: ExoPlayer) {
        val mediaId = announcedMediaId ?: return
        announcedWhilePlaying = incoming.isPlaying
        onTargetChanged(
            CrossfadeTarget(
                mediaId = mediaId,
                positionMs = incoming.currentPosition.coerceAtLeast(0L),
                sampledAtElapsedRealtimeMs = SystemClock.elapsedRealtime(),
                durationMs = incoming.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L,
                speed = incoming.playbackParameters.speed,
            ),
        )
    }

    private fun withdrawTarget() {
        if (announcedMediaId == null) return
        announcedMediaId = null
        announcedWhilePlaying = false
        onTargetChanged(null)
    }

    private fun fadeFraction(): Float =
        CrossfadeTrigger.progress(SystemClock.elapsedRealtime() - fadeStartedAtMs, activeFadeDurationMs)

    private fun updateFade() {
        val incoming = deck.spare?.exoPlayer ?: return stopOverlap()
        if (incoming.playbackState == Player.STATE_IDLE || incoming.playbackState == Player.STATE_ENDED) return stopOverlap()
        // A call silences the outgoing song only, since the other player has no audio focus yet.
        if (player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) return stopOverlap()
        if (!announcedWhilePlaying && incoming.isPlaying) announceTarget(incoming)

        val fraction = fadeFraction()
        player.fade = fadeOutVolume(fraction)
        incoming.volume = player.volume * fadeInVolume(fraction)
        if (fraction >= 1f) promote()
    }

    /** Players must not change places in the middle of telling their listeners something. */
    private fun promoteSoon() {
        scope.launch(Dispatchers.Main) { if (fading) promote() }
    }

    /** The song that faded in stays on its player, which becomes the player. */
    private fun promote() {
        val incoming = deck.spare?.exoPlayer
        if (incoming == null || targetIndex() == C.INDEX_UNSET ||
            incoming.playbackState == Player.STATE_IDLE || incoming.playbackState == Player.STATE_ENDED
        ) {
            return stopOverlap()
        }
        if (queueStale) copyQueueToIncoming() else copyModes(incoming)
        val outgoing = deck.active.exoPlayer
        val playing = player.playWhenReady
        val reached = fadeInVolume(fadeFraction())
        incoming.playWhenReady = playing
        fading = false
        target = null
        deck.promoteSpare()
        // Paused halfway, both are still sounding out, and a change of volume would be heard.
        player.fade = if (playing) 1f else reached
        if (playing) outgoing.volume = 0f
        Log.i(TRACE_TAG, "player ${deck.active.role.label} took over at ${player.currentPosition}ms, playing=$playing")
        settling = scope.launch {
            // The app hears of the new song a moment later; until then the announcement keeps it on screen.
            delay(ANNOUNCEMENT_GRACE_MS)
            withdrawTarget()
            delay(SOUND_OUT_MS)
            settling = null
            settle()
        }
    }

    private fun settleNow() {
        val running = settling ?: return
        settling = null
        running.cancel()
        withdrawTarget()
        settle()
    }

    private fun settle() {
        stopSpare()
        player.fade = 1f
    }

    /** Keeps the queue: the next fade needs nearly the same one. */
    private fun stopSpare() {
        val spare = deck.spare?.exoPlayer ?: return
        spare.volume = 0f
        spare.playWhenReady = false
        spare.stop()
    }

    private fun stopOverlap() {
        if (target == null && !fading) return
        loading?.cancel()
        loading = null
        target = null
        fading = false
        queueStale = false
        stopSpare()
        player.fade = 1f
        withdrawTarget()
    }

    private companion object {
        const val DEFAULT_DURATION_MS = 6_000L
        const val PLAN_DECISION_LEAD_MS = 25_000L
        const val MIN_DURATION_MS = 500L
        const val MAX_DURATION_MS = 20_000L
        const val IDLE_TICK_MS = 100L
        const val FADE_TICK_MS = 32L

        /** The players change places before the outgoing song's own end, where it would move on by itself. */
        const val END_MARGIN_MS = 150L
        const val ANNOUNCEMENT_GRACE_MS = 80L

        /** Longer than the fade a pause gets. */
        const val SOUND_OUT_MS = 250L
        const val FILL_CHUNK = 200
        const val FILL_PAUSE_MS = 10L
        const val TRACE_TAG = "InamiCrossfade"
    }
}

internal object CrossfadeTrigger {
    private const val PRELOAD_LEAD_MS = 5_000L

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

internal fun fadeOutVolume(fraction: Float): Float = 1f - smoothstep(fraction)

internal fun fadeInVolume(fraction: Float): Float = smoothstep(fraction)

private fun smoothstep(fraction: Float): Float = fraction.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

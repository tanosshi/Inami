package com.tanos.inami.playback

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import java.util.concurrent.atomic.AtomicInteger

internal const val GAPLESS_PLAYBACK_TAG = "InamiGapless"

@UnstableApi
internal class GaplessPlaybackLogger(
    private val playerLabel: String,
) : AnalyticsListener {

    private val playerId = NEXT_PLAYER_ID.incrementAndGet()
    private var boundarySequence = 0
    private var boundary: Boundary? = null
    private var audioTrackGeneration = 0
    private var audioTrackActive = false
    private var activeDecoder: String? = null
    private var activeFormat: Format? = null

    override fun onMediaItemTransition(
        eventTime: AnalyticsListener.EventTime,
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        val current = Boundary(
            sequence = ++boundarySequence,
            callbackNs = nowNs,
            realtimeMs = eventTime.realtimeMs,
            seamBoundary = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT,
        )
        boundary = current
        Log.i(
            GAPLESS_PLAYBACK_TAG,
            eventTime.message(
                event = "boundary",
                nowNs = nowNs,
                details = "sequence=${current.sequence} reason=${transitionReasonName(reason)} " +
                    "mediaId=${mediaItem?.mediaId.orEmpty()} bufferedMs=${eventTime.totalBufferedDurationMs} " +
                    "audioTrackGeneration=$audioTrackGeneration audioTrackActive=$audioTrackActive " +
                    "decoder=${activeDecoder.orEmpty()} format=${activeFormat.describe()}",
            ),
        )
    }

    override fun onPositionDiscontinuity(
        eventTime: AnalyticsListener.EventTime,
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        Log.i(
            GAPLESS_PLAYBACK_TAG,
            eventTime.message(
                event = "positionDiscontinuity",
                nowNs = nowNs,
                details = "reason=$reason oldIndex=${oldPosition.mediaItemIndex} " +
                    "oldPositionMs=${oldPosition.positionMs} newIndex=${newPosition.mediaItemIndex} " +
                    "newPositionMs=${newPosition.positionMs}",
            ),
        )
    }

    override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        Log.i(
            GAPLESS_PLAYBACK_TAG,
            eventTime.message("playbackState", nowNs, "state=${playbackStateName(state)}"),
        )
    }

    override fun onPlayWhenReadyChanged(
        eventTime: AnalyticsListener.EventTime,
        playWhenReady: Boolean,
        reason: Int,
    ) {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        Log.i(
            GAPLESS_PLAYBACK_TAG,
            eventTime.message(
                "playWhenReady",
                nowNs,
                "value=$playWhenReady reason=$reason",
            ),
        )
    }

    override fun onAudioInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
    ) {
        activeFormat = format
        val nowNs = SystemClock.elapsedRealtimeNanos()
        Log.i(
            GAPLESS_PLAYBACK_TAG,
            eventTime.message(
                event = "audioFormat",
                nowNs = nowNs,
                details = "format=${format.describe()} reuseResult=${decoderReuseEvaluation?.result} " +
                    "discardReasons=${decoderReuseEvaluation?.discardReasons}",
            ),
        )
    }

    override fun onAudioDecoderInitialized(
        eventTime: AnalyticsListener.EventTime,
        decoderName: String,
        initializedTimestampMs: Long,
        initializationDurationMs: Long,
    ) {
        activeDecoder = decoderName
        val nowNs = SystemClock.elapsedRealtimeNanos()
        Log.i(
            GAPLESS_PLAYBACK_TAG,
            eventTime.message(
                event = "decoderInitialized",
                nowNs = nowNs,
                details = "decoder=$decoderName initializedAtMs=$initializedTimestampMs " +
                    "durationMs=$initializationDurationMs seamRisk=${isNearBoundary(nowNs)}",
            ),
        )
    }

    override fun onAudioDecoderReleased(
        eventTime: AnalyticsListener.EventTime,
        decoderName: String,
    ) {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        Log.i(
            GAPLESS_PLAYBACK_TAG,
            eventTime.message(
                event = "decoderReleased",
                nowNs = nowNs,
                details = "decoder=$decoderName seamRisk=${isNearBoundary(nowNs)}",
            ),
        )
        if (activeDecoder == decoderName) activeDecoder = null
    }

    override fun onAudioTrackInitialized(
        eventTime: AnalyticsListener.EventTime,
        audioTrackConfig: AudioSink.AudioTrackConfig,
    ) {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        audioTrackGeneration++
        audioTrackActive = true
        Log.i(
            GAPLESS_PLAYBACK_TAG,
            eventTime.message(
                event = "audioTrackInitialized",
                nowNs = nowNs,
                details = "generation=$audioTrackGeneration ${audioTrackConfig.describe()} " +
                    "seamRisk=${isNearBoundary(nowNs)}",
            ),
        )
    }

    override fun onAudioTrackReleased(
        eventTime: AnalyticsListener.EventTime,
        audioTrackConfig: AudioSink.AudioTrackConfig,
    ) {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        audioTrackActive = false
        Log.i(
            GAPLESS_PLAYBACK_TAG,
            eventTime.message(
                event = "audioTrackReleased",
                nowNs = nowNs,
                details = "generation=$audioTrackGeneration ${audioTrackConfig.describe()} " +
                    "seamRisk=${isNearBoundary(nowNs)}",
            ),
        )
    }

    override fun onAudioPositionAdvancing(
        eventTime: AnalyticsListener.EventTime,
        playoutStartSystemTimeMs: Long,
    ) {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        val playoutAfterBoundaryMs = boundary?.let { playoutStartSystemTimeMs - it.realtimeMs }
        Log.i(
            GAPLESS_PLAYBACK_TAG,
            eventTime.message(
                event = "audioPositionAdvancing",
                nowNs = nowNs,
                details = "playoutStartSystemTimeMs=$playoutStartSystemTimeMs " +
                    "playoutAfterBoundaryMs=$playoutAfterBoundaryMs",
            ),
        )
    }

    override fun onAudioUnderrun(
        eventTime: AnalyticsListener.EventTime,
        bufferSize: Int,
        bufferSizeMs: Long,
        elapsedSinceLastFeedMs: Long,
    ) {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        Log.w(
            GAPLESS_PLAYBACK_TAG,
            eventTime.message(
                event = "audioUnderrun",
                nowNs = nowNs,
                details = "bufferBytes=$bufferSize bufferMs=$bufferSizeMs " +
                    "elapsedSinceLastFeedMs=$elapsedSinceLastFeedMs seamRisk=${isNearBoundary(nowNs)}",
            ),
        )
    }

    override fun onAudioSinkError(
        eventTime: AnalyticsListener.EventTime,
        audioSinkError: Exception,
    ) {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        Log.e(
            GAPLESS_PLAYBACK_TAG,
            eventTime.message("audioSinkError", nowNs, audioSinkError.message.orEmpty()),
            audioSinkError,
        )
    }

    override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
        val nowNs = SystemClock.elapsedRealtimeNanos()
        Log.e(
            GAPLESS_PLAYBACK_TAG,
            eventTime.message(
                "playerError",
                nowNs,
                "code=${error.errorCodeName} message=${error.message.orEmpty()}",
            ),
            error,
        )
    }

    private fun AnalyticsListener.EventTime.message(
        event: String,
        nowNs: Long,
        details: String,
    ): String =
        "player=$playerLabel#$playerId event=$event callbackNs=$nowNs realtimeMs=$realtimeMs " +
            "boundarySequence=${boundary?.sequence ?: 0} " +
            "sinceBoundaryUs=${sinceBoundaryUs(nowNs)} index=$currentWindowIndex " +
            "positionMs=$currentPlaybackPositionMs $details"

    private fun sinceBoundaryUs(nowNs: Long): Long? =
        boundary?.let { ((nowNs - it.callbackNs).coerceAtLeast(0L)) / 1_000L }

    private fun isNearBoundary(nowNs: Long): Boolean =
        boundary?.takeIf { it.seamBoundary }?.let {
            (nowNs - it.callbackNs).coerceAtLeast(0L) / 1_000L <= SEAM_DIAGNOSTIC_WINDOW_US
        } == true

    private data class Boundary(
        val sequence: Int,
        val callbackNs: Long,
        val realtimeMs: Long,
        val seamBoundary: Boolean,
    )

    private companion object {
        const val SEAM_DIAGNOSTIC_WINDOW_US = 500_000L
        val NEXT_PLAYER_ID = AtomicInteger()
    }
}

@UnstableApi
private fun Format?.describe(): String = this?.let {
    "mime=${it.sampleMimeType} codecs=${it.codecs} sampleRate=${it.sampleRate} " +
        "channels=${it.channelCount} pcmEncoding=${it.pcmEncoding} bitrate=${it.bitrate} " +
        "encoderDelay=${it.encoderDelay} encoderPadding=${it.encoderPadding}"
} ?: "none"

@UnstableApi
private fun AudioSink.AudioTrackConfig.describe(): String =
    "encoding=$encoding sampleRate=$sampleRate channelConfig=$channelConfig " +
        "bufferBytes=$bufferSize offload=$offload tunneling=$tunneling"

private fun transitionReasonName(reason: Int): String = when (reason) {
    Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> "AUTO"
    Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> "REPEAT"
    Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> "SEEK"
    Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> "PLAYLIST_CHANGED"
    else -> reason.toString()
}

private fun playbackStateName(state: Int): String = when (state) {
    Player.STATE_IDLE -> "IDLE"
    Player.STATE_BUFFERING -> "BUFFERING"
    Player.STATE_READY -> "READY"
    Player.STATE_ENDED -> "ENDED"
    else -> state.toString()
}

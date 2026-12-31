package com.tanos.inami.playback

import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import java.io.IOException

@UnstableApi
internal class PerfPlaybackListener(private val player: String) : AnalyticsListener {

    override fun onAudioUnderrun(
        eventTime: AnalyticsListener.EventTime,
        bufferSize: Int,
        bufferSizeMs: Long,
        elapsedSinceLastFeedMs: Long,
    ) {
        PerfDiagnostics.event("audio_underrun") {
            "player=$player bufferMs=$bufferSizeMs sinceLastFeedMs=$elapsedSinceLastFeedMs " +
                "positionMs=${eventTime.currentPlaybackPositionMs} screen=${screen()}"
        }
    }

    override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
        PerfDiagnostics.event("playback_state") {
            "player=$player state=${stateName(state)} positionMs=${eventTime.currentPlaybackPositionMs} " +
                "screen=${screen()}"
        }
    }

    override fun onIsPlayingChanged(eventTime: AnalyticsListener.EventTime, isPlaying: Boolean) {
        PerfDiagnostics.event("playback_is_playing") {
            "player=$player playing=$isPlaying positionMs=${eventTime.currentPlaybackPositionMs}"
        }
    }

    override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
        PerfDiagnostics.event("player_error") {
            "player=$player code=${error.errorCodeName} positionMs=${eventTime.currentPlaybackPositionMs} " +
                "mediaId=${mediaId(eventTime)} screen=${screen()} error=${PerfDiagnostics.quote(causes(error))}"
        }
    }

    override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
        PerfDiagnostics.event("audio_sink_error") {
            "player=$player error=${PerfDiagnostics.quote(causes(audioSinkError))} screen=${screen()}"
        }
    }

    override fun onLoadCompleted(
        eventTime: AnalyticsListener.EventTime,
        loadEventInfo: LoadEventInfo,
        mediaLoadData: MediaLoadData,
    ) {
        PerfDiagnostics.event("media_load") {
            "player=$player ms=${loadEventInfo.loadDurationMs} bytes=${loadEventInfo.bytesLoaded} " +
                "dataType=${mediaLoadData.dataType} uri=${PerfDiagnostics.quote(loadEventInfo.uri.toString().take(120))}"
        }
    }

    override fun onLoadError(
        eventTime: AnalyticsListener.EventTime,
        loadEventInfo: LoadEventInfo,
        mediaLoadData: MediaLoadData,
        error: IOException,
        wasCanceled: Boolean,
    ) {
        PerfDiagnostics.event("media_load_error") {
            "player=$player ms=${loadEventInfo.loadDurationMs} canceled=$wasCanceled " +
                "mediaId=${mediaId(eventTime)} error=${PerfDiagnostics.quote(causes(error))}"
        }
    }

    override fun onAudioCodecError(eventTime: AnalyticsListener.EventTime, audioCodecError: Exception) {
        PerfDiagnostics.event("audio_codec_error") {
            "player=$player mediaId=${mediaId(eventTime)} error=${PerfDiagnostics.quote(causes(audioCodecError))}"
        }
    }

    override fun onMediaItemTransition(eventTime: AnalyticsListener.EventTime, mediaItem: MediaItem?, reason: Int) {
        PerfDiagnostics.event("playback_song") {
            "player=$player index=${eventTime.windowIndex} reason=${transitionName(reason)} " +
                "mediaId=${PerfDiagnostics.quote(mediaItem?.mediaId.orEmpty())} song=${PerfDiagnostics.quote(mediaItem?.mediaMetadata?.title ?: "")}"
        }
    }

    override fun onPlayWhenReadyChanged(eventTime: AnalyticsListener.EventTime, playWhenReady: Boolean, reason: Int) {
        PerfDiagnostics.event("playback_wanted") {
            "player=$player play=$playWhenReady reason=${wantedReason(reason)} positionMs=${eventTime.currentPlaybackPositionMs}"
        }
    }

    override fun onPlaybackSuppressionReasonChanged(eventTime: AnalyticsListener.EventTime, playbackSuppressionReason: Int) {
        PerfDiagnostics.event("playback_held_back") {
            val why = when (playbackSuppressionReason) {
                Player.PLAYBACK_SUPPRESSION_REASON_NONE -> "nothing"
                Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS -> "another_app_took_audio"
                Player.PLAYBACK_SUPPRESSION_REASON_UNSUITABLE_AUDIO_OUTPUT -> "unsuitable_output"
                else -> "reason_$playbackSuppressionReason"
            }
            "player=$player by=$why"
        }
    }

    override fun onPositionDiscontinuity(
        eventTime: AnalyticsListener.EventTime,
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        PerfDiagnostics.event("playback_jump") {
            val why = when (reason) {
                Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> "next_song"
                Player.DISCONTINUITY_REASON_SEEK -> "seek"
                Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT -> "seek_adjusted"
                Player.DISCONTINUITY_REASON_SKIP -> "skip"
                Player.DISCONTINUITY_REASON_REMOVE -> "removed"
                Player.DISCONTINUITY_REASON_INTERNAL -> "internal"
                Player.DISCONTINUITY_REASON_SILENCE_SKIP -> "silence_skipped"
                else -> "reason_$reason"
            }
            "player=$player reason=$why fromIndex=${oldPosition.mediaItemIndex} fromMs=${oldPosition.positionMs} " +
                "toIndex=${newPosition.mediaItemIndex} toMs=${newPosition.positionMs}"
        }
    }

    override fun onAudioInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
    ) {
        PerfDiagnostics.event("audio_format") { "player=$player format=${PerfDiagnostics.quote(Format.toLogString(format))}" }
    }

    override fun onAudioDecoderInitialized(
        eventTime: AnalyticsListener.EventTime,
        decoderName: String,
        initializedTimestampMs: Long,
        initializationDurationMs: Long,
    ) {
        PerfDiagnostics.event("audio_decoder") { "player=$player name=${PerfDiagnostics.quote(decoderName)} ms=$initializationDurationMs" }
    }

    override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
        PerfDiagnostics.event("audio_track") {
            "player=$player open=true encoding=${audioTrackConfig.encoding} sampleRate=${audioTrackConfig.sampleRate} " +
                "channels=${audioTrackConfig.channelConfig} offload=${audioTrackConfig.offload} buffer=${audioTrackConfig.bufferSize}"
        }
    }

    override fun onAudioTrackReleased(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
        PerfDiagnostics.event("audio_track") { "player=$player open=false" }
    }

    override fun onAudioSessionIdChanged(eventTime: AnalyticsListener.EventTime, audioSessionId: Int) {
        PerfDiagnostics.event("audio_session") { "player=$player id=$audioSessionId" }
    }

    override fun onPlaybackParametersChanged(eventTime: AnalyticsListener.EventTime, playbackParameters: PlaybackParameters) {
        PerfDiagnostics.event("playback_speed") { "player=$player speed=${playbackParameters.speed} pitch=${playbackParameters.pitch}" }
    }

    /** Fades change the volume many times a second; only silence and full volume say something. */
    override fun onVolumeChanged(eventTime: AnalyticsListener.EventTime, volume: Float) {
        if (volume == 0f || volume == 1f) PerfDiagnostics.event("playback_volume") { "player=$player volume=$volume" }
    }

    private fun causes(error: Throwable): String =
        generateSequence(error) { it.cause }.take(MAX_CAUSES).joinToString(" < ") { "${it.javaClass.simpleName}: ${it.message.orEmpty().take(200)}" }

    private fun mediaId(eventTime: AnalyticsListener.EventTime): String {
        val timeline = eventTime.timeline
        if (eventTime.windowIndex !in 0 until timeline.windowCount) return "none"
        return PerfDiagnostics.quote(timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem.mediaId)
    }

    private fun transitionName(reason: Int): String = when (reason) {
        Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> "song_ended"
        Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> "repeat"
        Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> "seek"
        Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> "queue_changed"
        else -> "reason_$reason"
    }

    private fun wantedReason(reason: Int): String = when (reason) {
        Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "asked"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "another_app_took_audio"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "headphones_gone"
        Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "remote"
        Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> "song_ended"
        Player.PLAY_WHEN_READY_CHANGE_REASON_SUPPRESSED_TOO_LONG -> "held_back_too_long"
        else -> "reason_$reason"
    }

    private fun screen() = PerfDiagnostics.quote(PerfDiagnostics.currentScreen)

    private fun stateName(state: Int): String = when (state) {
        Player.STATE_IDLE -> "idle"
        Player.STATE_BUFFERING -> "buffering"
        Player.STATE_READY -> "ready"
        Player.STATE_ENDED -> "ended"
        else -> "state_$state"
    }

    private companion object {
        const val MAX_CAUSES = 6
    }
}

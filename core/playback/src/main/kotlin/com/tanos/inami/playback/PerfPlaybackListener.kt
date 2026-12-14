package com.tanos.inami.playback

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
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
                "screen=${screen()} error=${PerfDiagnostics.quote(error.message.orEmpty().take(200))}"
        }
    }

    override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
        PerfDiagnostics.event("audio_sink_error") {
            "player=$player error=${PerfDiagnostics.quote(audioSinkError.toString().take(200))} screen=${screen()}"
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
                "error=${PerfDiagnostics.quote(error.toString().take(200))}"
        }
    }

    private fun screen() = PerfDiagnostics.quote(PerfDiagnostics.currentScreen)

    private fun stateName(state: Int): String = when (state) {
        Player.STATE_IDLE -> "idle"
        Player.STATE_BUFFERING -> "buffering"
        Player.STATE_READY -> "ready"
        Player.STATE_ENDED -> "ended"
        else -> "state_$state"
    }
}

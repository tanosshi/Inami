package com.tanos.inami.playback.queue

import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.WrappingMediaSource
import com.tanos.inami.model.SongTrim

/**
 * Ends the song where the trim ends and starts it where the trim starts. Positions stay the song's own, so lyrics,
 * comments and the seek bar keep pointing at the right moment.
 */
@UnstableApi
internal fun MediaSource.trimmed(trim: SongTrim?): MediaSource {
    if (trim == null) return this
    val ending = if (!trim.cutsEnd) {
        this
    } else {
        ClippingMediaSource.Builder(this)
            .setEndPositionMs(trim.endMs)
            .setEnableInitialDiscontinuity(false)
            .build()
    }
    return if (trim.startMs > 0L) StartingMediaSource(ending, Util.msToUs(trim.startMs)) else ending
}

@UnstableApi
private class StartingMediaSource(source: MediaSource, private val startUs: Long) : WrappingMediaSource(source) {
    override fun onChildSourceInfoRefreshed(newTimeline: Timeline) {
        refreshSourceInfo(if (newTimeline.isEmpty) newTimeline else StartingTimeline(newTimeline, startUs))
    }
}

@UnstableApi
private class StartingTimeline(timeline: Timeline, private val startUs: Long) : ForwardingTimeline(timeline) {
    override fun getWindow(windowIndex: Int, window: Window, defaultPositionProjectionUs: Long): Window {
        super.getWindow(windowIndex, window, defaultPositionProjectionUs)
        // The file may have been replaced by a shorter one since it was trimmed.
        if (window.durationUs == C.TIME_UNSET || startUs < window.durationUs) window.defaultPositionUs = startUs
        return window
    }
}

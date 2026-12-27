package com.tanos.inami.playback.audio

import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioPipelineMonitorTest {
    private val monitor = AudioPipelineMonitor()
    private val listener = monitor.PlayerPipeline { true }
    private val playing = MediaPeriodId("playing", 1L)
    private val next = MediaPeriodId("next", 2L)

    @Test
    fun `the format of the next song waits until that song plays`() {
        listener.onAudioInputFormatChanged(event(reading = playing), format(MimeTypes.AUDIO_AAC), null)
        assertEquals("AAC", monitor.snapshot.value.source.codec)
        listener.onAudioInputFormatChanged(event(reading = next), format(MimeTypes.AUDIO_FLAC), null)
        assertEquals("AAC", monitor.snapshot.value.source.codec)
        listener.onMediaItemTransition(event(reading = next), MediaItem.EMPTY, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        assertEquals("FLAC", monitor.snapshot.value.source.codec)
    }

    @Test
    fun `going back to the start drops what was read ahead`() {
        listener.onAudioInputFormatChanged(event(reading = next), format(MimeTypes.AUDIO_FLAC), null)
        listener.onAudioInputFormatChanged(event(reading = playing), format(MimeTypes.AUDIO_AAC), null)
        listener.onMediaItemTransition(event(reading = playing), MediaItem.EMPTY, Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
        assertEquals("AAC", monitor.snapshot.value.source.codec)
    }

    @Test
    fun `the player in the background is only shown once it takes over`() {
        var shown = false
        val other = monitor.PlayerPipeline { shown }
        listener.onAudioInputFormatChanged(event(reading = playing), format(MimeTypes.AUDIO_AAC), null)
        other.onAudioInputFormatChanged(event(reading = playing), format(MimeTypes.AUDIO_FLAC), null)
        assertEquals("AAC", monitor.snapshot.value.source.codec)
        shown = true
        other.show()
        assertEquals("FLAC", monitor.snapshot.value.source.codec)
    }

    private fun format(mimeType: String) = Format.Builder().setSampleMimeType(mimeType).setSampleRate(44_100).build()

    private fun event(reading: MediaPeriodId) =
        EventTime(0L, Timeline.EMPTY, 0, reading, 0L, Timeline.EMPTY, 0, playing, 0L, 0L)
}

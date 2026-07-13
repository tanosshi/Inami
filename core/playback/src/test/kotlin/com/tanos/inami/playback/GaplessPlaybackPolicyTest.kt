package com.tanos.inami.playback

import androidx.media3.common.Player
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GaplessPlaybackPolicyTest {

    @Test
    fun `enabled gapless playback keeps continuous Media3 transitions`() {
        assertFalse(GaplessPlaybackConfig(gaplessEnabled = true).pauseAtEndOfMediaItems)
    }

    @Test
    fun `disabled gapless playback pauses at track boundaries`() {
        assertTrue(GaplessPlaybackConfig(gaplessEnabled = false).pauseAtEndOfMediaItems)
    }

    @Test
    fun `crossfade keeps continuous transitions regardless of gapless setting`() {
        assertFalse(
            GaplessPlaybackConfig(
                gaplessEnabled = false,
                crossfadeEnabled = true,
            ).pauseAtEndOfMediaItems,
        )
    }

    @Test
    fun `disabled gapless playback resumes after Media3 boundary pause`() {
        assertTrue(
            shouldResumeAfterTrackGap(
                playWhenReady = false,
                reason = Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM,
                playbackState = Player.STATE_READY,
                config = GaplessPlaybackConfig(gaplessEnabled = false),
            ),
        )
    }

    @Test
    fun `user pause never triggers automatic resume`() {
        assertFalse(
            shouldResumeAfterTrackGap(
                playWhenReady = false,
                reason = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
                playbackState = Player.STATE_READY,
                config = GaplessPlaybackConfig(gaplessEnabled = false),
            ),
        )
    }

    @Test
    fun `end of playlist never triggers automatic resume`() {
        assertFalse(
            shouldResumeAfterTrackGap(
                playWhenReady = false,
                reason = Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM,
                playbackState = Player.STATE_ENDED,
                config = GaplessPlaybackConfig(gaplessEnabled = false),
            ),
        )
    }
}

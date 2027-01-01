package com.tanos.inami.playback.controller

import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.test.utils.FakeClock
import com.tanos.inami.model.PlaybackState
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Plays Media3's own Dolby AC-4 sample with its real player, on a device that has no decoder for it. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UndecodableSongTest {
    @Test
    fun songWithoutADecoderIsReportedInsteadOfPlayedAsSilence() {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).setClock(FakeClock(true)).build()
        var failure: PlaybackException? = null
        var seen: Tracks? = null
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { failure = error }
            override fun onTracksChanged(tracks: Tracks) { if (!tracks.isEmpty) seen = tracks }
        })
        val file = File.createTempFile("ac4", ".mp4").apply {
            writeBytes(checkNotNull(UndecodableSongTest::class.java.getResourceAsStream("/dolby-ac4.mp4")).readBytes())
        }
        player.setMediaItem(MediaItem.fromUri(file.toURI().toString()))
        player.prepare()
        player.play()
        val deadline = System.nanoTime() + 20_000_000_000
        while (player.playbackState != Player.STATE_ENDED && failure == null && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(2)
        }
        assertEquals("the song should have run to its end", Player.STATE_ENDED, player.playbackState)
        player.release()
        file.delete()

        assertNull("Media3 now reports this itself; onTracksChanged is no longer needed", failure)
        val tracks = checkNotNull(seen)
        assertEquals("audio/ac4", tracks.undecodableAudio()?.sampleMimeType)

        val controller = mockk<MediaController>(relaxed = true) {
            every { currentMediaItem } returns MediaItem.Builder().setMediaId("song").build()
        }
        val session = mockk<PlayerSession>(relaxed = true)
        val state = MutableStateFlow(PlaybackState())
        every { session.controller } returns controller
        every { session.state } returns state
        StreamRecovery(
            session, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), Handler(Looper.getMainLooper()),
        ).onTracksChanged(tracks)

        assertNotNull(state.value.playbackError)
        assertTrue(checkNotNull(state.value.playbackError).contains("audio/ac4"))
        verify { controller.stop() }
    }
}

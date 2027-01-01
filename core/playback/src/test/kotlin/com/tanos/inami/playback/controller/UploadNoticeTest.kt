package com.tanos.inami.playback.controller

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.queue.MediaItemMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class UploadNoticeTest {
    private fun item(id: String, link: String, notice: String? = null) = MediaItemMapper.fromSpec(
        MediaItemSpec(id = id, uri = link, title = "Perfume", artist = "Perfume", source = SongSource.STREAM, sourceUrl = "inami-lookup:$id", notice = notice),
    )

    @Test
    fun `a notice is said once per start of the song`() {
        val notices = UploadNotice()
        assertNull(notices.next(item("a", "inami-lookup:a")))
        assertEquals("7:05", notices.next(item("a", "https://x/1", "7:05")))
        assertNull(notices.next(item("a", "https://x/2", "7:05")))
        assertNull(notices.next(item("b", "https://x/3")))
        assertEquals("7:05", notices.next(item("a", "https://x/2", "7:05")))
    }

    @Test
    fun `replacing the waiting song with its stream reaches the notice`() {
        val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        val said = mutableListOf<String>()
        val notices = UploadNotice()
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem?.let(notices::next)?.let(said::add)
            }
        })
        player.setMediaItem(item("a", "inami-lookup:a"))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        player.replaceMediaItem(0, item("a", "https://x/1", "7:05"))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        player.release()
        assertEquals(listOf("7:05"), said)
    }
}

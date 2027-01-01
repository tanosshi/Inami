package com.tanos.inami.playback.controller

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PlaybackStatePublisherTest {
    private val songs = listOf("first", "second").map { id ->
        MediaItem.Builder().setMediaId(id).setMediaMetadata(MediaMetadata.Builder().setTitle(id).build()).build()
    }
    private var index = 0
    private var state = Player.STATE_READY
    private var positionMs = 95_000L

    private val player = mockk<Player>(relaxed = true) {
        every { mediaItemCount } returns songs.size
        every { getMediaItemAt(any()) } answers { songs[firstArg()] }
        every { currentMediaItemIndex } answers { index }
        every { currentMediaItem } answers { songs[index] }
        every { currentTimeline } returns Timeline.EMPTY
        every { playbackState } answers { state }
        every { currentPosition } answers { positionMs }
        every { duration } returns 200_000L
    }
    private val session = PlayerSession(RuntimeEnvironment.getApplication(), CoroutineScope(Dispatchers.Unconfined))
    private val publisher = PlaybackStatePublisher(
        context = RuntimeEnvironment.getApplication(),
        session = session,
        preferences = mockk(relaxed = true),
        songRadio = mockk(relaxed = true),
        onlineMixer = mockk(relaxed = true),
        continuation = mockk(relaxed = true),
        trackGap = mockk(relaxed = true) { every { waiting } returns MutableStateFlow(false) },
        isLoadingAddress = { false },
        onTick = {},
    )

    private val shown get() = publisher.position.value.positionIn(session.state.value.currentSong?.id)

    private fun skip() {
        index = 1
        positionMs = 0L
    }

    @Test
    fun `a song that still loads starts at zero`() {
        publisher.publish(player)
        assertEquals(95_000L, shown)
        skip()
        state = Player.STATE_IDLE
        session.pendingStreamMediaId = "second"
        publisher.publish(player)
        assertEquals("second", session.state.value.currentSong?.title)
        assertEquals(0L, publisher.position.value.positionMs)
    }

    @Test
    fun `a seek just before a skip does not move the next song`() {
        publisher.publish(player)
        publisher.onSeek(player, 150_000L)
        assertEquals(150_000L, shown)
        skip()
        publisher.publish(player)
        assertEquals(0L, publisher.position.value.positionMs)
    }

    @Test
    fun `the last song's position reads as zero in the next song`() {
        publisher.publish(player)
        val old = publisher.position.value
        skip()
        publisher.publish(player)
        assertEquals(0L, old.positionIn(session.state.value.currentSong?.id))
    }
}

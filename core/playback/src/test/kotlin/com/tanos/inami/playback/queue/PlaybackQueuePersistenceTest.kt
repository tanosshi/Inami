package com.tanos.inami.playback.queue

import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.test.core.app.ApplicationProvider
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.SwitchablePlayer
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@UnstableApi
@RunWith(RobolectricTestRunner::class)
class PlaybackQueuePersistenceTest {
    private val store = mockk<PlaybackQueueStore>(relaxed = true)
    private var onPhone = setOf(1L, 2L)
    private val music = mockk<MusicRepository> {
        coEvery { getPlayableSongs(any()) } answers {
            firstArg<List<Long>>().filter { it in onPhone }.map { Song(it, "Song $it", "Artist", "Album", 1_000, sourceUri = "content://$it") }
        }
    }
    private val streaming = mockk<StreamingRepository> {
        every { isAvailable } returns true
        coEvery { resolveToSpec(any()) } returns InamiResult.Error(IOException())
    }
    private val persistence = PlaybackQueuePersistence(store, music, streaming)

    private fun saved(vararg entries: QueueEntry, at: Int, order: List<Int> = emptyList()) {
        val queue = SavedQueue(7, entries.toList(), order)
        val position = SavedPosition(7, at, entries[at].mediaId, 5_000, shuffleEnabled = order.isNotEmpty(), repeatMode = 0)
        coEvery { store.load() } returns (queue to position)
    }

    @Test
    fun `a headset start keeps the online songs in the queue`() = runTest {
        saved(QueueEntry.Library(1), online("a"), online("b"), QueueEntry.Library(2), at = 1)

        val restored = persistence.loadForHeadlessPlayback { emptyList() }!!

        assertEquals(listOf("1", "a", "b", "2"), restored.items.map { it.mediaId })
        assertEquals("the next song that can play now", 3, restored.startIndex)
        assertEquals(0L, restored.startPositionMs)
    }

    @Test
    fun `a headset start follows the shuffle order`() = runTest {
        saved(QueueEntry.Library(1), online("a"), QueueEntry.Library(2), at = 1, order = listOf(2, 1, 0))

        val restored = persistence.loadForHeadlessPlayback { emptyList() }!!

        assertEquals(0, restored.startIndex)
        assertArrayEquals(intArrayOf(2, 1, 0), restored.shuffleOrder)
    }

    @Test
    fun `nothing starts when no song can play now`() = runTest {
        saved(online("a"), online("b"), at = 0)
        assertNull(persistence.loadForHeadlessPlayback { emptyList() })
    }

    private val phoneSongs = listOf(1L, 2L).map {
        MediaItemMapper.fromSong(Song(it, "Song $it", "Artist", "Album", 1_000, sourceUri = "content://$it"))
    }

    @Test
    fun `songs on the phone play in front of a queue that is all online`() = runTest {
        saved(online("a"), online("b"), online("c"), at = 1, order = listOf(2, 1, 0))

        val restored = persistence.loadForHeadlessPlayback { phoneSongs }!!

        assertEquals(listOf("a", "1", "2", "b", "c"), restored.items.map { it.mediaId })
        assertEquals(1, restored.startIndex)
        assertArrayEquals(intArrayOf(4, 1, 2, 3, 0), restored.shuffleOrder)
    }

    @Test(timeout = 20_000L)
    fun `songs that play first never enter the saved queue`() = runTest {
        saved(online("a"), online("b"), at = 1)
        val player = SwitchablePlayer(TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).setClock(Clock.DEFAULT).build())
        try {
            persistence.attach(player, backgroundScope)
            val restored = persistence.loadForHeadlessPlayback { phoneSongs }!!
            persistence.expect(player, restored)
            player.setMediaItems(restored.items, restored.startIndex, restored.startPositionMs)
            persistence.saveNow()

            verify(exactly = 0) { store.saveQueue(any()) }
            verify { store.savePosition(match { it.revision == 7L && it.index == 1 && it.mediaId == "b" }) }
        } finally {
            persistence.detach()
            player.release()
        }
    }

    @Test(timeout = 20_000L)
    fun `songs that are away stay in the saved queue until it is changed`() = runTest {
        onPhone = setOf(2L)
        saved(QueueEntry.Library(1), QueueEntry.Library(2), at = 1)
        val player = SwitchablePlayer(TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).setClock(Clock.DEFAULT).build())
        try {
            persistence.attach(player, backgroundScope)
            persistence.restoreInto(player, persistence.load()!!)
            persistence.saveNow()

            verify(exactly = 0) { store.saveQueue(any()) }
            verify { store.savePosition(match { it.revision == 7L && it.index == 1 && it.mediaId == "2" }) }

            player.addMediaItem(MediaItemMapper.fromSpec(online("c").spec))
            persistence.saveNow()
            verify(exactly = 1) { store.saveQueue(match { queue -> queue.entries.map { it.mediaId } == listOf("2", "c") }) }
        } finally {
            persistence.detach()
            player.release()
        }
    }

    private fun online(id: String) = QueueEntry.Online(
        MediaItemSpec(
            id = id,
            uri = "https://youtube.com/watch?v=$id",
            title = "Online $id",
            artist = "Artist",
            artworkUri = null,
            source = SongSource.STREAM,
            sourceUrl = "https://youtube.com/watch?v=$id",
            sourceBackend = "NEWPIPE",
        ),
    )
}

package com.tanos.inami.data

import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Test

class DesktopQueueRemovalTest {
    private fun checkQueue(block: (DesktopPlaybackController) -> Unit) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val player = DesktopPlaybackController(scope = scope)
        try { block(player) } finally { player.release(); scope.cancel() }
    }
    private val songs = (1..4).map { MediaItemSpec(it.toString(), "file:///unused-$it.wav", "Track $it", "Test") }

    @Test fun `recycling active and subsequent songs selects next survivor and stays paused`() = checkQueue { player ->
        player.setQueue(songs, 1)
        player.removeRecycledSongs(setOf(2, 3))
        assertEquals(4L, player.state.value.currentSong?.id)
        assertEquals(listOf(1L, 4L), player.state.value.queue.map { it.id })
        assertFalse(player.state.value.isPlaying)
    }

    @Test fun `last active entry stops without jumping to previous song`() = checkQueue { player ->
        player.setQueue(songs, 3)
        player.removeQueueItem(3)
        assertNull(player.state.value.currentSong)
        assertEquals(-1, player.state.value.currentIndex)
        assertFalse(player.state.value.isPlaying)
        assertFalse(player.state.value.isBuffering)
    }

    @Test fun `recycling entire queue clears selection and repeat cannot resurrect it`() = checkQueue { player ->
        player.setQueue(songs, 1)
        player.setRepeatMode(RepeatMode.ALL)
        player.removeRecycledSongs(setOf(1, 2, 3, 4))
        assertTrue(player.state.value.queue.isEmpty())
        assertNull(player.state.value.currentSong)
        player.play()
        assertFalse(player.state.value.isPlaying)
    }

    @Test fun `shuffled removal follows existing order and leaves unrelated current track alone`() = checkQueue { player ->
        player.setQueue(songs, 1)
        player.setShuffleEnabled(true)
        player.setRepeatMode(RepeatMode.ALL)
        val state = player.state.value
        val position = state.playOrder.indexOf(state.currentIndex)
        val nextIndex = state.playOrder[(position + 1) % state.playOrder.size]
        val nextId = state.queue[nextIndex].id
        player.removeRecycledSongs(setOf(2))
        assertEquals(nextId, player.state.value.currentSong?.id)
        player.removeRecycledSongs(setOf(999))
        assertEquals(nextId, player.state.value.currentSong?.id)
    }
}

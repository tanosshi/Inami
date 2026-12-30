package com.tanos.inami.playback.queue

import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.data.toSpec
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.ServerSong
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.isOnlineSongId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OwnNetworkSongsTest {
    @Test
    fun `a song on the user's server plays without being looked up first`() {
        val song = ServerSong(id = "1", uri = MusicServerUris.song("srv", "1"), title = "Song", artist = "A")
        val item = MediaItemMapper.fromSpec(song.toSpec())
        assertFalse(MediaItemMapper.isPendingStream(item))
        assertTrue(MediaItemMapper.isOwnNetwork(item))
        assertTrue(MediaItemMapper.isStream(item))
        assertEquals(song.uri, item.localConfiguration?.uri.toString())
    }

    @Test
    fun `an online song still waits for its stream`() {
        val url = "https://www.youtube.com/watch?v=abc"
        val item = MediaItemMapper.fromSpec(MediaItemSpec(id = url, uri = url, title = "Song", artist = "A", source = SongSource.STREAM, sourceUrl = url))
        assertTrue(MediaItemMapper.isPendingStream(item))
        assertFalse(MediaItemMapper.isOwnNetwork(item))
    }

    @Test
    fun `a file opened from another app never gets the id of a library song`() {
        assertTrue(isOnlineSongId(MediaItemMapper.songIdOf("external:content://files/1")))
        assertFalse(isOnlineSongId(MediaItemMapper.songIdOf("-2147483649")))
        assertFalse(isOnlineSongId(MediaItemMapper.songIdOf("7")))
    }
}

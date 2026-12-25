package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiMusicFilterTest {
    private val filter = AiMusicFilter(
        listOf(
            AiArtist("Velvet Sundown", channelId = null),
            AiArtist("Kiesza", channelId = null),
            AiArtist("寿司娘", channelId = null),
            AiArtist("Deep Nocter", channelId = LISTED),
            AiArtist("Nova", channelId = LISTED_NOVA),
        ),
    )

    @Test
    fun `a listed channel blocks whatever the name says`() {
        assertTrue(filter.blocks(track("Someone else", LISTED)))
        assertTrue(filter.blocks(track("Nova", LISTED_NOVA)))
    }

    @Test
    fun `another channel clears a name from a list with channels`() {
        assertFalse(filter.blocks(track("Deep Nocter", OTHER)))
        assertTrue(filter.blocks(track("Deep Nocter")))
    }

    @Test
    fun `short names of real artists need a channel`() {
        assertFalse(filter.blocks(track("Nova")))
        assertFalse(filter.blocks(track("Kiesza")))
        assertTrue(filter.blocks(track("寿司娘")))
    }

    @Test
    fun `names match across case, punctuation and shared credits`() {
        assertTrue(filter.blocks(track("velvet  sundown!", OTHER)))
        assertTrue(filter.blocks(track("Adele, Velvet Sundown")))
        assertTrue(filter.blocks(track("Adele feat. Velvet Sundown")))
        assertTrue(filter.blocks(RemoteArtist("1", "Velvet Sundown")))
        assertFalse(filter.blocks(track("Velvet Sundowners")))
        assertFalse(filter.blocks(track(null)))
    }

    @Test
    fun `a video seen under a listed channel stays blocked without it`() {
        assertFalse(filter.blocks(track("Unknown", videoId = VIDEO)))
        assertTrue(filter.blocks(track("Unknown", LISTED, videoId = VIDEO)))
        assertTrue(filter.blocks(track("Unknown", videoId = VIDEO)))
    }

    @Test
    fun `fingerprint follows the lists`() {
        assertEquals(0, AiMusicFilter.Empty.fingerprint)
        assertFalse(AiMusicFilter.Empty.blocks(track("Velvet Sundown", LISTED)))
        val one = listOf(AiArtist("Velvet Sundown", null))
        assertEquals(AiMusicFilter(one).fingerprint, AiMusicFilter(one).fingerprint)
        assertNotEquals(AiMusicFilter(one).fingerprint, filter.fingerprint)
    }

    private fun track(artist: String?, vararg channels: String, videoId: String = "$artist ${channels.toList()}") = RemoteTrack(
        sourceId = videoId,
        sourceUrl = "https://music.youtube.com/watch?v=$videoId",
        title = "Song",
        artist = artist,
        backend = StreamSource.NEWPIPE,
        youtubeInfo = YouTubeMusicResultInfo(videoId = videoId, channelIds = channels.toList()),
    )

    private companion object {
        const val VIDEO = "abcdefghijk"
        const val LISTED = "UC--EHQ0X8Ov3xOmDsxGVgAA"
        const val LISTED_NOVA = "UC--QI2H-8rW2yEMZVMruqxQ"
        const val OTHER = "UC--igs9PF4teKwR9UVonlTw"
    }
}

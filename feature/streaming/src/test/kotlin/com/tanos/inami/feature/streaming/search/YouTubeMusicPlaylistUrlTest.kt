package com.tanos.inami.feature.streaming.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeMusicPlaylistUrlTest {
    @Test
    fun `extracts playlist id from YouTube Music URL`() {
        assertEquals(
            "PLxOCDa8SYejppSuoJXMpf7w43-y6TS5X8",
            youtubeMusicPlaylistId(
                "https://music.youtube.com/playlist?list=PLxOCDa8SYejppSuoJXMpf7w43-y6TS5X8",
            ),
        )
    }

    @Test
    fun `extracts playlist id from YouTube watch URL`() {
        assertEquals(
            "PLxOCDa8SYejppSuoJXMpf7w43-y6TS5X8",
            youtubeMusicPlaylistId(
                "https://www.youtube.com/watch?v=abc123&list=PLxOCDa8SYejppSuoJXMpf7w43-y6TS5X8",
            ),
        )
    }

    @Test
    fun `rejects non YouTube URLs and video-only URLs`() {
        assertNull(youtubeMusicPlaylistId("https://example.com/playlist?list=PLxOCDa8SYejppSuoJXMpf7w43-y6TS5X8"))
        assertNull(youtubeMusicPlaylistId("https://music.youtube.com/watch?v=abc123"))
    }
}

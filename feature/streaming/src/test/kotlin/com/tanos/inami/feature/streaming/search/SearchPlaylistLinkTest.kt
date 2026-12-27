package com.tanos.inami.feature.streaming.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchPlaylistLinkTest {
    @Test
    fun `extracts YouTube Music playlist link`() {
        val link = searchPlaylistLinkOf(
            "https://music.youtube.com/playlist?list=PLxOCDa8SYejppSuoJXMpf7w43-y6TS5X8",
        )
        assertEquals(PlaylistLinkSource.YOUTUBE_MUSIC, link?.source)
        assertEquals("PLxOCDa8SYejppSuoJXMpf7w43-y6TS5X8", link?.playlistId)
    }

    @Test
    fun `extracts playlist id from YouTube watch URL`() {
        val link = searchPlaylistLinkOf(
            "https://www.youtube.com/watch?v=abc123&list=PLxOCDa8SYejppSuoJXMpf7w43-y6TS5X8",
        )
        assertEquals("PLxOCDa8SYejppSuoJXMpf7w43-y6TS5X8", link?.playlistId)
    }

    @Test
    fun `strips the VL prefix from a library playlist id`() {
        val link = searchPlaylistLinkOf(
            "https://music.youtube.com/playlist?list=VLPLxOCDa8SYejppSuoJXMpf7w43-y6TS5X8",
        )
        assertEquals("PLxOCDa8SYejppSuoJXMpf7w43-y6TS5X8", link?.playlistId)
    }

    @Test
    fun `extracts Spotify playlist link`() {
        val link = searchPlaylistLinkOf("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc")
        assertEquals(PlaylistLinkSource.SPOTIFY, link?.source)
        assertEquals("37i9dQZF1DXcBWIGoYBM5M", link?.playlistId)
        assertEquals("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M", link?.url)
    }

    @Test
    fun `extracts Spotify playlist link from intl path and uri`() {
        assertEquals(
            "37i9dQZF1DXcBWIGoYBM5M",
            searchPlaylistLinkOf("https://open.spotify.com/intl-de/playlist/37i9dQZF1DXcBWIGoYBM5M")?.playlistId,
        )
        assertEquals(
            "37i9dQZF1DXcBWIGoYBM5M",
            searchPlaylistLinkOf("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M")?.playlistId,
        )
    }

    @Test
    fun `extracts Spotify album link`() {
        val link = searchPlaylistLinkOf("https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy?si=abc")
        assertEquals("album:4aawyAB9vmqN3uQ7FjRGTy", link?.playlistId)
        assertEquals("https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy", link?.url)
        assertEquals("Spotify album", link?.label)
    }

    @Test
    fun `rejects non playlist URLs and plain text`() {
        assertNull(searchPlaylistLinkOf("https://example.com/playlist?list=PLxOCDa8SYejppSuoJXMpf7w43-y6TS5X8"))
        assertNull(searchPlaylistLinkOf("https://music.youtube.com/watch?v=abc123"))
        assertNull(searchPlaylistLinkOf("https://open.spotify.com/track/37i9dQZF1DXcBWIGoYBM5M"))
        assertNull(searchPlaylistLinkOf("TWICE playlist"))
    }
}

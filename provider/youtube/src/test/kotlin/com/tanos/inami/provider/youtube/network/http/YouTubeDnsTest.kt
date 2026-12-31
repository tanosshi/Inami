package com.tanos.inami.provider.youtube.network.http

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeDnsTest {

    @Test
    fun `youtube extraction and media hosts are matched`() {
        listOf(
            "www.youtube.com",
            "music.youtube.com",
            "youtube.com",
            "youtu.be",
            "rr1---sn-32o-5hn6.googlevideo.com",
            "youtubei.googleapis.com",
            "WWW.YOUTUBE.COM.",
        ).forEach { assertTrue(it, YouTubeDns.isYouTubeHost(it)) }
    }

    @Test
    fun `covers use the chosen dns without counting as youtube`() {
        listOf("i.ytimg.com", "yt3.ggpht.com", "lh3.googleusercontent.com").forEach {
            assertTrue(it, YouTubeDns.belongsToYouTube(it))
            assertFalse(it, YouTubeDns.isYouTubeHost(it))
        }
        assertFalse(YouTubeDns.belongsToYouTube("accounts.google.com"))
    }

    @Test
    fun `innertube api refusals stay scoped to the request`() {
        assertTrue(YouTubeDns.isPerRequestRefusal("youtubei.googleapis.com", "/youtubei/v1/player"))
        assertTrue(YouTubeDns.isPerRequestRefusal("YOUTUBEI.GOOGLEAPIS.COM.", "/youtubei/v1/player"))
        assertFalse(YouTubeDns.isPerRequestRefusal("youtubei.googleapis.com", "/youtubei/v1/visitor_id"))
        assertFalse(YouTubeDns.isPerRequestRefusal("youtubei.googleapis.com", "/youtubei/v1/browse"))
        assertFalse(YouTubeDns.isPerRequestRefusal("www.youtube.com", "/youtubei/v1/player"))
        assertTrue(YouTubeDns.isPerRequestRefusal("rr1---sn-32o-5hn6.googlevideo.com", "/videoplayback"))
        assertFalse(YouTubeDns.isPerRequestRefusal("rr1---sn-32o-5hn6.googlevideo.com", "/generate_204"))
        assertFalse(YouTubeDns.isPerRequestRefusal("googlevideo.com.evil.test", "/videoplayback"))
    }

    @Test
    fun `other hosts keep system resolution`() {
        listOf(
            "api-v2.soundcloud.com",
            "itunes.apple.com",
            "notyoutube.com",
            "youtube.com.evil.test",
            "googleapis.com",
        ).forEach { assertFalse(it, YouTubeDns.isYouTubeHost(it)) }
    }
}

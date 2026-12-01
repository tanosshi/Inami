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

package com.tanos.inami.data.metadata.di

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LastFmCookieJarTest {

    @Test
    fun `anonymous LastFm session cookies survive between shoutbox requests`() {
        val jar = LastFmCookieJar()
        val firstTrack = "https://www.last.fm/music/Radiohead/_/Creep/+shoutbox".toHttpUrl()
        val nextTrack = "https://www.last.fm/music/Muse/_/Hysteria/+shoutbox".toHttpUrl()
        val cookies = listOf(
            Cookie.Builder().name("lfmanon").value("1").domain("last.fm").path("/").build(),
            Cookie.Builder().name("not_first_visit").value("1").domain("last.fm").path("/").build(),
        )

        jar.saveFromResponse(firstTrack, cookies)

        assertEquals(cookies, jar.loadForRequest(nextTrack))
    }

    @Test
    fun `LastFm cookies never leak to another metadata provider`() {
        val jar = LastFmCookieJar()
        val lastFm = "https://www.last.fm/music/Radiohead".toHttpUrl()
        jar.saveFromResponse(
            lastFm,
            listOf(Cookie.Builder().name("lfmanon").value("1").domain("last.fm").path("/").build()),
        )

        assertTrue(jar.loadForRequest("https://musicbrainz.org/ws/2/artist".toHttpUrl()).isEmpty())
    }
}

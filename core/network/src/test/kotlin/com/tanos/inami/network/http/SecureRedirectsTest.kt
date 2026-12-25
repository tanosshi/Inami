package com.tanos.inami.network.http

import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Test

class SecureRedirectsTest {
    @Test
    fun `a redirect to plain http stays on https`() {
        assertEquals(
            "https://music.example/repo/index.json?v=2",
            locationAfter(from = "https://pages.example/repo/index.json", to = "http://music.example/repo/index.json?v=2"),
        )
    }

    @Test
    fun `secure and relative redirects are left alone`() {
        assertEquals("https://music.example/", locationAfter(from = "https://pages.example/", to = "https://music.example/"))
        assertEquals("/other", locationAfter(from = "https://pages.example/", to = "/other"))
    }

    @Test
    fun `an address that was plain http keeps its own redirects`() {
        assertEquals("http://100.100.100.100/b", locationAfter(from = "http://100.100.100.100/a", to = "http://100.100.100.100/b"))
    }

    private fun locationAfter(from: String, to: String): String? {
        val response = Response.Builder()
            .request(Request.Builder().url(from).build())
            .protocol(Protocol.HTTP_1_1)
            .code(301)
            .message("Moved Permanently")
            .header("Location", to)
            .build()
        return SecureRedirects.secure(response).header("Location")
    }
}

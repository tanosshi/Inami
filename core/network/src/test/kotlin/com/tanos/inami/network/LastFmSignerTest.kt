package com.tanos.inami.network

import com.tanos.inami.network.lastfm.LastFmDebugLog
import com.tanos.inami.network.lastfm.LastFmSigner
import com.tanos.inami.network.lastfm.LastFmSigningInterceptor
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LastFmSignerTest {

    @Test
    fun `signature sorts params by key and appends shared secret then md5`() {
        val params = mapOf(
            "method" to "auth.getSession",
            "api_key" to "KEY",
            "token" to "TOK",
        )
        val secret = "SECRET"

        val expectedInput = "api_keyKEYmethodauth.getSessiontokenTOKSECRET"
        val expected = manualMd5(expectedInput)

        assertEquals(expected, LastFmSigner.signature(params, secret))
    }

    @Test
    fun `md5Hex matches a known vector`() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", LastFmSigner.md5Hex(""))
    }

    @Test
    fun `session key is limited to authenticated write methods`() {
        assertTrue(LastFmSigningInterceptor.requiresSessionKey("track.scrobble"))
        assertTrue(LastFmSigningInterceptor.requiresSessionKey("track.updateNowPlaying"))
        assertFalse(LastFmSigningInterceptor.requiresSessionKey("user.getInfo"))
        assertFalse(LastFmSigningInterceptor.requiresSessionKey("user.getRecentTracks"))
        assertFalse(LastFmSigningInterceptor.requiresSessionKey("user.getTopArtists"))
        assertFalse(LastFmSigningInterceptor.requiresSessionKey("auth.getSession"))
    }

    @Test
    fun `last fm error response is decoded before retrofit hides it`() {
        val error = LastFmDebugLog.parseApiError(
            """{"error":14,"message":"This token has not been authorized"}""",
        )

        assertEquals(14, error?.code)
        assertEquals("This token has not been authorized", error?.message)
        assertNull(LastFmDebugLog.parseApiError("""{"session":{"name":"listener"}}"""))
    }

    @Test
    fun `debug body redacts auth secrets`() {
        val safe = LastFmDebugLog.safeBody(
            """{"token":"TOKEN","session":{"key":"SESSION"},"api_sig":"SIGNATURE"}""",
        )

        assertFalse(safe.contains("TOKEN"))
        assertFalse(safe.contains("SESSION"))
        assertFalse(safe.contains("SIGNATURE"))
        assertTrue(safe.contains("<redacted>"))
    }

    private fun manualMd5(input: String): String =
        MessageDigest.getInstance("MD5")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

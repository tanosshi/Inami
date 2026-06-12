package com.tanos.inami.network

import com.tanos.inami.network.lastfm.LastFmSigner
import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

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

    private fun manualMd5(input: String): String =
        MessageDigest.getInstance("MD5")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

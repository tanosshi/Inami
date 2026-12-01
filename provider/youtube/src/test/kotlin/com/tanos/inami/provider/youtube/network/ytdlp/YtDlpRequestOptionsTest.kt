package com.tanos.inami.provider.youtube.network.ytdlp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpRequestOptionsTest {
    @Test
    fun `parses quoted equals and boolean options`() {
        assertEquals(
            listOf(
                YtDlpOption("--extractor-args", "youtube:player_client=android_vr,web_embedded"),
                YtDlpOption("--extractor-retries", "3"),
                YtDlpOption("--no-warnings"),
                YtDlpOption("--playlist-start", "-1"),
            ),
            parseYtDlpCustomArguments(
                "--extractor-args \"youtube:player_client=android_vr,web_embedded\" " +
                    "--extractor-retries=3 --no-warnings --playlist-start -1",
            ),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects positional arguments`() {
        parseYtDlpCustomArguments("https://youtube.com/watch?v=abc")
    }

    @Test
    fun `converts cookie header to private youtube cookie jar`() {
        val cookies = youtubeCookieHeaderToNetscape("SID=abc=123; __Secure-3PAPISID=secret")

        assertTrue(cookies.startsWith("# Netscape HTTP Cookie File\n"))
        assertTrue(cookies.contains("\tSID\tabc=123\n"))
        assertTrue(cookies.contains("\t__Secure-3PAPISID\tsecret\n"))
    }
}

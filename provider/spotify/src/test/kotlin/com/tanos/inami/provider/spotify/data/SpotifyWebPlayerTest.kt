package com.tanos.inami.provider.spotify.data

import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The six digits for the secret below at 1766400000, computed apart from the app's own code. */
internal const val LOGIN_CODE = "427218"

internal fun webPlayerPage(site: String): String {
    val config = """{"clientVersion":"1.2.80"}""".encodeUtf8().base64()
    return """<script id="appServerConfig" type="text/plain">$config</script><script src="${site}web-player.0a1b2c.js"></script>"""
}

internal val WEB_PLAYER_SCRIPT = buildString {
    append("""x=[{secret:"old",version:1},{secret:'a\'b"c}',version:2}];""")
    SpotifyQueries.ALL.filter { it != SpotifyQueries.SEARCH }.forEach { append("""new q("$it","query","${"ab".repeat(32)}",null);""") }
    append("""new q("unrelated","query","${"cd".repeat(32)}",null)""")
}

class SpotifyWebPlayerTest {
    @Test
    fun `the newest login secret, the version and the needed queries are read`() {
        val player = SpotifyWebPlayer.read(webPlayerPage("https://cdn/"), WEB_PLAYER_SCRIPT, nowMs = 5)
        assertEquals("1.2.80", player.clientVersion)
        assertEquals(2, player.codeVersion)
        assertEquals("1044510546110115", player.codeKey)
        assertEquals(SpotifyQueries.ALL, player.queryHashes.keys)
        assertEquals(LOGIN_CODE, player.loginCode(1_766_400_000))
        assertEquals("https://cdn/web-player.0a1b2c.js", SpotifyWebPlayer.scriptUrlIn(webPlayerPage("https://cdn/")))
    }

    @Test
    fun `login codes follow the public standard`() {
        // RFC 6238, appendix B: the last six digits of 94287082.
        val player = SpotifyWebPlayer("1", "12345678901234567890", 1, emptyMap(), 0)
        assertEquals("287082", player.loginCode(59))
    }

    @Test
    fun `a session is found in every shape people have it in`() {
        val bare = "A".repeat(120)
        assertEquals("abc-1", sessionIn("sp_t=x; sp_dc=abc-1; other=y"))
        assertEquals("abc-1", sessionIn(".spotify.com\tTRUE\t/\tTRUE\t1\tsp_dc\tabc-1\n.spotify.com\tTRUE\t/\tTRUE\t1\tsp_key\tz"))
        assertEquals(bare, sessionIn(" $bare\n"))
        assertNull(sessionIn("not a login"))
    }
}

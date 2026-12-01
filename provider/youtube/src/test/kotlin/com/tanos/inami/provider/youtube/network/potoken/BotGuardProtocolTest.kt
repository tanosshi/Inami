package com.tanos.inami.provider.youtube.network.potoken

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotGuardProtocolTest {
    private val challengeFields =
        """["msg-1",[null,"var vm={};"],[null,"//www.google.com/js/th/abc.js"],"hash","PROGRAM==","trayride",null,"blob"]"""

    @Test
    fun `reads a plain challenge`() {
        val challenge = BotGuardProtocol.parseChallenge("[$challengeFields]")

        assertEquals("PROGRAM==", challenge?.program)
        assertEquals("trayride", challenge?.globalName)
        assertEquals("var vm={};", challenge?.interpreterJavascript)
        assertEquals("//www.google.com/js/th/abc.js", challenge?.interpreterUrl)
    }

    @Test
    fun `reads a scrambled challenge`() {
        val shifted = challengeFields.toByteArray(Charsets.UTF_8).map { (it - 97).toByte() }.toByteArray()
        val scrambled = Base64.getEncoder().encodeToString(shifted)

        val challenge = BotGuardProtocol.parseChallenge("""[null,"$scrambled"]""")

        assertEquals("PROGRAM==", challenge?.program)
        assertEquals("trayride", challenge?.globalName)
    }

    @Test
    fun `a challenge without an interpreter is refused`() {
        assertNull(BotGuardProtocol.parseChallenge("""[["m",[],[],"h","P","g"]]"""))
    }

    @Test
    fun `reads the integrity token and its lifetime`() {
        val token = BotGuardProtocol.parseIntegrityToken("""["INTEGRITY",43200,300,"fallback"]""")

        assertEquals("INTEGRITY", token.token)
        assertEquals(43_200L, token.ttlSeconds)
        assertEquals(300L, token.refreshThresholdSeconds)
    }

    @Test
    fun `request bodies carry the request key`() {
        assertEquals("""["O43z0dpjhgX20SCx4KAo"]""", BotGuardProtocol.createBody())
        assertEquals("""["O43z0dpjhgX20SCx4KAo","resp"]""", BotGuardProtocol.generateItBody("resp"))
    }

    @Test
    fun `yt-dlp gets the token for every web client, bound to its visitor`() {
        val args = ytDlpPoTokenExtractorArgs(
            SessionPoToken(
                visitorData = "CgtWSVM",
                token = "TOK-_",
                expiresAtMillis = 0L,
                userAgent = "Inami test",
            ),
        )

        assertTrue(args.startsWith("youtube:po_token="))
        listOf("web", "web_safari", "web_music", "mweb").forEach { client -> assertTrue(args.contains("$client.gvs+TOK-_")) }
        assertTrue(args.contains(";visitor_data=CgtWSVM;"))
        assertTrue(args.endsWith("player_skip=webpage,configs"))
        assertNull(Regex("""\s""").find(args))
    }
}

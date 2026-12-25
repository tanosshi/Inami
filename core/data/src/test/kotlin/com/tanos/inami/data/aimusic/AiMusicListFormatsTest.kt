package com.tanos.inami.data.aimusic

import com.tanos.inami.model.AiArtist
import com.tanos.inami.model.AiMusicList
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AiMusicListFormatsTest {
    @Test
    fun `reads names from the SpotAI page`() {
        val rows = (1..120).joinToString("\n") { "<tr data-name=\"a$it&#x27;s\">\n   <td>Artist $it&#x27;s Tale</td>\n<td>x</td></tr>" }
        val artists = AiMusicListFormats.parseDownload(AiMusicList.SPOT_AI, "<html>$rows</html>".byteInputStream())
        assertEquals(120, artists.size)
        assertEquals(AiArtist("Artist 1's Tale", null), artists.first())
    }

    @Test
    fun `reads channels from aimusic-blocklist`() {
        val rows = (1..120).joinToString(",") { """{"name":"Artist $it","channelId":"UC$it","score":9,"signals":["x"]}""" }
        val artists = AiMusicListFormats.parseDownload(
            AiMusicList.AIMUSIC_BLOCKLIST,
            """{"version":1,"count":120,"artists":[$rows]}""".byteInputStream(),
        )
        assertEquals(AiArtist("Artist 120", "UC120"), artists.last())
    }

    @Test
    fun `a page without the list is refused`() {
        assertThrows(IOException::class.java) {
            AiMusicListFormats.parseDownload(AiMusicList.SPOT_AI, "<html>Down for maintenance</html>".byteInputStream())
        }
    }

    @Test
    fun `saved copy keeps every artist`() {
        val artists = listOf(AiArtist("A\nB", null), AiArtist("Tab\tbed", "UC1"))
        assertEquals(
            listOf(AiArtist("A B", null), AiArtist("Tab\tbed", "UC1")),
            AiMusicListFormats.decode(AiMusicListFormats.encode(artists).lineSequence()),
        )
    }

    @Test
    fun `the bundled list reads`() {
        val artists = File("src/main/assets/ai-music/surasshu.tsv").useLines(block = AiMusicListFormats::decode)
        assertEquals(496, artists.size)
        assertTrue(artists.all { it.channelId?.length == 24 })
    }
}

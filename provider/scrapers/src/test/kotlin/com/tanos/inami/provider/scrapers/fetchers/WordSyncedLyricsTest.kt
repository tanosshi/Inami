package com.tanos.inami.provider.scrapers.fetchers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater

class WordSyncedLyricsTest {

    @Test
    fun `krc decodes and converts relative word offsets to absolute stamps`() {
        val krc = "[ti:Yellow]\n[33520,2520]<0,420,0>Look <420,270,0>at <690,120,0>the <810,1710,0>stars"

        val lrc = WordSyncedLyrics.decodeKrc(encodeTestKrc(krc))?.let(WordSyncedLyrics::krcToEnhancedLrc)

        assertEquals("[00:33.52]<00:33.52>Look <00:33.94>at <00:34.21>the <00:34.33>stars<00:36.04>", lrc)
    }

    @Test
    fun `non krc payloads are rejected`() {
        assertNull(WordSyncedLyrics.decodeKrc(Base64.getEncoder().encodeToString("[00:01.00]plain".toByteArray())))
        assertNull(WordSyncedLyrics.decodeKrc("not base64 at all!"))
    }

    @Test
    fun `yrc keeps parentheses inside lyric text and skips credit json`() {
        val yrc = """
            {"t":0,"c":[{"tx":"作词: "},{"tx":"Someone"}]}
            [12000,1500](12000,500,0)(Ah) (12500,1000,0)yeah
        """.trimIndent()

        assertEquals(
            "[00:12.00]<00:12.00>(Ah) <00:12.50>yeah<00:13.50>",
            WordSyncedLyrics.yrcToEnhancedLrc(yrc),
        )
    }

    @Test
    fun `formats without word stamps produce nothing`() {
        assertNull(WordSyncedLyrics.yrcToEnhancedLrc("[00:01.00]line only"))
        assertEquals("[00:01.00]Hey there", WordSyncedLyrics.stripWordStamps("[00:01.00]<00:01.00>Hey <00:01.40>there"))
    }
}

/** Builds a Kugou `.krc` payload the way the service ships it: `krc1` + XOR-scrambled zlib, base64 encoded. */
internal fun encodeTestKrc(text: String): String {
    val deflater = Deflater()
    deflater.setInput(text.toByteArray(Charsets.UTF_8))
    deflater.finish()
    val compressed = ByteArrayOutputStream().also { out ->
        val buffer = ByteArray(1024)
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
    }.toByteArray()
    deflater.end()
    val key = intArrayOf(64, 71, 97, 119, 94, 50, 116, 71, 81, 54, 49, 45, 206, 210, 110, 105)
    val scrambled = ByteArray(compressed.size) { (compressed[it].toInt() xor key[it % key.size]).toByte() }
    return Base64.getEncoder().encodeToString("krc1".toByteArray() + scrambled)
}

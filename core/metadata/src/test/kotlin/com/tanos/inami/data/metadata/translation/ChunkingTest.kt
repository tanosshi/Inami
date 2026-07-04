package com.tanos.inami.data.metadata.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChunkingTest {

    @Test
    fun `all lines fit in one chunk`() {
        val lines = listOf("one", "two", "three")
        assertEquals(listOf(lines), chunkLinesByBytes(lines, maxBytes = 450))
    }

    @Test
    fun `splits when the joined byte size exceeds the cap`() {
        val lines = listOf("aaaa", "bbbb", "cccc") // 4 + 1 + 4 = 9 > 8 after two lines
        val chunks = chunkLinesByBytes(lines, maxBytes = 9)
        assertEquals(listOf(listOf("aaaa", "bbbb"), listOf("cccc")), chunks)
    }

    @Test
    fun `counts utf8 bytes not chars`() {
        // Each kana is 3 UTF-8 bytes; two 4-kana lines = 12 + 1 + 12 = 25 bytes joined.
        val lines = listOf("あいうえ", "かきくけ")
        assertEquals(2, chunkLinesByBytes(lines, maxBytes = 20).size)
        assertEquals(1, chunkLinesByBytes(lines, maxBytes = 25).size)
    }

    @Test
    fun `oversize single line gets its own chunk`() {
        val big = "x".repeat(600)
        val chunks = chunkLinesByBytes(listOf("small", big, "tail"), maxBytes = 450)
        assertTrue(chunks.any { it == listOf(big) })
        assertEquals(listOf("small", big, "tail"), chunks.flatten())
    }

    @Test
    fun `exact boundary stays in one chunk`() {
        // 4 + 1 + 4 = 9 bytes exactly.
        val chunks = chunkLinesByBytes(listOf("aaaa", "bbbb"), maxBytes = 9)
        assertEquals(1, chunks.size)
    }

    @Test
    fun `empty input yields no chunks`() {
        assertEquals(emptyList<List<String>>(), chunkLinesByBytes(emptyList()))
    }

    @Test
    fun `chunks preserve order and lose nothing`() {
        val lines = (1..50).map { "line $it padded to some length" }
        val chunks = chunkLinesByBytes(lines, maxBytes = 100)
        assertEquals(lines, chunks.flatten())
        assertTrue(chunks.size > 1)
    }
}

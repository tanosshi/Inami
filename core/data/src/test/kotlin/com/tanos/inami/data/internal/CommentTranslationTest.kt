package com.tanos.inami.data.internal

import com.tanos.inami.data.EnrichedComment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class CommentTranslationTest {
    private val comments = listOf(
        EnrichedComment("Test", "Ana", "Qué canción tan bonita", "avatar", "today", 12_000L),
        EnrichedComment("Test", "Kenji", "すばらしい曲", "", "yesterday"),
    )

    @Test
    fun `aligned translations replace text and preserve comment metadata`() {
        val translated = applyCommentTranslations(
            comments,
            listOf("What a beautiful song", "Wonderful song"),
        )

        assertEquals("What a beautiful song", translated[0].text)
        assertEquals("Wonderful song", translated[1].text)
        assertEquals(comments[0].copy(text = translated[0].text), translated[0])
        assertEquals(comments[1].copy(text = translated[1].text), translated[1])
    }

    @Test
    fun `failed or misaligned translation preserves original comments`() {
        assertSame(comments, applyCommentTranslations(comments, null))
        assertSame(comments, applyCommentTranslations(comments, listOf("Only one result")))
    }

    @Test
    fun `multi-line comments translate line by line and keep their breaks`() {
        val multiLine = listOf(
            EnrichedComment("Test", "Ana", "Primera línea\n\nSegunda línea", "", "today"),
            EnrichedComment("Test", "Kenji", "すばらしい曲", "", "yesterday"),
        )

        assertEquals(listOf("Primera línea", "Segunda línea", "すばらしい曲"), commentTranslationLines(multiLine))
        val translated = applyCommentTranslations(multiLine, listOf("First line", "Second line", "Wonderful song"))

        assertEquals("First line\n\nSecond line", translated[0].text)
        assertEquals("Wonderful song", translated[1].text)
    }

    @Test
    fun `blank and unchanged translations preserve original comment instances`() {
        val translated = applyCommentTranslations(
            comments,
            listOf("  ${comments[0].text}  ", "   "),
        )

        assertSame(comments[0], translated[0])
        assertSame(comments[1], translated[1])
    }
}

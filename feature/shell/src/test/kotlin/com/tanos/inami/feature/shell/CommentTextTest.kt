package com.tanos.inami.feature.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentTextTest {
    @Test
    fun `formatting tags are hidden and retain nested styles`() {
        val parsed = parseCommentText("<b>Bold <i>and italic</i></b> <s>gone</s>")

        assertEquals("Bold and italic gone", parsed.text)
        assertSpan(parsed, "Bold and italic", CommentSpanStyle.BOLD)
        assertSpan(parsed, "and italic", CommentSpanStyle.ITALIC)
        assertSpan(parsed, "gone", CommentSpanStyle.STRIKETHROUGH)
    }

    @Test
    fun `plain timestamps support minute and hour forms`() {
        val parsed = parseCommentText("Intro 0:00, chorus 12:34, finale 1:02:03")

        assertEquals(
            listOf(0L, 754_000L, 3_723_000L),
            parsed.timestamps.map(CommentTimestamp::positionMs),
        )
    }

    @Test
    fun `anchor timestamp uses href seconds and bolds visible text`() {
        val parsed = parseCommentText(
            "Jump to <a href=\"https://www.youtube.com/watch?v=id&amp;t=83s\"><i>this part</i></a>",
        )

        assertEquals("Jump to this part", parsed.text)
        assertEquals(83_000L, parsed.timestamps.single().positionMs)
        assertSpan(parsed, "this part", CommentSpanStyle.BOLD)
        assertSpan(parsed, "this part", CommentSpanStyle.ITALIC)
    }

    @Test
    fun `anchor timestamp accepts bare, second, minute and hour forms`() {
        assertEquals(83_000L, onlyTimestamp("<a href=\"https://youtu.be/id?t=83\">go</a>"))
        assertEquals(83_000L, onlyTimestamp("<a href=\"https://youtu.be/id?t=83s\">go</a>"))
        assertEquals(83_000L, onlyTimestamp("<a href=\"https://youtu.be/id?t=1m23s\">go</a>"))
        assertEquals(3_723_000L, onlyTimestamp("<a href=\"https://youtu.be/id?t=1h2m3s\">go</a>"))
    }

    private fun onlyTimestamp(source: String): Long = parseCommentText(source).timestamps.single().positionMs

    @Test
    fun `unsupported tags are hidden and entities are decoded`() {
        val parsed = parseCommentText("A<br>B <mark>rock &amp; roll</mark> &#33;")

        assertEquals("A\nB rock & roll !", parsed.text)
        assertTrue(parsed.spans.isEmpty())
    }

    private fun assertSpan(parsed: ParsedCommentText, text: String, style: CommentSpanStyle) {
        assertTrue(parsed.spans.any { span ->
            span.style == style && parsed.text.substring(span.start, span.end) == text
        })
    }
}

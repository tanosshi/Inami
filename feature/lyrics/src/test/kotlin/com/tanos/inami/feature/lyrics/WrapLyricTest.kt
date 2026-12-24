package com.tanos.inami.feature.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class WrapLyricTest {
    @Test
    fun `a break takes the place of its space and moves nothing`() {
        val text = "We're gonna party like we don't wanna die tonight"
        val start = text.indexOf("wanna")
        val wrapped = wrapLyric(text, listOf(start))

        assertEquals("We're gonna party like we don't\nwanna die tonight", wrapped.text)
        assertEquals(start, wrapped.offsetOf(start))
    }

    @Test
    fun `breaks inside unspaced text shift the letters after them`() {
        val text = "夜空に咲く花火"
        val wrapped = wrapLyric(text, listOf(3, 5))

        assertEquals("夜空に\n咲く\n花火", wrapped.text)
        text.indices.forEach { assertEquals(text[it], wrapped.text[wrapped.offsetOf(it)]) }
    }

    @Test
    fun `written breaks and out of range rows are left alone`() {
        assertEquals("one\ntwo", wrapLyric("one\ntwo", listOf(4)).text)
        assertEquals("one", wrapLyric("one", listOf(0, 3)).text)
    }
}

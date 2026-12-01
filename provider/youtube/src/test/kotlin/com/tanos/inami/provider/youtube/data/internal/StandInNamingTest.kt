package com.tanos.inami.provider.youtube.data.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StandInNamingTest {

    @Test
    fun `reads the act before a quoted song`() {
        assertEquals("TWICE", actNamedIn("TWICE \"Strategy (feat. Megan Thee Stallion)\" M/V", "Strategy"))
        assertEquals("ILLIT", actNamedIn("ILLIT (아일릿) 'Magnetic' Official MV", "Magnetic"))
    }

    @Test
    fun `reads the act before a separated song`() {
        assertEquals("Ashley Tisdale", actNamedIn("Ashley Tisdale - Kiss the Girl (Official Video)", "Kiss the Girl"))
    }

    @Test
    fun `a title about another song lends no act`() {
        assertNull(actNamedIn("TWICE \"FANCY\" M/V", "Strategy"))
    }

    @Test
    fun `a title with nothing before the song gives no hint`() {
        assertNull(actNamedIn("Strategy (Official Audio)", "Strategy"))
        assertNull(actNamedIn("Strategy - TWICE", "Strategy"))
    }
}

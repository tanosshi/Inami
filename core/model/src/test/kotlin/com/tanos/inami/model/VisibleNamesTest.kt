package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VisibleNamesTest {

    @Test
    fun `a name of invisible characters is no name`() {
        assertNull("ㅤ".visibleTextOrNull())
        assertNull("​ ⠀ﾠ".visibleTextOrNull())
    }

    @Test
    fun `visible names keep their letters and lose the invisible ones`() {
        assertEquals("TWICE", "TWICE​".visibleTextOrNull())
        assertEquals("아일릿", "아일릿".visibleTextOrNull())
    }
}

package com.tanos.inami.feature.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ExclusionRowsTest {
    private val library = listOf("Air", "Aira", "Muse")

    @Test
    fun `ticked names stay visible and names already left out are gone`() {
        val rows = exclusionRows(library, "air", excluded = setOf("air"), picked = listOf("Muse"))
        assertEquals(listOf("Muse", "Aira"), rows.map { it.name })
    }

    @Test
    fun `a name the library does not know can be typed`() {
        val rows = exclusionRows(library, " Nobody ", emptySet(), emptyList())
        assertEquals(listOf(ExclusionRow("Nobody", typed = true)), rows)
        assertEquals(1, exclusionRows(library, "MUSE", emptySet(), emptyList()).size)
    }
}

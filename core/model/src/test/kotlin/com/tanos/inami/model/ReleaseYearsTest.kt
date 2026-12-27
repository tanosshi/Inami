package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseYearsTest {
    @Test
    fun `a decade means all its years until some are picked`() {
        val nineties = ReleaseYears().toggleDecade(1990)
        assertTrue(nineties.matches(1990) && nineties.matches(1999))
        assertFalse(nineties.matches(2000) || nineties.matches(null))

        val picked = nineties.toggleDecade(2010).toggleYear(1994)
        assertTrue(picked.matches(1994) && picked.matches(2016))
        assertFalse(picked.matches(1995))
        assertEquals("(y IN (1994) OR y BETWEEN 2010 AND 2019)", picked.sql("y"))
    }

    @Test
    fun `dropping a decade drops its picked years`() {
        val back = ReleaseYears().toggleDecade(1990).toggleYear(1994).toggleDecade(1990)
        assertTrue(back.isEmpty && back.years.isEmpty() && back.matches(1850))
        assertNull(back.sql("y"))
    }

    @Test
    fun `years that can't be right count as no year`() {
        val none = ReleaseYears().toggleDecade(ReleaseYears.UNKNOWN)
        assertTrue(none.matches(0) && none.matches(null) && none.matches(99) && none.matches(20_160_101))
        assertFalse(none.matches(2016))
        assertEquals("(COALESCE(y, 0) NOT BETWEEN 1000 AND 9999)", none.sql("y"))
    }
}

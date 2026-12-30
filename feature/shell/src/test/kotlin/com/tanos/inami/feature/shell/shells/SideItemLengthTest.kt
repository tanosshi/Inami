package com.tanos.inami.feature.shell.shells

import org.junit.Assert.assertEquals
import org.junit.Test

class SideItemLengthTest {

    private fun length(count: Int, needed: Int = 110, viewport: Int = 560) =
        sideItemLength(viewport = viewport, count = count, needed = needed, min = 72, max = 168)

    @Test
    fun `tabs share the height`() = assertEquals(112, length(count = 5))

    @Test
    fun `two tabs do not grow into panels`() = assertEquals(168, length(count = 2))

    @Test
    fun `a name is never cut to make every tab fit`() = assertEquals(110, length(count = 9))

    @Test
    fun `short names keep a touchable length`() = assertEquals(72, length(count = 9, needed = 40))
}

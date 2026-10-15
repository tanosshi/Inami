package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HomeLayoutTest {

    @Test
    fun `default layout lists every section once in default order`() {
        val ordered = HomeLayout().ordered.map(HomeSectionSetting::section)

        assertEquals(HomeLayout.DEFAULT_SECTIONS.map(HomeSectionSetting::section), ordered)
        assertEquals(HomeSection.entries.toSet(), ordered.toSet())
    }

    @Test
    fun `sections added in an update land after their default neighbour, not at the bottom`() {
        val saved = HomeLayout.DEFAULT_SECTIONS
            .filterNot { it.section == HomeSection.ON_THIS_DAY || it.section == HomeSection.REDISCOVER }
            .reversed()

        val ordered = HomeLayout(sections = saved).ordered.map(HomeSectionSetting::section)

        assertEquals(ordered.indexOf(HomeSection.NEW_RELEASES) + 1, ordered.indexOf(HomeSection.ON_THIS_DAY))
        assertEquals(ordered.indexOf(HomeSection.MADE_FOR_YOU) + 1, ordered.indexOf(HomeSection.REDISCOVER))
        assertEquals(HomeSection.LAST_FM, ordered.first())
    }

    @Test
    fun `saved visibility and order are kept`() {
        val saved = listOf(
            HomeSectionSetting(HomeSection.RECENTLY_ADDED, visible = false),
            HomeSectionSetting(HomeSection.SHORTCUTS),
        )

        val layout = HomeLayout(sections = saved)

        assertEquals(HomeSection.RECENTLY_ADDED, layout.ordered.first().section)
        assertFalse(layout.isVisible(HomeSection.RECENTLY_ADDED))
        assertEquals(HomeSection.entries.size, layout.ordered.size)
    }
}

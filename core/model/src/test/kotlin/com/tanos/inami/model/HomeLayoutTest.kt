package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import kotlinx.serialization.json.Json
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
            .filterNot { it.section == HomeSection.ON_THIS_DAY || it.section == HomeSection.SPEED_DIAL }
            .reversed()

        val ordered = HomeLayout(sections = saved).ordered.map(HomeSectionSetting::section)

        assertEquals(ordered.indexOf(HomeSection.NEW_RELEASES) + 1, ordered.indexOf(HomeSection.ON_THIS_DAY))
        assertEquals(ordered.indexOf(HomeSection.MADE_FOR_YOU) + 1, ordered.indexOf(HomeSection.SPEED_DIAL))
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

    @Test
    fun `a saved layout with a removed section still loads`() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        val saved = """{"sections":[{"section":"REDISCOVER","visible":true},{"section":"RECENTLY_ADDED","visible":false}],"showPlaceholders":false}"""

        val layout = json.decodeFromString<HomeLayout>(saved)

        assertEquals(listOf(HomeSectionSetting(HomeSection.RECENTLY_ADDED, visible = false)), layout.sections)
    }

    @Test
    fun `the style is saved, survives a reset, and an unknown one falls back to standard`() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }
        val layout = HomeLayout(style = HomeStyle.TITLE).withVisible(HomeSection.SHORTCUTS, false)

        assertEquals(layout, json.decodeFromString<HomeLayout>(json.encodeToString(HomeLayout.serializer(), layout)))
        assertEquals(HomeStyle.TITLE, layout.reset().style)
        assertEquals(HomeStyle.STANDARD, json.decodeFromString<HomeLayout>("""{"style":"FROM_A_LATER_VERSION"}""").style)
        assertEquals(HomeStyle.STANDARD, json.decodeFromString<HomeLayout>("{}").style)
    }

    @Test
    fun `a section moves next to the one people see, past what is hidden between them`() {
        val layout = HomeLayout()
            .withVisible(HomeSection.TOP_ARTISTS, true)
            .withVisible(HomeSection.YOUR_TASTE, false)
        val shown = layout.ordered.filter { it.visible }.map { it.section }
        val below = shown[shown.indexOf(HomeSection.TOP_ARTISTS) + 1]

        val down = layout.moved(HomeSection.TOP_ARTISTS, below, after = true)
        val order = down.ordered.map { it.section }
        assertEquals(order.indexOf(below) + 1, order.indexOf(HomeSection.TOP_ARTISTS))
        assertEquals(HomeSection.entries.size, order.distinct().size)
        assertFalse(down.isVisible(HomeSection.YOUR_TASTE))

        val back = down.moved(HomeSection.TOP_ARTISTS, below, after = false).ordered.map { it.section }
        assertEquals(back.indexOf(below) - 1, back.indexOf(HomeSection.TOP_ARTISTS))
        assertEquals(layout, layout.moved(HomeSection.TOP_ARTISTS, HomeSection.TOP_ARTISTS, after = true))
    }

    @Test
    fun `hiding and showing a section keeps its place`() {
        val before = HomeLayout().ordered

        val after = HomeLayout().withVisible(HomeSection.SPEED_DIAL, false).withVisible(HomeSection.SPEED_DIAL, true)

        assertEquals(before, after.ordered)
    }
}

package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpressiveStyleTest {

    private val layouts = ExpressiveLayout.entries - ExpressiveLayout.NONE

    @Test
    fun `every layout has a preset right after lyrics first`() {
        val start = PlayerLookPreset.LYRICS_FIRST.ordinal + 1
        val presets = PlayerLookPreset.entries.subList(start, start + layouts.size)
        assertEquals(layouts.map { it.name }, presets.map { it.name })
        presets.forEach { preset ->
            val applied = preset.applyTo(AppSettings())
            assertEquals(ExpressiveLayout.valueOf(preset.name), applied.playerStyle.expressive.layout)
            assertTrue(applied.playerStyle.isExpressive)
        }
    }

    @Test
    fun `other presets leave the expressive layout`() {
        val cookie = PlayerLookPreset.COOKIE.applyTo(AppSettings())
        PlayerLookPreset.entries.filter { !it.isVendor && ExpressiveLayout.entries.none { layout -> layout.name == it.name } }.forEach {
            assertFalse(it.name, it.applyTo(cookie).playerStyle.isExpressive)
        }
    }

    @Test
    fun `moving sections keeps every one exactly once`() {
        layouts.forEach { layout ->
            val style = ExpressiveStyle(layout)
            val moved = style.withSections(layout.sections.reversed())
            assertEquals(layout.sections.reversed(), moved.sections)
            assertEquals(style, moved.withSections(layout.sections))
        }
    }

    @Test
    fun `an order from another layout or a damaged one is repaired`() {
        val style = ExpressiveStyle(
            layout = ExpressiveLayout.QUEUE_DECK,
            sectionOrder = listOf(ExpressiveSection.ACTIONS, ExpressiveSection.DETAILS, ExpressiveSection.ACTIONS),
        )
        val expected = listOf(ExpressiveSection.ACTIONS, ExpressiveSection.PICTURE, ExpressiveSection.UP_NEXT)
        assertEquals(expected, style.sections)
        assertEquals(expected, style.normalized().sectionOrder)
    }

    @Test
    fun `numbers outside their range are pulled back in`() {
        val style = ExpressiveStyle(ExpressiveLayout.SOUND_BARS, barCount = 900, pictureSizePercent = 1, textSizePercent = 500, controlSizePercent = 0)
            .normalized()
        assertEquals(SOUND_BARS_RANGE.last, style.barCount)
        assertEquals(EXPRESSIVE_PICTURE_RANGE.first, style.pictureSizePercent)
        assertEquals(EXPRESSIVE_TEXT_RANGE.last, style.textSizePercent)
        assertEquals(EXPRESSIVE_CONTROL_RANGE.first, style.controlSizePercent)
    }

    @Test
    fun `a changed layout is custom, can be reset and survives saving`() {
        val ring = PlayerLookPreset.RING.applyTo(AppSettings())
        val changed = ring.toPlayerLook().let {
            it.copy(playerStyle = it.playerStyle.copy(expressive = it.playerStyle.expressive.copy(shape = ExpressiveShape.CLOVER, mirrored = true)))
        }
        assertNull(PlayerLookPreset.detect(ring.withPlayerLook(changed)))
        assertFalse(changed.sectionIsDefault(PlayerLookArea.LAYOUT))
        assertEquals(ring.toPlayerLook(), changed.resetArea(PlayerLookArea.LAYOUT))
        assertTrue(ring.toPlayerLook().sectionIsDefault(PlayerLookArea.LAYOUT))
        assertNotEquals(null, changed.changeFrom(ring.toPlayerLook()))
        val file = PlayerLookFile.encode(SavedPlayerLook(id = "r", name = "Ring", look = changed))
        assertEquals(changed, PlayerLookFile.decode(file)?.look)
    }
}

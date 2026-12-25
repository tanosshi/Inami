package com.tanos.inami.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CornersTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `the theme decides until something is chosen`() {
        assertTrue(CornerSettings().isStandard)
        CornerPart.entries.forEach { assertNull(it.name, CornerSettings().radius(it)) }
        assertEquals(CornerStyle.STANDARD, CornerSettings().style)
    }

    @Test
    fun `one value moves every part in proportion and never past its limit`() {
        CornerPart.entries.forEach { part ->
            assertEquals(part.name, 0, CornerSettings(general = 0).radius(part))
            assertEquals(part.name, part.standard, CornerSettings(general = CornerSettings.STANDARD).radius(part))
            val radii = (0..CornerSettings.LARGEST).map { CornerSettings(general = it).radius(part)!! }
            assertEquals(part.name, radii.sorted(), radii)
            assertTrue(part.name, radii.all { it in 0..part.largest })
        }
    }

    @Test
    fun `a part of its own stays put while the rest moves`() {
        val mine = CornerSettings(general = 0).with(CornerPart.MINI_PLAYER, 40)
        assertEquals(40, mine.radius(CornerPart.MINI_PLAYER))
        assertEquals(0, mine.radius(CornerPart.CARD))
        assertEquals(40, mine.copy(general = 48).radius(CornerPart.MINI_PLAYER))
        assertFalse(mine.isStandard)
        assertEquals(CornerSettings(general = 0), mine.with(CornerPart.MINI_PLAYER, null))
        assertEquals(CornerPart.BUTTON.largest, mine.with(CornerPart.BUTTON, 500).radius(CornerPart.BUTTON))
    }

    @Test
    fun `parts survive being written down`() {
        val own = CornerPart.entries.associateWith { it.largest / 2 }
        assertEquals(own, CornerSettings.decodeOwn(CornerSettings.encodeOwn(own)))
        assertEquals(emptyMap<CornerPart, Int>(), CornerSettings.decodeOwn(null))
        assertEquals(
            mapOf(CornerPart.CARD to 12, CornerPart.MENU to CornerPart.MENU.largest),
            CornerSettings.decodeOwn("CARD=12,HOLOGRAM=9,MENU=900,CHIP=round,,=4"),
        )
    }

    @Test
    fun `a backup from a version with other parts still opens`() {
        val settings = json.decodeFromString<AppSettings>("""{"cornerRadiusDp":8,"cornerOverrides":"CARD=12,HOLOGRAM=9"}""")
        assertEquals(CornerSettings(8, mapOf(CornerPart.CARD to 12)), settings.corners)
        val written = AppSettings(cornerOverrides = mapOf(CornerPart.SHEET to 4))
        assertEquals(written, json.decodeFromString<AppSettings>(json.encodeToString(AppSettings.serializer(), written)))
    }
}

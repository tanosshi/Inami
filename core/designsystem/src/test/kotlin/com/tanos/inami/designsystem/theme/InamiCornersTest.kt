package com.tanos.inami.designsystem.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.CornerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class InamiCornersTest {
    private val theme = InamiShapes.Default

    private fun corners(general: Int? = null, vararg own: Pair<CornerPart, Int>) = InamiCorners(CornerSettings(general, own.toMap()), theme)

    @Test
    fun `nothing changes for anyone who never opened the corners`() {
        val standard = corners()
        assertSame(theme, standard.material)
        assertSame(theme, standard.cards)
        assertEquals(theme.medium, standard.shape(CornerPart.LIST_COVER))
        assertEquals(theme.extraLarge, standard.shape(CornerPart.DIALOG))
        assertEquals(CircleShape, standard.shape(CornerPart.BUTTON))
        assertEquals(CircleShape, standard.shape(CornerPart.BADGE))
        assertTrue(standard.hasRoundButtons)
    }

    @Test
    fun `sharp leaves no round corner behind`() {
        val sharp = corners(general = 0)
        CornerPart.entries.forEach { assertEquals(it.name, RoundedCornerShape(0.dp), sharp.shape(it)) }
        with(sharp.material) {
            listOf(extraSmall, small, medium, large, extraLarge, largeIncreased, extraLargeIncreased, extraExtraLarge)
                .forEach { assertEquals(RoundedCornerShape(0.dp), it) }
        }
        assertEquals(0.dp, sharp.card(48.dp))
    }

    @Test
    fun `one part moves alone`() {
        val mine = corners(null, CornerPart.MINI_PLAYER to 40)
        assertEquals(40.dp, mine.radius(CornerPart.MINI_PLAYER, 16.dp))
        assertSame(theme, mine.cards)
        assertEquals(theme.extraLarge, mine.material.extraLarge)
        assertEquals(theme.large, mine.material.large)
    }

    @Test
    fun `cards keep their sizes next to each other`() {
        val cards = corners(null, CornerPart.CARD to 14)
        assertEquals(14.dp, cards.card(28.dp))
        assertEquals(6.dp, cards.card(12.dp))
        assertEquals(RoundedCornerShape(10.dp), cards.cards.medium)
        assertEquals(48.dp, corners(null, CornerPart.CARD to 48).card(48.dp))
    }

    @Test
    fun `a pressed or chosen button never looks like a resting one`() {
        (0 until CornerPart.BUTTON.largest).forEach { radius ->
            val corners = corners(null, CornerPart.BUTTON to radius)
            assertNotEquals("pressed at $radius", radius.dp, corners.pressedButton)
            if (radius > 0) assertNotEquals("chosen at $radius", radius.dp, corners.checkedButton)
        }
        assertEquals(12.dp, corners(null, CornerPart.GROUP_INNER to 4).pressedRow(20.dp))
        assertEquals(20.dp, corners().pressedRow(20.dp))
    }
}

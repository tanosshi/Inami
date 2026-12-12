package com.tanos.inami.feature.shell.settings

import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerLookSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLookPlacementTest {

    private val defaults = PlayerLookSnapshot()

    @Test
    fun `dropping a hidden action beside play turns it on and takes the free side`() {
        val freed = defaults.withActionEnabled(PlayerCustomAction.REPEAT, false)
        val placed = freed.withPosition(PlayerCustomAction.SLEEP_TIMER, PlayerActionPosition.TRANSPORT_START, preferFreeSide = true)
        assertTrue(placed.isActionOn(PlayerCustomAction.SLEEP_TIMER))
        assertEquals(PlayerActionPosition.TRANSPORT_END, placed.effectivePositionOf(PlayerCustomAction.SLEEP_TIMER))
        assertEquals(PlayerActionPosition.TRANSPORT_START, placed.effectivePositionOf(PlayerCustomAction.SHUFFLE))
    }

    @Test
    fun `an explicit side displaces only its visible occupant to the bottom`() {
        val placed = defaults.withPosition(PlayerCustomAction.SLEEP_TIMER, PlayerActionPosition.TRANSPORT_START)
        assertEquals(PlayerActionPosition.TRANSPORT_START, placed.effectivePositionOf(PlayerCustomAction.SLEEP_TIMER))
        assertEquals(PlayerActionPosition.BOTTOM, placed.effectivePositionOf(PlayerCustomAction.SHUFFLE))
        assertEquals(PlayerActionPosition.TRANSPORT_END, placed.effectivePositionOf(PlayerCustomAction.REPEAT))
    }

    @Test
    fun `a hidden occupant is never displaced`() {
        val hiddenShuffle = defaults.withActionEnabled(PlayerCustomAction.SHUFFLE, false)
        val placed = hiddenShuffle.withPosition(PlayerCustomAction.LIKE, PlayerActionPosition.TRANSPORT_START)
        assertEquals(PlayerActionPosition.TRANSPORT_START, placed.positionOf(PlayerCustomAction.SHUFFLE))
        assertFalse(placed.isActionOn(PlayerCustomAction.SHUFFLE))
    }

    @Test
    fun `off keeps the last place and showing again restores it`() {
        val moved = defaults.withPosition(PlayerCustomAction.LIKE, PlayerActionPosition.BOTTOM)
        val off = moved.withPosition(PlayerCustomAction.LIKE, PlayerActionPosition.HIDDEN)
        assertEquals(PlayerActionPosition.HIDDEN, off.effectivePositionOf(PlayerCustomAction.LIKE))
        val back = off.withActionEnabled(PlayerCustomAction.LIKE, true)
        assertEquals(PlayerActionPosition.BOTTOM, back.effectivePositionOf(PlayerCustomAction.LIKE))
    }

    @Test
    fun `showing an action stored as hidden picks a real place`() {
        val comments = defaults.withActionEnabled(PlayerCustomAction.COMMENTS, true)
        assertTrue(comments.isActionOn(PlayerCustomAction.COMMENTS))
        assertTrue(comments.effectivePositionOf(PlayerCustomAction.COMMENTS) != PlayerActionPosition.HIDDEN)
    }

    @Test
    fun `both title sides share one board row`() {
        val left = defaults.withPosition(PlayerCustomAction.LIKE, PlayerActionPosition.TRACK_INFO_START)
        assertEquals(PlayerActionPosition.TRACK_INFO, left.effectivePositionOf(PlayerCustomAction.LIKE).boardSlot())
        assertEquals(PlayerActionPosition.TRANSPORT_START, PlayerActionPosition.TRANSPORT_END.boardSlot())
    }
}

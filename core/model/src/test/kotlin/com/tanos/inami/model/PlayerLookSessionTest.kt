package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLookSessionTest {

    private val defaults = PlayerLookSnapshot()

    private fun session(): PlayerLookSession = PlayerLookSession.startingAt(defaults)

    private fun PlayerLookSnapshot.withRadius(value: Int) =
        copy(playerPlayButtonCornerRadiusDp = value)

    private fun PlayerLookSnapshot.withOtherRadius() =
        withRadius(playerPlayButtonCornerRadiusDp + 1)

    private fun PlayerLookSnapshot.withRemaining(on: Boolean) =
        copy(playerStyle = playerStyle.copy(remainingTime = on))

    @Test
    fun `a fresh session is clean and has nothing to undo`() {
        val session = session()
        assertFalse(session.edited)
        assertFalse(session.canUndo)
        assertEquals(defaults, session.look)
    }

    @Test
    fun `undo walks back every small edit exactly`() {
        val first = session().edit { it.withOtherRadius() }
        val second = first.edit { it.withRemaining(true) }
        val third = second.edit { it.copy(playerShowDragHandle = !defaults.playerShowDragHandle) }

        assertTrue(third.edited)
        assertEquals(3, third.history.size)

        val backTwo = third.undo().undo()
        assertEquals(first.look, backTwo.look)
        assertEquals(1, backTwo.history.size)

        val backAll = backTwo.undo()
        assertEquals(defaults, backAll.look)
        assertFalse(backAll.canUndo)
        assertFalse(backAll.edited)
    }

    @Test
    fun `undo past the first edit changes nothing`() {
        val session = session().edit { it.withOtherRadius() }
        val undone = session.undo().undo()
        assertEquals(defaults, undone.look)
        assertEquals(undone, undone.undo())
    }

    @Test
    fun `an edit that changes nothing adds no history`() {
        val session = session().edit { it }
        assertFalse(session.canUndo)
        assertFalse(session.edited)
    }

    @Test
    fun `a drag coalesces into one history entry`() {
        var session = session()
        for (value in 10..30) {
            session = session.edit(key = "play-radius") { it.withRadius(value) }
        }

        assertEquals(1, session.history.size)
        assertEquals(30, session.look.playerPlayButtonCornerRadiusDp)

        val undone = session.undo()
        assertEquals(defaults, undone.look)
        assertFalse(undone.canUndo)
    }

    @Test
    fun `a different drag after the first starts a new entry`() {
        val dragged = session()
            .edit(key = "play-radius") { it.withRadius(20) }
            .edit(key = "play-radius") { it.withRadius(28) }
        val other = dragged.edit(key = "one-line-scale") { it.copy(playerOneLineLyricsFontScalePercent = 120) }

        assertEquals(2, other.history.size)
        assertEquals(dragged.look, other.undo().look)
        assertEquals(defaults, other.undo().undo().look)
    }

    @Test
    fun `a plain edit after a drag is its own entry`() {
        val session = session()
            .edit(key = "play-radius") { it.withRadius(20) }
            .edit { it.withRemaining(true) }

        assertEquals(2, session.history.size)
    }

    @Test
    fun `history keeps the newest ten and drops the oldest`() {
        var session = session()
        for (radius in 1..12) {
            session = session.edit { it.withRadius(radius) }
        }

        assertEquals(PlayerLookSession.MAX_HISTORY, session.history.size)
        assertEquals(defaults.withRadius(2), session.history.first())
        assertEquals(defaults.withRadius(11), session.history.last())
        assertEquals(defaults.withRadius(12), session.look)

        var undoable = session
        repeat(PlayerLookSession.MAX_HISTORY) { undoable = undoable.undo() }

        assertEquals(defaults.withRadius(2), undoable.look)
        assertFalse(undoable.canUndo)
    }

    @Test
    fun `revert returns to the applied look and stays clean`() {
        val applied = defaults.withRadius(defaults.playerPlayButtonCornerRadiusDp + 8)
        val edited = PlayerLookSession.startingAt(applied)
            .edit { it.withRemaining(true) }
            .edit { it.copy(playerShowDragHandle = false) }

        val reverted = edited.revert()
        assertEquals(applied, reverted.look)
        assertFalse(reverted.edited)
        assertTrue(reverted.canUndo)

        val backToEdited = reverted.undo()
        assertEquals(edited.look, backToEdited.look)
        assertTrue(backToEdited.edited)
    }

    @Test
    fun `revert without an applied look returns to the look before the first edit`() {
        val start = defaults.withOtherRadius()
        val edited = PlayerLookSession(look = start).edit { it.withRadius(start.playerPlayButtonCornerRadiusDp + 6) }
        val reverted = edited.revert()
        assertEquals(start, reverted.look)
        assertFalse(reverted.edited)

        val untouched = PlayerLookSession(look = start)
        assertEquals(untouched, untouched.revert())
    }

    @Test
    fun `restartedAt forgets the previous session`() {
        val edited = session().edit { it.withOtherRadius() }
        val restarted = edited.restartedAt(defaults.withRemaining(true))
        assertFalse(restarted.canUndo)
        assertFalse(restarted.edited)
        assertTrue(restarted.look.playerStyle.remainingTime)
    }

    @Test
    fun `every field reads as default on a fresh look`() {
        val notDefault = PlayerLookField.entries.filterNot { defaults.fieldIsDefault(it) }
        assertEquals(emptyList<PlayerLookField>(), notDefault)
    }

    @Test
    fun `vendor and layout fields report their own changes`() {
        val otherPreset = PlayerLookSnapshot().uiPreset.let { current ->
            UiPreset.entries.first { it != current }
        }
        val otherLayout = PlayerLookSnapshot().defaultPlayerLayout.let { current ->
            DefaultPlayerLayout.entries.first { it != current }
        }
        val otherSpeed = PlayerLookSnapshot().vendorAnimationSpeed.let { current ->
            AnimationSpeed.entries.first { it != current }
        }
        val changed = defaults.copy(
            uiPreset = otherPreset,
            defaultPlayerLayout = otherLayout,
            vendorAnimationSpeed = otherSpeed,
            discodShrinkCoverOnPause = !defaults.discodShrinkCoverOnPause,
        )


        assertFalse(changed.fieldIsDefault(PlayerLookField.UI_PRESET))
        assertFalse(changed.fieldIsDefault(PlayerLookField.DEFAULT_PLAYER_LAYOUT))
        assertFalse(changed.fieldIsDefault(PlayerLookField.VENDOR_ANIMATION_SPEED))
        assertFalse(changed.fieldIsDefault(PlayerLookField.DISCOD_SHRINK_COVER))
        assertTrue(changed.fieldIsDefault(PlayerLookField.COVER_STYLE))
    }

    @Test
    fun `a section is default only while every field in it is`() {
        PlayerLookArea.entries.forEach { area ->
            assertTrue("$area should start default", defaults.sectionIsDefault(area))
        }

        val progress = defaults.copy(progressBarStyle = ProgressBarStyle.entries.first {
            it != defaults.progressBarStyle
        })

        assertFalse(progress.sectionIsDefault(PlayerLookArea.PROGRESS))
        PlayerLookArea.entries.filterNot { it == PlayerLookArea.PROGRESS }.forEach { area ->
            assertTrue("$area should stay default", progress.sectionIsDefault(area))
        }

        val vendor = defaults.copy(discodShrinkCoverOnPause = !defaults.discodShrinkCoverOnPause)
        assertFalse(vendor.sectionIsDefault(PlayerLookArea.OPTIONS))
        assertTrue(vendor.sectionIsDefault(PlayerLookArea.CONTROLS))
    }

    @Test
    fun `fields are grouped exactly once`() {
        val grouped = PlayerLookArea.entries.flatMap { PlayerLookField.of(it) }
        assertEquals(PlayerLookField.entries.size, grouped.size)
        assertEquals(PlayerLookField.entries.toSet(), grouped.toSet())
    }
}

package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLookIntegrityTest {

    private val defaults = PlayerLookSnapshot()

    private val placements: List<(PlayerLookSnapshot, PlayerActionPosition) -> PlayerLookSnapshot> = listOf(
        { s, p -> s.copy(playerLikePosition = p) },
        { s, p -> s.copy(playerSleepTimerPosition = p) },
        { s, p -> s.copy(playerLyricsPosition = p) },
        { s, p -> s.copy(playerQueuePosition = p) },
        { s, p -> s.copy(playerShufflePosition = p) },
        { s, p -> s.copy(playerRepeatPosition = p) },
        { s, p -> s.copy(playerCommentsPosition = p) },
        { s, p -> s.copy(playerAmbiencePosition = p) },
    )

    @Test
    fun `every placement-only change gets an undo label`() {
        placements.forEach { place ->
            PlayerActionPosition.entries.forEach { position ->
                val moved = place(defaults, position)
                if (moved != defaults) assertNotNull("$position", moved.changeFrom(defaults))
            }
        }
    }

    @Test
    fun `lyric line position is tracked and reset with details`() {
        val other = LyricLinePosition.entries.first { it != defaults.playerStyle.lyricLinePosition }
        val moved = defaults.copy(playerStyle = defaults.playerStyle.copy(lyricLinePosition = other))
        assertNotNull(moved.changeFrom(defaults))
        assertTrue(!moved.sectionIsDefault(PlayerLookArea.DETAILS))
        assertEquals(defaults, moved.resetArea(PlayerLookArea.DETAILS))
    }

    @Test
    fun `the speed note is tracked and reset with the top bar`() {
        listOf(
            defaults.playerStyle.copy(showSpeedNote = false),
            defaults.playerStyle.copy(speedNoteInPill = false),
        ).forEach { style ->
            val changed = defaults.copy(playerStyle = style)
            assertNotNull(changed.changeFrom(defaults))
            assertTrue(!changed.sectionIsDefault(PlayerLookArea.TOP_BAR))
            assertEquals(defaults, changed.resetArea(PlayerLookArea.TOP_BAR))
        }
    }

    @Test
    fun `the turning cover is tracked, kept in range and reset with the cover`() {
        listOf(
            CoverSpin(enabled = true),
            CoverSpin(part = CoverSpinPart.SHAPE),
            CoverSpin(turnsPerMinute = 20),
            CoverSpin(onPause = CoverSpinOnPause.KEEP_TURNING),
            CoverSpin(direction = CoverSpinDirection.COUNTERCLOCKWISE),
        ).forEach { spin ->
            val changed = defaults.copy(playerStyle = defaults.playerStyle.copy(coverSpin = spin))
            assertNotNull("$spin", changed.changeFrom(defaults))
            assertTrue(!changed.sectionIsDefault(PlayerLookArea.COVER))
            assertEquals(defaults, changed.resetArea(PlayerLookArea.COVER))
        }
        val wild = defaults.copy(playerStyle = defaults.playerStyle.copy(coverSpin = CoverSpin(turnsPerMinute = 900)))
        assertEquals(COVER_TURNS_PER_MINUTE_RANGE.last, wild.normalized().playerStyle.coverSpin.turnsPerMinute)
    }

    @Test
    fun `a shape turns only where that shows and fits`() {
        val shape = PlayerStyle(coverSpin = CoverSpin(enabled = true, part = CoverSpinPart.SHAPE))
        fun with(layout: ExpressiveLayout, look: ExpressiveShape = ExpressiveShape.AUTO) =
            shape.copy(expressive = ExpressiveStyle(layout = layout, shape = look))
        assertEquals(CoverSpinPart.SHAPE, shape.copy(coverShape = PlayerCoverShape.ROUNDED).turningPart)
        assertEquals(CoverSpinPart.COVER, shape.copy(coverShape = PlayerCoverShape.CIRCLE).turningPart)
        assertEquals(CoverSpinPart.SHAPE, with(ExpressiveLayout.COOKIE).turningPart)
        assertEquals(CoverShapeLimit.ROUND, with(ExpressiveLayout.RING).coverShapeLimit)
        assertEquals(CoverSpinPart.SHAPE, with(ExpressiveLayout.RING, ExpressiveShape.CLOVER).turningPart)
        assertEquals(CoverShapeLimit.TALL, with(ExpressiveLayout.ARCH).coverShapeLimit)
    }

    @Test
    fun `resetting actions puts every action back in its factory place`() {
        val moved = defaults.copy(
            playerLikePosition = PlayerActionPosition.TRACK_INFO_START,
            playerShufflePosition = PlayerActionPosition.BOTTOM,
        )
        assertTrue(!moved.sectionIsDefault(PlayerLookArea.ACTIONS))
        assertEquals(defaults, moved.resetArea(PlayerLookArea.ACTIONS))
    }

    @Test
    fun `a multi-field change names its first field and counts the rest`() {
        val changed = defaults.copy(playerPlayButtonWide = true, playerCenterTrackInfo = true)
        val label = changed.changeFrom(defaults)
        assertNotNull(label)
        assertTrue(label!!.endsWith("+1 more"))
        assertNull(defaults.changeFrom(defaults))
    }

    @Test
    fun `resetting a vendor's options keeps the vendor`() {
        val vendor = defaults.copy(uiPreset = UiPreset.CLASSIC, discodShrinkCoverOnPause = !defaults.discodShrinkCoverOnPause)
        val reset = vendor.resetArea(PlayerLookArea.OPTIONS)
        assertEquals(UiPreset.CLASSIC, reset.uiPreset)
        assertTrue(reset.sectionIsDefault(PlayerLookArea.OPTIONS))
    }

    @Test
    fun `normalizing clamps every number and repairs the action order`() {
        val broken = defaults.copy(
            playerPlayButtonCornerRadiusDp = 87,
            playerPlayButtonPlayingRadiusDp = -4,
            playerOneLineLyricsFontScalePercent = 400,
            playerActionOrder = listOf(PlayerCustomAction.LIKE, PlayerCustomAction.LIKE, PlayerCustomAction.QUEUE),
            playerStyle = defaults.playerStyle.copy(blurPercent = -12, dimPercent = 130, coverFadePercent = 2, headerWeight = 40, headerScalePercent = 9),
        ).normalized()
        assertEquals(36, broken.playerPlayButtonCornerRadiusDp)
        assertEquals(0, broken.playerPlayButtonPlayingRadiusDp)
        assertEquals(160, broken.playerOneLineLyricsFontScalePercent)
        assertEquals(PlayerCustomAction.entries.toSet(), broken.playerActionOrder.toSet())
        assertEquals(PlayerCustomAction.entries.size, broken.playerActionOrder.size)
        assertEquals(PlayerCustomAction.LIKE, broken.playerActionOrder.first())
        assertEquals(0, broken.playerStyle.blurPercent)
        assertEquals(MAX_DIM_PERCENT, broken.playerStyle.dimPercent)
        assertEquals(10, broken.playerStyle.coverFadePercent)
        assertEquals(9, broken.playerStyle.headerWeight)
        assertEquals(70, broken.playerStyle.headerScalePercent)
        assertEquals(defaults, defaults.normalized())
    }

    @Test
    fun `importing rejects future versions and normalizes what it accepts`() {
        val saved = SavedPlayerLook(id = "a", name = "Mine", look = defaults.copy(playerPlayButtonCornerRadiusDp = 99))
        val text = PlayerLookFile.encode(saved)
        assertEquals(36, PlayerLookFile.decode(text)?.look?.playerPlayButtonCornerRadiusDp)
        assertNull(PlayerLookFile.decode(text.replace("\"version\": 1", "\"version\": 77")))
        assertNull(PlayerLookFile.decode("not json"))
    }
}

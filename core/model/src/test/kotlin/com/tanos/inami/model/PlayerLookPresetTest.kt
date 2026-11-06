package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerLookPresetTest {

    @Test
    fun `fresh install reads as the artwork first preset`() {
        assertEquals(PlayerLookPreset.ARTWORK_FIRST, PlayerLookPreset.detect(AppSettings()))
    }

    @Test
    fun `every preset is detected after applying it`() {
        PlayerLookPreset.entries.forEach { preset ->
            val applied = preset.applyTo(AppSettings())
            assertEquals(preset, PlayerLookPreset.detect(applied))
        }
    }

    @Test
    fun `applying a preset twice changes nothing`() {
        PlayerLookPreset.entries.forEach { preset ->
            val once = preset.applyTo(AppSettings())
            assertEquals(once, preset.applyTo(once))
        }
    }

    @Test
    fun `tweaking a preset reads as customised`() {
        val glass = PlayerLookPreset.GLASS.applyTo(AppSettings())
        val tweaked = glass.copy(playerStyle = glass.playerStyle.copy(showVolumeSlider = true))
        assertNull(PlayerLookPreset.detect(tweaked))
    }

    @Test
    fun `every Inami preset resets the lyric line size`() {
        val enlarged = AppSettings(playerOneLineLyricsFontScalePercent = 150)
        PlayerLookPreset.entries.filterNot { it.isVendor }.forEach { preset ->
            assertEquals(
                DEFAULT_PLAYER_ONE_LINE_LYRICS_FONT_SCALE_PERCENT,
                preset.applyTo(enlarged).playerOneLineLyricsFontScalePercent,
            )
        }
    }

    @Test
    fun `vendor presets only swap the player sheet`() {
        val glass = PlayerLookPreset.GLASS.applyTo(AppSettings())
        val classic = PlayerLookPreset.CLASSIC.applyTo(glass)
        assertEquals(UiPreset.CLASSIC, classic.uiPreset)
        assertEquals(glass.playerStyle, classic.playerStyle)
        assertEquals(PlayerLookPreset.CLASSIC, PlayerLookPreset.detect(classic))
        val back = PlayerLookPreset.ARTWORK_FIRST.applyTo(classic)
        assertEquals(UiPreset.DEFAULT, back.uiPreset)
        assertEquals(PlayerLookPreset.ARTWORK_FIRST, PlayerLookPreset.detect(back))
    }

    @Test
    fun `a vendor look with its progress bar changed reads as customised, like any other look`() {
        val discod = PlayerLookPreset.DISCOD.applyTo(AppSettings())
        assertNull(PlayerLookPreset.detect(discod.copy(progressBarStyle = ProgressBarStyle.SLIM)))
    }

    @Test
    fun `turning the comment button on elsewhere keeps the look detected`() {
        val frosted = PlayerLookPreset.FROSTED.applyTo(AppSettings())
        assertEquals(PlayerLookPreset.FROSTED, PlayerLookPreset.detect(frosted.copy(playerCommentButtonEnabled = true)))
        assertEquals(PlayerLookPreset.FROSTED, PlayerLookPreset.detect(frosted.copy(playerCommentsPosition = PlayerActionPosition.TOP_BAR)))
    }

    @Test
    fun `the lyric line position only counts while the line is shown`() {
        val spotlight = PlayerLookPreset.SPOTLIGHT.applyTo(AppSettings())
        val moved = spotlight.copy(playerStyle = spotlight.playerStyle.copy(lyricLinePosition = LyricLinePosition.ABOVE_TITLE))
        assertEquals(PlayerLookPreset.SPOTLIGHT, PlayerLookPreset.detect(moved))
        assertNull(PlayerLookPreset.detect(moved.copy(playerShowOneLineLyric = true)))
    }

    @Test
    fun `a look snapshot carries every look setting and nothing else`() {
        val glass = PlayerLookPreset.GLASS.applyTo(AppSettings(themeMode = ThemeMode.DARK))
        val restored = AppSettings().withPlayerLook(glass.toPlayerLook())
        assertEquals(PlayerLookPreset.GLASS, PlayerLookPreset.detect(restored))
        assertEquals(ThemeMode.SYSTEM, restored.themeMode)
    }

    @Test
    fun `a saved look matches until it is tweaked`() {
        val tweaked = PlayerLookPreset.FROSTED.applyTo(AppSettings()).let {
            it.copy(playerStyle = it.playerStyle.copy(showVolumeSlider = false, blurPercent = 30))
        }
        val saved = SavedPlayerLook(id = "a", name = "Mine", look = tweaked.toPlayerLook())
        assertEquals(true, saved.matches(tweaked))
        assertEquals(false, saved.matches(tweaked.copy(playerStyle = tweaked.playerStyle.copy(blurPercent = 40))))
        assertEquals(true, saved.matches(AppSettings().withPlayerLook(saved.look)))
    }

    @Test
    fun `a shared look file brings back the exact look`() {
        val glass = PlayerLookPreset.GLASS.applyTo(AppSettings()).let {
            it.copy(playerStyle = it.playerStyle.copy(blurPercent = 70, headerWeight = 7))
        }
        val saved = SavedPlayerLook(id = "x", name = "  Night glass  ", look = glass.toPlayerLook())
        val decoded = PlayerLookFile.decode(PlayerLookFile.encode(saved))
        assertEquals(saved.look, decoded?.look)
        assertEquals("Night glass", decoded?.name)
    }

    @Test
    fun `files that are not player looks are refused`() {
        assertNull(PlayerLookFile.decode("""{"format":"something-else","name":"x","look":{}}"""))
        assertNull(PlayerLookFile.decode("not json"))
        assertEquals(PlayerLookSnapshot(), PlayerLookFile.decode("""{"format":"inami-player-look","name":"Old","look":{}}""")?.look)
    }

    @Test
    fun `presets keep comments hidden unless the user enabled them`() {
        PlayerLookPreset.entries.forEach { preset ->
            assertEquals(PlayerActionPosition.HIDDEN, preset.applyTo(AppSettings()).playerCommentsPosition)
        }
        val withComments = AppSettings(playerCommentButtonEnabled = true)
        assertEquals(PlayerActionPosition.BOTTOM, PlayerLookPreset.FROSTED.applyTo(withComments).playerCommentsPosition)
    }

    @Test
    fun `presets leave unrelated settings alone`() {
        val base = AppSettings(themeMode = ThemeMode.DARK, crossfadeEnabled = true, preAmpDb = 3f)
        PlayerLookPreset.entries.forEach { preset ->
            val applied = preset.applyTo(base)
            assertEquals(base.themeMode, applied.themeMode)
            assertEquals(base.crossfadeEnabled, applied.crossfadeEnabled)
            assertEquals(base.preAmpDb, applied.preAmpDb)
        }
    }

    @Test
    fun `undo snapshot restores the full look`() {
        val before = PlayerLookPreset.SPOTLIGHT.applyTo(AppSettings())
        val after = PlayerLookPreset.ARTWORK_FIRST.applyTo(before).copy(crossfadeEnabled = true)
        val restored = after.withPlayerLookOf(before)
        assertEquals(PlayerLookPreset.SPOTLIGHT, PlayerLookPreset.detect(restored))
        assertEquals(true, restored.crossfadeEnabled)
    }

    @Test
    fun `stored immersing names fall back to the default player and theme`() {
        assertEquals(UiPreset.DEFAULT, UiPreset.fromStored("IMMERSING"))
        assertEquals(UiPreset.DEFAULT, UiPreset.fromStored("SPOTIFY"))
        assertEquals(ThemePresetId.DYNAMIC, ThemePresetId.fromStored("IMMERSING"))
    }

    @Test
    fun `auto output device look follows the layout`() {
        assertEquals(OutputDeviceLook.MATCH_BUTTONS, PlayerStyle().outputDeviceLook)
        assertEquals(OutputDeviceLook.CHIP, PlayerLookPreset.ARTWORK_FIRST.applyTo(AppSettings()).playerStyle.resolvedOutputDeviceLook)
        assertEquals(OutputDeviceLook.CHIP, PlayerLookPreset.LYRICS_FIRST.applyTo(AppSettings()).playerStyle.resolvedOutputDeviceLook)
        val glass = PlayerLookPreset.GLASS.applyTo(AppSettings()).playerStyle
        assertEquals(OutputDeviceLook.TEXT, glass.resolvedOutputDeviceLook)
        assertEquals(OutputDevicePosition.CENTER_TOP_BAR, glass.outputDevicePosition)
        assertEquals(PlayerHeaderStyle.NONE, glass.header)
        assertEquals(true, glass.outputDeviceOnlyWithDevices)
    }

    @Test
    fun `player style survives its default values`() {
        val style = PlayerStyle()
        assertEquals(PlayerBackdrop.THEME, style.backdrop)
        assertEquals(false, style.immersive)
        assertEquals(false, style.needsPalette)
        assertEquals(true, style.copy(backdrop = PlayerBackdrop.FLUID).needsPalette)
    }
}

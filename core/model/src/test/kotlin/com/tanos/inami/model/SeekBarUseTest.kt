package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekBarUseTest {

    @Test
    fun `only sound bars needs the waveform without the waveform bar`() {
        PlayerLookPreset.entries.forEach { preset ->
            assertEquals(preset.name, preset == PlayerLookPreset.SOUND_BARS, preset.applyTo(AppSettings()).showsWaveform)
        }
        assertTrue(AppSettings(progressBarStyle = ProgressBarStyle.WAVEFORM).showsWaveform)
    }

    @Test
    fun `a vendor player picked after sound bars needs no waveform and keeps its seek bar`() {
        val classic = PlayerLookPreset.CLASSIC.applyTo(PlayerLookPreset.SOUND_BARS.applyTo(AppSettings()))
        assertFalse(classic.showsWaveform)
        assertTrue(classic.toPlayerLook().usesSeekBarStyle)
    }

    @Test
    fun `seek bar style is off only for looks without a plain bar`() {
        val withoutBar = setOf(
            PlayerLookPreset.RING,
            PlayerLookPreset.TIDE,
            PlayerLookPreset.SIDE_BAR,
            PlayerLookPreset.SOUND_BARS,
            PlayerLookPreset.TRAIL,
            PlayerLookPreset.DOTS,
            PlayerLookPreset.DIAL,
        )
        PlayerLookPreset.entries.forEach { preset ->
            val look = preset.applyTo(AppSettings()).toPlayerLook()
            assertEquals(preset.name, preset !in withoutBar, look.usesSeekBarStyle)
        }
    }

    @Test
    fun `seek bar style comes back with the bar`() {
        val tide = PlayerLookPreset.TIDE.applyTo(AppSettings()).toPlayerLook()
        val withBar = tide.copy(playerStyle = tide.playerStyle.copy(expressive = tide.playerStyle.expressive.copy(touchSeek = false)))
        assertTrue(withBar.usesSeekBarStyle)
        val bars = PlayerLookPreset.SOUND_BARS.applyTo(AppSettings()).toPlayerLook()
        assertTrue(bars.copy(playerAlwaysShowLyrics = true).usesSeekBarStyle)
        val dial = PlayerLookPreset.DIAL.applyTo(AppSettings()).toPlayerLook()
        assertFalse(dial.copy(playerAlwaysShowLyrics = true).usesSeekBarStyle)
    }
}

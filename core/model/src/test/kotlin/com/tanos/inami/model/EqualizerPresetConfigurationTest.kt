package com.tanos.inami.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerPresetConfigurationTest {
    private val baseline = EqualizerPreset(
        id = "builtin:bass",
        name = "Bass Lift",
        bands = listOf(EqualizerBand(id = "bass", frequencyHz = 90.0, gainDb = 3.0)),
    )

    @Test
    fun metadataChangesDoNotMarkConfigurationDirty() {
        assertTrue(
            baseline.hasSameConfigurationAs(
                baseline.copy(id = "user:copy", name = "Renamed", description = "Different metadata"),
            ),
        )
    }

    @Test
    fun audioChangesMarkConfigurationDirty() {
        val edited = baseline.copy(
            bands = baseline.bands.map { it.copy(gainDb = it.gainDb + 0.1) },
        )

        assertFalse(baseline.hasSameConfigurationAs(edited))
    }
}

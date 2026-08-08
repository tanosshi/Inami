package com.tanos.inami.data.equalizer.io

import com.tanos.inami.model.EqualizerFilterType
import com.tanos.inami.model.EqualizerFormatId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerFormatAdapterTest {
    @Test
    fun equalizerApoImportSurvivesInamiRoundTrip() {
        val input = EqualizerImportInput(
            fileName = "studio.txt",
            text = """
                Preamp: -4.5 dB
                Filter 1: ON PK Fc 120 Hz Gain 3 dB Q 1.25
                Filter 2: ON HS Fc 8000 Hz Gain -2 dB Q 0.7
            """.trimIndent(),
            encoding = "UTF-8",
            sha256 = "fixture",
            importedAtEpochMs = 123L,
        )

        assertEquals(EqualizerFormatId.EQUALIZER_APO, EqualizerApoAdapter.sniff(input).format)
        val imported = EqualizerApoAdapter.import(input)
        val preset = imported.bundle.presets.single()
        assertEquals(-4.5, preset.preamp.userPreampDb, 0.0001)
        assertEquals(listOf(EqualizerFilterType.PEAK, EqualizerFilterType.HIGH_SHELF), preset.bands.map { it.type })

        val roundTrip = InamiEqualizerAdapter.import(
            input.copy(
                fileName = "studio.inami-eq.json",
                text = InamiEqualizerAdapter.export(imported.bundle).decodeToString(),
            ),
        ).bundle

        assertEquals(imported.bundle.presets, roundTrip.presets)
        assertEquals(imported.bundle.assignments, roundTrip.assignments)
        assertEquals(imported.bundle.unsupportedEffects, roundTrip.unsupportedEffects)
        assertTrue(roundTrip.presets.single().bands.all { it.enabled })
    }
}

package com.tanos.inami.data.analysis

import com.tanos.inami.database.SongSignalRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundEnergyScaleTest {
    private fun row(id: Long, impact: Double?, loudness: Double?, density: Double?, bpm: Double, confidence: Double) =
        SongSignalRow(id, bpm, confidence, impact, 0.1, density, loudness)

    @Test
    fun `a punchy loud fast song outranks a soft slow one in the same library`() {
        val calm = row(1, 0.02, -24.0, 0.5, 72.0, 0.6)
        val middle = row(2, 0.15, -16.0, 0.8, 110.0, 0.6)
        val lively = row(3, 0.6, -9.0, 0.95, 140.0, 0.6)
        val scale = SoundEnergyScale(listOf(calm, middle, lively))
        val energies = listOf(calm, middle, lively).map { scale.energy(it)!! }
        assertTrue(energies[0] < energies[1] && energies[1] < energies[2])
        assertTrue(energies.all { it in 0.0..100.0 })
    }

    @Test
    fun `an unsteady tempo neither raises nor lowers a song`() {
        val steady = row(1, 0.2, -14.0, 0.8, 160.0, 0.8)
        val unsteady = row(2, 0.2, -14.0, 0.8, 160.0, 0.05)
        val others = (3L..10L).map { row(it, 0.1 * it, -20.0 + it, 0.5 + it / 40.0, 80.0 + it * 5, 0.7) }
        val scale = SoundEnergyScale(others + steady + unsteady)
        assertTrue(scale.energy(steady)!! > scale.energy(unsteady)!!)
    }

    @Test
    fun `a song without measured impact has no energy`() {
        val scale = SoundEnergyScale(listOf(row(1, 0.1, -14.0, 0.8, 120.0, 0.5)))
        assertNull(scale.energy(row(2, null, -14.0, 0.8, 120.0, 0.5)))
        assertEquals(1, scale.songCount)
    }

    @Test
    fun `energy spreads evenly over the library so the top quarter holds a quarter of it`() {
        val random = java.util.Random(7)
        val rows = (1L..400L).map {
            row(it, random.nextDouble(), -24.0 + random.nextDouble() * 16, random.nextDouble(), 70.0 + random.nextDouble() * 100, 0.5)
        }
        val scale = SoundEnergyScale(rows)
        val top = rows.count { scale.energy(it)!! >= 75.0 }
        assertTrue("top quarter held $top of 400", top in 95..105)
    }
}

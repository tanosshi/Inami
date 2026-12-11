package com.tanos.inami.data.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.log10

class SongLevelsTest {
    @Test
    fun levelsSurviveTheByteRoundTripWithinHalfADecibel() {
        val energies = listOf(1.0, 0.25, 0.01, 1e-4, 1e-9)
        val decoded = SongLevels.decode(SongLevels.encode(energies))!!
        energies.forEachIndexed { index, energy ->
            val expectedDb = 10.0 * log10(energy)
            val actualDb = 20.0 * log10(decoded[index].toDouble())
            assertEquals(expectedDb, actualDb, 0.26)
        }
    }

    @Test
    fun missingWindowSitsBetweenItsNeighbours() {
        val decoded = SongLevels.decode(SongLevels.encode(listOf(null, 0.01, null, 1e-4, null)))!!
        val db = decoded.map { 20.0 * log10(it.toDouble()) }
        assertEquals(-20.0, db[0], 0.26)
        assertEquals(-30.0, db[2], 0.26)
        assertEquals(-40.0, db[4], 0.26)
    }

    @Test
    fun songWithNoMeasuredWindowHasNoLevels() {
        assertNull(SongLevels.decode(SongLevels.encode(listOf(null, null))))
    }
}

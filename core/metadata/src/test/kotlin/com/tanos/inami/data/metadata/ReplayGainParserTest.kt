package com.tanos.inami.data.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplayGainParserTest {

    @Test
    fun `null or blank input parses to null`() {
        assertNull(ReplayGainParser.parseGainDb(null))
        assertNull(ReplayGainParser.parseGainDb(""))
        assertNull(ReplayGainParser.parseGainDb("   "))
    }

    @Test
    fun `negative value with dB unit is parsed`() {
        assertEquals(-7.45, ReplayGainParser.parseGainDb("-7.45 dB")!!, 1e-9)
    }

    @Test
    fun `positive value with explicit sign and no unit is parsed`() {
        assertEquals(3.21, ReplayGainParser.parseGainDb("+3.21")!!, 1e-9)
    }

    @Test
    fun `surrounding whitespace and lowercase unit are tolerated`() {
        assertEquals(5.0, ReplayGainParser.parseGainDb("  5 db ")!!, 1e-9)
    }

    @Test
    fun `non-numeric input parses to null`() {
        assertNull(ReplayGainParser.parseGainDb("loud"))
        assertNull(ReplayGainParser.parseGainDb("dB"))
    }

    @Test
    fun `empty replay gain reports isEmpty`() {
        assertEquals(true, ReplayGain.EMPTY.isEmpty)
        assertEquals(false, ReplayGain(trackGainDb = -2.0).isEmpty)
    }
}

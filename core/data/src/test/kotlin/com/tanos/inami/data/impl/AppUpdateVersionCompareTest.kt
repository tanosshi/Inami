package com.tanos.inami.data.impl

import com.tanos.inami.data.impl.AppUpdateRepositoryImpl.Companion.compareVersions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateVersionCompareTest {

    @Test
    fun `newer patch minor and major sort higher`() {
        assertTrue(compareVersions("0.1.1", "0.1.0") > 0)
        assertTrue(compareVersions("0.2.0", "0.1.9") > 0)
        assertTrue(compareVersions("1.0.0", "0.99.99") > 0)
    }

    @Test
    fun `numeric parts compare as numbers not text`() {
        assertTrue(compareVersions("0.10.0", "0.9.0") > 0)
    }

    @Test
    fun `missing parts count as zero`() {
        assertEquals(0, compareVersions("1.0", "1.0.0"))
    }

    @Test
    fun `pre-release sorts before its release`() {
        assertTrue(compareVersions("1.0.0-beta", "1.0.0") < 0)
        assertTrue(compareVersions("1.0.0", "1.0.0-rc1") > 0)
        assertTrue(compareVersions("1.0.1-beta", "1.0.0") > 0)
    }
}

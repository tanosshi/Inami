package com.tanos.inami.data.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryWiringTest {

    @Test
    fun `mutated keys are reported`() {
        val old = mapOf<String, Any?>("theme" to "DARK", "haptics" to true)
        val new = mapOf<String, Any?>("theme" to "LIGHT", "haptics" to true)
        assertEquals(listOf("theme"), changedSettingKeys(old, new))
    }

    @Test
    fun `newly written keys count as changes`() {
        val old = mapOf<String, Any?>("theme" to "DARK")
        val new = mapOf<String, Any?>("theme" to "DARK", "telemetry_enabled" to false)
        assertEquals(listOf("telemetry_enabled"), changedSettingKeys(old, new))
    }

    @Test
    fun `identical snapshots report nothing`() {
        val snapshot = mapOf<String, Any?>("a" to 1, "b" to "x")
        assertTrue(changedSettingKeys(snapshot, snapshot).isEmpty())
    }

    @Test
    fun `removals are ignored`() {
        val old = mapOf<String, Any?>("a" to 1, "b" to 2)
        val new = mapOf<String, Any?>("a" to 1)
        assertTrue(changedSettingKeys(old, new).isEmpty())
    }

    @Test
    fun `multiple simultaneous changes all count`() {
        val old = mapOf<String, Any?>("a" to 1, "b" to 2)
        val new = mapOf<String, Any?>("a" to 9, "b" to 8, "c" to 7)
        assertEquals(setOf("a", "b", "c"), changedSettingKeys(old, new).toSet())
    }
}

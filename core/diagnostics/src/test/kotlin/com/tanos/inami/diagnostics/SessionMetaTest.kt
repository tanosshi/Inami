package com.tanos.inami.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionMetaTest {

    private fun sessionWith(process: ProcessInstance): SessionMeta = SessionMeta.new(1_700_000_000_000, 0).apply {
        processes += process
        processCount = 1
    }

    @Test
    fun `session meta keeps process build stamps`() {
        val meta = sessionWith(
            ProcessInstance(
                "proc-a", 100, 1_700_000_000_000, 0, 1_700_000_100_000,
                appVersion = "0.1.0-profiled", versionCode = 1, installedAtMs = 1_700_000_050_000,
            ),
        )

        val process = SessionMeta.parse(meta.toJson().toString())!!.processes.single()

        assertEquals("0.1.0-profiled", process.appVersion)
        assertEquals(1L, process.versionCode)
        assertEquals(1_700_000_050_000L, process.installedAtMs)
    }

    @Test
    fun `build change detection cuts over legacy and updated installs`() {
        val legacy = sessionWith(ProcessInstance("proc-a", 100, 1_700_000_000_000, 0, 1_700_000_100_000))
        assertTrue(sessionBuildChanged(legacy, "0.1.0-profiled", 1, 1_700_000_050_000))
        assertFalse(sessionBuildChanged(SessionMeta.new(1_700_000_000_000, 0), "0.1.0-profiled", 1, 1_700_000_050_000))

        val stamped = sessionWith(
            ProcessInstance(
                "proc-b", 200, 1_700_000_000_000, 0, 1_700_000_100_000,
                appVersion = "0.1.0-profiled", versionCode = 1, installedAtMs = 1_700_000_050_000,
            ),
        )
        assertFalse(sessionBuildChanged(stamped, "0.1.0-profiled", 1, 1_700_000_050_000))
        assertTrue(sessionBuildChanged(stamped, "0.2.0-profiled", 2, 1_700_000_060_000))
        assertTrue(sessionBuildChanged(stamped, "0.1.0-profiled", 1, 1_700_000_060_000))
    }
}

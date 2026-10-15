package com.tanos.inami.feature.shell.headgestures

import com.tanos.inami.playback.headgesture.BluetoothAvailability
import com.tanos.inami.playback.headgesture.BudsDevice
import com.tanos.inami.playback.headgesture.HeadTrackerDiagnostics
import com.tanos.inami.playback.headgesture.HeadTrackerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompatibilityTest {

    private val buds = BudsDevice("AA:BB:CC:DD:EE:FF", "Galaxy Buds4 Pro", advertisesService = true, audioConnected = true)

    private fun resolve(tracker: HeadTrackerState, diagnostics: HeadTrackerDiagnostics = HeadTrackerDiagnostics()) =
        Compatibility.resolve(
            tracker = tracker,
            bluetooth = BluetoothAvailability.ON,
            permissionGranted = true,
            permanentlyDenied = false,
            connectRequested = true,
            device = buds,
            diagnostics = diagnostics,
            moving = false,
            nowMs = 10_000L,
        )

    @Test
    fun `one bud out while samples flow is a usable warning, not missing data`() {
        val result = resolve(HeadTrackerState.Streaming(buds, 22f), HeadTrackerDiagnostics(wearing = false))
        assertEquals(Compatibility.OneBud(buds, 22f), result)
        assertTrue(result.isLive)
    }

    @Test
    fun `no samples after attach is still reported as missing data`() {
        val result = resolve(HeadTrackerState.Connected(buds, attachedAtMs = 1_000L), HeadTrackerDiagnostics(wearing = false))
        assertEquals(Compatibility.NoData(buds, wearing = false), result)
    }

    @Test
    fun `nothing connects until the user asks`() {
        val result = Compatibility.resolve(
            tracker = HeadTrackerState.Idle,
            bluetooth = BluetoothAvailability.ON,
            permissionGranted = true,
            permanentlyDenied = false,
            connectRequested = false,
            device = buds,
            diagnostics = HeadTrackerDiagnostics(),
            moving = false,
            nowMs = 0L,
        )
        assertEquals(Compatibility.NotConnected(buds), result)
    }

    @Test
    fun `both buds in and streaming is live`() {
        assertEquals(Compatibility.Live(buds, 22f), resolve(HeadTrackerState.Streaming(buds, 22f), HeadTrackerDiagnostics(wearing = true)))
    }
}

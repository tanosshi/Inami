package com.tanos.inami.network.http

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkTrackerTest {
    private val wifi = NetworkFacts(internet = true, notMetered = true, wifi = true)
    private val mobile = NetworkFacts(internet = true, notMetered = false, cellular = true)

    @Test
    fun `home Wi-Fi is free and mobile data is not`() {
        assertEquals(NetworkState(connected = true, metered = false, kind = NetworkKind.WIFI), NetworkTracker(wifi).state())
        assertEquals(NetworkState(connected = true, metered = true, kind = NetworkKind.MOBILE), NetworkTracker(mobile).state())
    }

    @Test
    fun `a hotspot is Wi-Fi that costs data`() {
        val hotspot = NetworkTracker(wifi.copy(notMetered = false)).state()
        assertTrue(hotspot.metered)
        assertEquals(NetworkKind.WIFI, hotspot.kind)
    }

    @Test
    fun `mobile data a carrier doesn't count is free for that time only`() {
        val tracker = NetworkTracker(mobile.copy(temporarilyNotMetered = true))
        assertFalse(tracker.state().metered)
        assertTrue(tracker.changed(mobile).metered)
    }

    @Test
    fun `a VPN costs what the network under it costs`() {
        val overWifi = NetworkTracker(wifi.copy(vpn = true)).state()
        assertFalse(overWifi.metered)
        assertTrue(overWifi.vpn)
        val overMobile = NetworkTracker(mobile.copy(vpn = true)).state()
        assertTrue(overMobile.metered)
        assertEquals(NetworkKind.MOBILE, overMobile.kind)
        // A VPN app that says nothing about cost counts as metered, also at home.
        assertTrue(NetworkTracker(wifi.copy(vpn = true, notMetered = false)).state().metered)
    }

    @Test
    fun `leaving Wi-Fi and coming back changes the answer each time`() {
        val tracker = NetworkTracker(wifi)
        assertTrue(tracker.changed(mobile).metered)
        assertFalse(tracker.changed(wifi).metered)
        val lost = tracker.lost()
        assertFalse(lost.connected)
        assertTrue("unknown counts as metered", lost.metered)
        assertTrue(tracker.changed(mobile).connected)
    }

    @Test
    fun `a network Android blocks for the app is no connection until it is allowed again`() {
        val tracker = NetworkTracker(mobile)
        assertFalse(tracker.blocked(true).connected)
        assertFalse("still blocked after a change", tracker.changed(mobile).connected)
        assertTrue(tracker.blocked(false).connected)
        tracker.blocked(true)
        tracker.lost()
        assertTrue("a new network starts unblocked", tracker.changed(wifi).connected)
    }
}

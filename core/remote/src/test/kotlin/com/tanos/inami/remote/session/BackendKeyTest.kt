package com.tanos.inami.remote.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackendKeyTest {
    @Test
    fun formatsLocalAndRemoteKeys() {
        assertEquals("local:install-1", BackendKey.Local("install-1").value)
        assertEquals("remote:c0a32f", BackendKey.Remote("c0a32f").value)
        assertEquals("remote:c0a32f", BackendKey.Remote("c0a32f").toString())
    }

    @Test
    fun parseRoundTripsBothKinds() {
        assertEquals(BackendKey.Local("abc"), BackendKey.parse("local:abc"))
        assertEquals(BackendKey.Remote("c0a32f"), BackendKey.parse("remote:c0a32f"))
    }

    @Test
    fun parseRejectsMalformedKeys() {
        assertNull(BackendKey.parse(""))
        assertNull(BackendKey.parse("local"))
        assertNull(BackendKey.parse("local:"))
        assertNull(BackendKey.parse("remote:"))
        assertNull(BackendKey.parse("remote:has space"))
        assertNull(BackendKey.parse("cloud:abc"))
        assertNull(BackendKey.parse("Galaxy S24+"))
    }

    @Test
    fun localAndRemoteKeysWithSameIdDiffer() {
        assertNotEquals(BackendKey.Local("same"), BackendKey.Remote("same"))
        assertNotEquals(BackendKey.Local("same").value, BackendKey.Remote("same").value)
    }

    @Test
    fun renamingOrMovingADeviceKeepsItsKey() {
        val device = InamiDevice(id = "c0a32f", displayName = "Inami — Galaxy S24+", platform = "ANDROID")
        val renamed = device.copy(displayName = "Phone")
        val moved = device.withEndpoint(RemoteTarget("192.168.1.90", 3001))

        assertEquals(device.backendKey, renamed.backendKey)
        assertEquals(device.backendKey, moved.backendKey)
        assertEquals("remote:c0a32f", moved.backendKey.value)
        assertEquals("192.168.1.90", moved.lastHost)
        assertEquals(3001, moved.lastPort)
    }

    @Test
    fun displayNameNeverFormsTheKey() {
        val a = InamiDevice(id = "id-a", displayName = "Phone", platform = "ANDROID")
        val b = InamiDevice(id = "id-b", displayName = "Phone", platform = "ANDROID")
        assertNotEquals(a.backendKey, b.backendKey)
    }

    @Test
    fun lastTargetRequiresBothHostAndPort() {
        val device = InamiDevice(id = "id", displayName = "Phone", platform = "ANDROID")
        assertNull(device.lastTarget)
        assertNull(device.copy(lastHost = "192.168.1.82").lastTarget)
        assertEquals(
            RemoteTarget("192.168.1.82", 3001),
            device.copy(lastHost = "192.168.1.82", lastPort = 3001).lastTarget,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankInstallationIdIsRejected() {
        BackendKey.Local("")
    }

    @Test(expected = IllegalArgumentException::class)
    fun whitespaceDeviceIdIsRejected() {
        BackendKey.Remote("a b")
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankDeviceIdIsRejected() {
        InamiDevice(id = " ", displayName = "Phone", platform = "ANDROID")
    }
}

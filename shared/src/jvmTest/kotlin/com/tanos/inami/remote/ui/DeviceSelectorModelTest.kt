package com.tanos.inami.remote.ui

import com.tanos.inami.remote.session.BackendKey
import com.tanos.inami.remote.session.InamiDevice
import com.tanos.inami.remote.session.InamiDeviceStatus
import com.tanos.inami.remote.session.InamiSession
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.session.RemoteTargetError
import com.tanos.inami.remote.session.RemoteTargetValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSelectorModelTest {
    private val galaxy = InamiDevice("galaxy", "Galaxy S24+", "ANDROID", paired = true, status = InamiDeviceStatus.CONNECTED, knownPlaying = true)
    private val tablet = InamiDevice("tablet", "Tab S9", "ANDROID", paired = true, status = InamiDeviceStatus.OFFLINE)
    private val revoked = InamiDevice("old", "Old phone", "ANDROID", paired = false, status = InamiDeviceStatus.REVOKED)
    private val nearby = InamiDevice("pixel", "Pixel 9", "ANDROID", status = InamiDeviceStatus.AVAILABLE)

    @Test
    fun sectionsMarkTheActiveDeviceOnce() {
        val model = deviceSelectorModel(
            thisDeviceName = "Windows PC",
            session = InamiSession.RemoteConnected(galaxy),
            devices = listOf(galaxy, tablet, revoked, nearby, galaxy.copy(displayName = "duplicate")),
        )

        assertEquals("Windows PC", model.thisDeviceName)
        assertFalse(model.thisDeviceActive)
        assertEquals(listOf("galaxy", "tablet", "old"), model.paired.map { it.device.id })
        assertEquals(listOf("pixel"), model.nearby.map { it.device.id })

        val active = model.paired.first()
        assertTrue(active.active)
        assertTrue(active.playing)
        assertEquals("Connected", active.status)
        assertNull(active.action)
        assertEquals("Offline", model.paired[1].status)
        assertEquals("Pair", model.paired[2].action)
        assertEquals("Connect", model.nearby.single().action)
        assertEquals(1, (model.paired + model.nearby).count { it.active })
    }

    @Test
    fun localSessionActivatesThisDevice() {
        val model = deviceSelectorModel("", InamiSession.Local(BackendKey.Local("pc")), listOf(galaxy))
        assertTrue(model.thisDeviceActive)
        assertEquals("This device", model.thisDeviceName)
        assertTrue(model.paired.none { it.active })
    }

    @Test
    fun thisDeviceShowsPlayingWhileAnotherDeviceIsControlled() {
        val remote = InamiSession.RemoteConnected(galaxy)
        val model = deviceSelectorModel("Desk", remote, listOf(galaxy), thisDevicePlaying = true)
        assertFalse(model.thisDeviceActive)
        assertTrue(model.thisDevicePlaying)
        assertTrue(model.paired.single().playing)
        assertFalse(deviceSelectorModel("Desk", remote, listOf(galaxy)).thisDevicePlaying)
    }

    @Test
    fun aDeviceWhoseLibraryPlaysHereSaysSoInTheSelectorAndTheChip() {
        val session = InamiSession.RemoteConnected(galaxy, mode = com.tanos.inami.remote.session.RemoteSessionMode.PLAY_HERE)
        val entry = deviceSelectorModel("Desk", session, listOf(galaxy)).paired.single()
        assertTrue(entry.playingHere)
        assertEquals("Playing here", entry.status)
        assertEquals("Playing here · Galaxy S24+'s library", RemoteUiText.targetLabel(session))
        assertEquals("Galaxy S24+ · Remote", RemoteUiText.targetLabel(InamiSession.RemoteConnected(galaxy)))
        assertFalse(deviceSelectorModel("Desk", InamiSession.RemoteConnected(galaxy), listOf(galaxy)).paired.single().playingHere)
    }

    @Test
    fun manualTargetFieldsAreValidatedWithoutAddresses() {
        assertEquals(RemoteTargetValidation.Invalid(RemoteTargetError.EMPTY), validateManualTarget(" ", "3001"))
        assertEquals(RemoteTargetValidation.Invalid(RemoteTargetError.MISSING_PORT), validateManualTarget("192.168.1.82", ""))
        assertEquals(RemoteTargetValidation.Invalid(RemoteTargetError.INVALID_PORT), validateManualTarget("192.168.1.82", "70000"))
        assertEquals(RemoteTargetValidation.Invalid(RemoteTargetError.INVALID_PORT), validateManualTarget("192.168.1.82", "0"))
        assertEquals(RemoteTargetValidation.Invalid(RemoteTargetError.INVALID_PORT), validateManualTarget("192.168.1.82", "30a1"))
        assertEquals(RemoteTargetValidation.Invalid(RemoteTargetError.HAS_SCHEME), validateManualTarget("http://192.168.1.82", "3001"))
        assertEquals(RemoteTargetValidation.Invalid(RemoteTargetError.HAS_PATH), validateManualTarget("galaxy.local/remote", "3001"))
        assertEquals(RemoteTarget("galaxy.local", 3001), validateManualTarget(" Galaxy.local ", " 3001 ").targetOrNull())
        assertEquals(RemoteTarget("fe80::1", 3001), validateManualTarget("[fe80::1]", "3001").targetOrNull())
    }
}

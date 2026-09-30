package com.tanos.inami.remote.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InamiSessionTest {
    private val phone = InamiDevice(id = "c0a32f", displayName = "Galaxy S24+", platform = "ANDROID")

    @Test
    fun onlyLocalAndConnectedSessionsAcceptCommands() {
        assertTrue(InamiSession.Local(BackendKey.Local("install")).allowsCommands)
        assertTrue(InamiSession.RemoteConnected(phone).allowsCommands)

        assertFalse(InamiSession.Connecting(phone).allowsCommands)
        assertFalse(InamiSession.Pairing(phone, "381294").allowsCommands)
        assertFalse(InamiSession.RemoteReconnecting(phone, attempt = 1).allowsCommands)
        assertFalse(InamiSession.RemoteOfflineCache(phone).allowsCommands)
        assertFalse(InamiSession.ConnectionFailed(phone, InamiSessionFailure.HOST_OFFLINE).allowsCommands)
    }

    @Test
    fun remoteSessionsUseTheDeviceBackendKey() {
        val sessions: List<InamiSession.Remote> = listOf(
            InamiSession.Connecting(phone),
            InamiSession.Pairing(phone, verificationCode = null),
            InamiSession.RemoteConnected(phone),
            InamiSession.RemoteReconnecting(phone, attempt = 3),
            InamiSession.RemoteOfflineCache(phone),
            InamiSession.ConnectionFailed(phone, InamiSessionFailure.AUTH_REVOKED),
        )
        sessions.forEach { assertEquals(BackendKey.Remote("c0a32f"), it.backendKey) }
    }

    @Test(expected = IllegalArgumentException::class)
    fun pairingCodeMustBeSixDigits() {
        InamiSession.Pairing(phone, "38129")
    }

    @Test(expected = IllegalArgumentException::class)
    fun pairingCodeRejectsNonDigits() {
        InamiSession.Pairing(phone, "38129a")
    }

    @Test(expected = IllegalArgumentException::class)
    fun reconnectAttemptStartsAtOne() {
        InamiSession.RemoteReconnecting(phone, attempt = 0)
    }
}

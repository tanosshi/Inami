package com.tanos.inami.remote.ui

import com.tanos.inami.remote.backend.player.RemoteCommandKind
import com.tanos.inami.remote.backend.player.RemotePlayerError
import com.tanos.inami.remote.session.InamiDevice
import com.tanos.inami.remote.session.InamiSession
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.session.InamiDeviceStatus
import com.tanos.inami.remote.session.InamiSessionFailure
import com.tanos.inami.remote.session.RemoteTargetError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteErrorMessagesTest {
    private val device = "Galaxy S24+"

    @Test
    fun everyErrorCodeHasPlainUserText() {
        RemoteErrorCode.entries.forEach { code ->
            assertPlain(code.name, RemoteErrorMessages.forCode(code, device))
            RemoteAction.entries.forEach { action -> assertPlain("$code/$action", RemoteErrorMessages.forCode(code, device, action)) }
        }
    }

    @Test
    fun focusExamplesReadAsSpecified() {
        assertEquals("Galaxy S24+ is offline", RemoteErrorMessages.forCode(RemoteErrorCode.HOST_OFFLINE, device))
        assertEquals(
            "This device no longer has permission to edit playlists",
            RemoteErrorMessages.forCode(RemoteErrorCode.PERMISSION_DENIED, device, RemoteAction.EDIT_PLAYLISTS),
        )
        assertEquals("Update Inami on one of the devices to connect", RemoteErrorMessages.forCode(RemoteErrorCode.PROTOCOL_UNSUPPORTED, device))
        assertEquals("Update Inami on this device to connect to Galaxy S24+", RemoteErrorMessages.forFailure(InamiSessionFailure.UPDATE_REQUIRED, device))
        assertEquals("Update Inami on Galaxy S24+ to connect", RemoteErrorMessages.forFailure(InamiSessionFailure.HOST_UPDATE_REQUIRED, device))
        assertTrue(RemoteErrorMessages.forFailure(InamiSessionFailure.HOST_OFFLINE, device).contains("Remote access is turned on"))
    }

    @Test
    fun refusedCommandsNameWhatWasRefusedAndAStoppedHostSaysSo() {
        assertEquals("This device no longer has permission to change the queue", RemoteErrorMessages.forPlayer(
            RemotePlayerError(RemoteErrorCode.PERMISSION_DENIED, RemoteCommandKind.QUEUE), device))
        assertEquals("This device no longer has permission to change favourites", RemoteErrorMessages.forPlayer(
            RemotePlayerError(RemoteErrorCode.PERMISSION_DENIED, RemoteCommandKind.FAVOURITES), device))
        assertEquals("Galaxy S24+ is busy. Try again in a moment", RemoteErrorMessages.forPlayer(
            RemotePlayerError(RemoteErrorCode.RATE_LIMITED, RemoteCommandKind.PLAYBACK), device))
        assertEquals("Remote access is turned off on Galaxy S24+", RemoteErrorMessages.forCode(RemoteErrorCode.HOST_STOPPED, device))
        val stopped = InamiSession.RemoteOfflineCache(InamiDevice("phone", device, "ANDROID"), hostStopped = true)
        assertEquals("Remote access is turned off on Galaxy S24+ · Showing saved library",
            RemoteUiText.syncStatus(stopped, com.tanos.inami.remote.sync.RemoteSyncProgress.Idle))
    }

    @Test
    fun blankDeviceNamesStillReadNaturally() {
        val text = RemoteErrorMessages.forCode(RemoteErrorCode.HOST_OFFLINE, "  ")
        assertEquals("The other device is offline", text)
    }

    @Test
    fun everySessionFailureTargetErrorAndStatusIsLabelled() {
        InamiSessionFailure.entries.forEach { assertPlain(it.name, RemoteErrorMessages.forFailure(it, device)) }
        RemoteSessionAction.entries.forEach { assertPlain(it.name, RemoteErrorMessages.forAction(it)) }
        RemoteTargetError.entries.forEach { assertPlain(it.name, RemoteErrorMessages.forTarget(it)) }
        InamiDeviceStatus.entries.forEach { assertPlain(it.name, RemoteUiText.status(it)) }
    }

    @Test
    fun deviceStatusLabelsMatchTheSelectorStates() {
        assertEquals(
            listOf(
                "This device", "Available", "Pairing", "Connecting", "Connected", "Reconnecting", "Offline",
                "Permission changed", "Update Inami here", "Update required", "Incompatible version", "Revoked",
            ),
            InamiDeviceStatus.entries.map { RemoteUiText.status(it) },
        )
    }

    private fun assertPlain(context: String, text: String) {
        assertTrue("$context: blank", text.isNotBlank())
        assertEquals("$context: untrimmed", text.trim(), text)
        assertFalse("$context: technical term in \"$text\"", TECHNICAL.containsMatchIn(text))
        assertFalse("$context: raw code in \"$text\"", RAW_CODE.containsMatchIn(text))
        assertFalse("$context: status number in \"$text\"", STATUS_NUMBER.containsMatchIn(text))
    }

    private companion object {
        /** FOCUS §82-83, §174: none of these belong in user text. */
        val TECHNICAL = Regex(
            "\\b(rest|websocket|dto|bearer|https?|token|json|cursor|endpoint|exception|stack|null|url|api)\\b",
            RegexOption.IGNORE_CASE,
        )
        val RAW_CODE = Regex("[A-Z]{2,}_[A-Z_]+")
        val STATUS_NUMBER = Regex("\\b[45]\\d\\d\\b")
    }
}

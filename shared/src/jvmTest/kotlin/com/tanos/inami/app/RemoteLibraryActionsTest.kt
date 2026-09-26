package com.tanos.inami.app

import com.tanos.inami.remote.protocol.RemoteDownloadStartResult
import com.tanos.inami.remote.protocol.RemoteMetadataEditOutcome
import com.tanos.inami.remote.protocol.RemoteMetadataEditRequest
import org.junit.Assert.*
import org.junit.Test

class RemoteLibraryActionsTest {
    private val original = SongInfoDraft("Sexy Boy", "Air", "Moon Safari", "Electronic", "1998", "2")

    @Test fun onlyChangedFieldsAreSent() {
        assertNull(original.request(original))
        assertNull(original.copy(title = "  Sexy Boy ").request(original))
        assertEquals(RemoteMetadataEditRequest(title = "Kelly", year = 1999),
            original.copy(title = " Kelly ", year = "1999").request(original))
        // A cleared field is left as it is on the other device.
        assertNull(original.copy(album = "", trackNumber = "").request(original))
    }

    @Test fun invalidInputIsExplainedAndNeverSent() {
        val badYear = original.copy(year = "0")
        assertNotNull(badYear.problem)
        assertNull(badYear.request(original))
        assertNotNull(original.copy(title = "x".repeat(RemoteMetadataEditRequest.MAX_TEXT + 1)).problem)
        assertNull(original.problem)
    }

    @Test fun resultsNameTheDeviceThatDidTheWork() {
        assertNull(metadataOutcomeText(RemoteMetadataEditOutcome.SAVED, "Galaxy S24+"))
        assertTrue(metadataOutcomeText(RemoteMetadataEditOutcome.NEEDS_HOST_ACCESS, "Galaxy S24+")!!.contains("Galaxy S24+"))
        assertEquals("Downloading on Galaxy S24+.", downloadStartText(RemoteDownloadStartResult(listOf("1")), 1, "Galaxy S24+"))
        assertEquals("This song is already on Galaxy S24+.", downloadStartText(RemoteDownloadStartResult(), 1, "Galaxy S24+"))
        assertEquals("Choose a download folder on Galaxy S24+ first.",
            downloadStartText(RemoteDownloadStartResult(destinationMissing = true), 1, "Galaxy S24+"))
    }

    @Test fun onlyAnotherDevicesLibraryOffersItsOwnEditorAndDownloads() {
        val caps = com.tanos.inami.remote.protocol.RemoteCapabilities(libraryBrowsing = true, metadataEditing = true, downloads = true)
        assertFalse(BackendUiPolicy(remote = false, capabilities = caps).remoteSongInfo)
        assertTrue(BackendUiPolicy(remote = true, capabilities = caps).remoteSongInfo)
        assertTrue(BackendUiPolicy(remote = true, capabilities = caps).remoteDownloads)
        assertFalse(BackendUiPolicy(remote = true, capabilities = caps, connected = false).remoteDownloads)
        assertFalse(BackendUiPolicy(remote = true, capabilities = caps.copy(downloads = false)).remoteDownloads)
    }
}

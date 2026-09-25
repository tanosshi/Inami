package com.tanos.inami.remote.transport

import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteProtocol
import com.tanos.inami.remote.protocol.RemoteRepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteTransportTypesTest {
    private fun assertRejected(block: () -> Unit) {
        try {
            block()
        } catch (expected: IllegalArgumentException) {
            return
        }
        throw AssertionError("Expected IllegalArgumentException")
    }

    @Test
    fun credentialNeverPrintsItsToken() {
        val credential = RemoteCredential("host-galaxy-s24", "opaque-secret-token")
        val text = credential.toString()
        assertFalse(text.contains("opaque-secret-token"))
        assertTrue(text.contains("host-gal"))
        assertEquals(RemoteCredential("host-galaxy-s24", "opaque-secret-token"), credential)
        assertNotEquals(RemoteCredential("host-galaxy-s24", "other"), credential)
        assertRejected { RemoteCredential("", "token") }
        assertRejected { RemoteCredential("host", " ") }
    }

    @Test
    fun failuresCarryCodesOnly() {
        val failure: RemoteResult<Int> = RemoteResult.Failure(RemoteErrorCode.CONFLICT, httpStatus = 409)
        assertEquals("Failure(code=CONFLICT, httpStatus=409, retryable=false, compatibility=null)", failure.toString())
        assertNull(failure.getOrNull())
        assertEquals(RemoteErrorCode.CONFLICT, failure.failureCode())
        assertEquals(failure, failure.map { it + 1 })

        val success: RemoteResult<Int> = RemoteResult.Success(2)
        assertEquals(RemoteResult.Success(3), success.map { it + 1 })
        assertEquals(2, success.getOrNull())
        assertNull(success.failureCode())
    }

    @Test
    fun pageRequestsAreBounded() {
        assertEquals(RemoteRequestLimits.DEFAULT_PAGE_SIZE, RemotePageRequest().limit)
        RemotePageRequest(cursor = "250", limit = 500, snapshotRevision = 7)
        assertRejected { RemotePageRequest(limit = 0) }
        assertRejected { RemotePageRequest(limit = 501) }
        assertRejected { RemotePageRequest(cursor = " ") }
        assertRejected { RemotePageRequest(snapshotRevision = -1) }
    }

    @Test
    fun bulkCommandsAreBoundedAndNonEmpty() {
        val tooMany = List(RemoteRequestLimits.MAX_BULK_ITEMS + 1) { "s$it" }
        assertRejected { RemoteQueueAddRequest(emptyList(), 1) }
        assertRejected { RemoteQueueAddRequest(tooMany, 1) }
        assertRejected { RemoteQueueRemoveRequest(listOf(""), 1) }
        assertRejected { RemotePlaylistItemsAddRequest(tooMany, 1) }
        assertRejected { RemotePlaylistItemsRemoveRequest(emptyList(), 1) }
        assertRejected { RemoteQueueMoveRequest("qi1", -1, 1) }
        assertRejected { RemotePlaylistItemMoveRequest("i1", -1, 1) }
        assertRejected { RemoteSeekRequest(-5) }
    }

    @Test
    fun playItemTargetsExactlyOneSource() {
        RemotePlayItemRequest(queueItemId = "qi3")
        RemotePlayItemRequest(songIds = listOf("s1", "s2"), startIndex = 1)
        assertRejected { RemotePlayItemRequest() }
        assertRejected { RemotePlayItemRequest(queueItemId = "qi3", songIds = listOf("s1")) }
        assertRejected { RemotePlayItemRequest(songIds = listOf("s1"), startIndex = 1) }
    }

    @Test
    fun playlistNamesAreValidated() {
        RemotePlaylistCreateRequest("Road trip 🚗")
        assertRejected { RemotePlaylistCreateRequest(" ") }
        assertRejected { RemotePlaylistCreateRequest("x".repeat(RemoteRequestLimits.MAX_NAME_LENGTH + 1)) }
        assertRejected { RemotePlaylistUpdateRequest(expectedRevision = 1, name = "") }
    }

    @Test
    fun pairingSecretIsHiddenFromStringsButSentInTheBody() {
        val request = RemotePairingStatusRequest("client-possession-proof")
        assertFalse(request.toString().contains("client-possession-proof"))
        val json = RemoteProtocol.json.encodeToString(RemotePairingStatusRequest.serializer(), request)
        assertTrue(json.contains("client-possession-proof"))
    }

    @Test
    fun commandBodiesRoundTripThroughProtocolJson() {
        val json = RemoteProtocol.json
        val move = RemotePlaylistItemMoveRequest("p0002-i2", 0, expectedRevision = 4)
        assertEquals(move, json.decodeFromString(RemotePlaylistItemMoveRequest.serializer(), json.encodeToString(RemotePlaylistItemMoveRequest.serializer(), move)))
        val repeat = RemoteRepeatRequest(RemoteRepeatMode.ALL)
        assertEquals(repeat, json.decodeFromString(RemoteRepeatRequest.serializer(), json.encodeToString(RemoteRepeatRequest.serializer(), repeat)))
        val play = RemotePlayItemRequest(songIds = listOf("s1"), expectedQueueRevision = 3)
        assertEquals(play, json.decodeFromString(RemotePlayItemRequest.serializer(), json.encodeToString(RemotePlayItemRequest.serializer(), play)))
    }

    @Test
    fun artworkImageDoesNotPrintBytes() {
        val image = RemoteArtworkResponse.Image(byteArrayOf(1, 2, 3), "image/jpeg", "r1")
        assertEquals("Image(mimeType=image/jpeg, size=3, etag=r1)", image.toString())
    }

    @Test
    fun favoriteEntitiesUseStableWireNames() {
        assertEquals(listOf("song", "album", "playlist"), RemoteFavoriteEntity.entries.map { it.wireName })
    }
}

package com.tanos.inami.remote.protocol

import com.tanos.inami.model.RemotePermission
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class RemoteProtocolTest {
    @Test fun bootstrapRoundTripKeepsPermissionsAndRevisionsWithoutCollections() {
        val initial = RemoteBootstrap(
            protocolVersion = INAMI_REMOTE_PROTOCOL_VERSION,
            serverVersion = "test",
            deviceId = "host-1",
            deviceName = "音楽 🎵",
            platform = RemotePlatform.ANDROID,
            capabilities = RemoteCapabilities(playback = true),
            permissions = RemoteClientPermissions(setOf(RemotePermission.PLAYBACK_CONTROL)),
            revisions = RemoteRevisions(library = 23, queue = 7),
            playback = RemotePlaybackSnapshot(playing = true, currentMediaId = "a", positionMs = 125),
        )
        val wire = RemoteProtocol.json.encodeToString(initial)
        assertEquals(initial, RemoteProtocol.decodeBootstrap(wire))
        val fields = RemoteProtocol.json.parseToJsonElement(wire).jsonObject
        assertFalse(fields.containsKey("songs"))
        assertFalse(fields.containsKey("playlists"))
        assertFalse(fields.containsKey("queue"))
    }

    @Test fun unknownFieldAndUnknownPlatformHaveSafeDefaults() {
        val value = """{"protocolVersion":$INAMI_REMOTE_PROTOCOL_VERSION,"serverVersion":"test","deviceId":"a","deviceName":"b","platform":"FUTURE","future":{"value":7}}"""
        assertEquals(RemotePlatform.UNKNOWN, RemoteProtocol.decodeBootstrap(value).platform)
        assertFalse(RemoteProtocol.decodeBootstrap(value).capabilities.playback)
    }

    @Test fun incompatibleProtocolRejectedBeforeInterpretingPayload() {
        val newer = INAMI_REMOTE_PROTOCOL_VERSION + 1
        val older = INAMI_REMOTE_PROTOCOL_VERSION - 1
        assertEquals(RemoteProtocolCompatibility.ClientTooOld, RemoteProtocol.compatibility(newer))
        assertEquals(RemoteProtocolCompatibility.HostTooOld, RemoteProtocol.compatibility(older))
        for (payload in listOf("""{"protocolVersion":$newer}""", """{"protocolVersion":$older}""", "{}")) {
            try {
                RemoteProtocol.decodeBootstrap(payload)
                fail("Incompatible protocol accepted")
            } catch (error: RemoteProtocolException) {
                assertEquals(RemoteErrorCode.PROTOCOL_UNSUPPORTED, error.code)
            }
        }
    }

    @Test fun unknownEventDecodesWithoutInventingKnownAction() {
        val event = RemoteProtocol.json.decodeFromString<RemoteEventEnvelope>(
            """{"type":"future.event","revision":42,"payload":{"future":"value"}}""",
        )
        assertEquals("future.event", event.type)
        assertEquals(42L, event.revision)
    }

    @Test fun pairingSecretsNeverAppearInDiagnosticStrings() {
        val secret = "client-possession-proof"
        val request = RemotePairingRequest(RemoteClientInfo("client", "Desktop"), clientSecret = secret)
        assertFalse(request.toString().contains(secret))
        val result = RemotePairingResult("request", RemotePairingStatus.APPROVED, token = "opaque-token")
        assertFalse(result.toString().contains("opaque-token"))
        // Credentials must still reach their intended authenticated pairing recipient.
        assertEquals(result, RemoteProtocol.json.decodeFromString<RemotePairingResult>(RemoteProtocol.json.encodeToString(result)))
        assertTrue(RemoteProtocol.json.encodeToString(result).contains("opaque-token"))
    }

    @Test fun folderSchemaCannotCarryPhysicalLocations() {
        val keys = RemoteProtocol.json.parseToJsonElement(
            RemoteProtocol.json.encodeToString(RemoteFolderDto("folder-1", "Music", "root", 8, 4)),
        ).jsonObject.keys
        assertEquals(setOf("id", "name", "parentId", "songCount", "revision"), keys)
        assertTrue(keys.none { it.contains("path", true) || it.contains("uri", true) })
    }

    @Test fun pagedPlaylistPreservesDuplicateSongsWithDistinctItemIdentity() {
        val original = RemotePage(
            items = listOf(RemotePlaylistItemDto("a", "same-song", 0), RemotePlaylistItemDto("b", "same-song", 1)),
            snapshotRevision = 5,
            nextCursor = "next",
            total = 3,
        )
        val decoded = RemoteProtocol.json.decodeFromString<RemotePage<RemotePlaylistItemDto>>(
            RemoteProtocol.json.encodeToString(original),
        )
        assertEquals(original, decoded)
        assertNotEquals(decoded.items[0].itemId, decoded.items[1].itemId)
    }

    @Test fun legacyClientLoadsWithoutBeingANewInamiIdentity() {
        val legacy = RemoteProtocol.json.decodeFromString<RemoteClientInfo>(
            """{"id":"old","name":"Legacy client","app":"PYTHON","platform":"LEGACY"}""",
        )
        assertTrue(legacy.isLegacy)
        assertFalse(RemoteClientInfo("new", "Inami").isLegacy)
    }
}

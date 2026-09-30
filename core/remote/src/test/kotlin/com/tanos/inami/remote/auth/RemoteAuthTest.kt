package com.tanos.inami.remote.auth

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.remote.protocol.*
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

class RemoteAuthTest {
    private val client = RemoteClientInfo("pc-1", "Windows PC", platform = RemotePlatform.WINDOWS)
    private val grants = RemoteClientPermissions(setOf(RemotePermission.PLAYBACK_CONTROL))
    private val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { 42 })
    private var now = 1_000L
    private val store = InMemoryPairedClientStore()
    private val registry = RemoteTokenRegistry(store, clock = { now })
    private val prompts = mutableListOf<RemotePairingPrompt>()
    private fun manager() = RemotePairingManager(registry, { RemoteDeviceInfo("phone", "Phone") },
        prompts::add, clock = { now })
    private fun request() = RemotePairingRequest(client, requestedAccess = RemoteAccessLevel.FULL_CONTROL,
        requestedPermissions = RemotePermission.entries.toSet(), clientSecret = secret)

    private fun expectCode(code: RemoteErrorCode, action: () -> Unit) {
        try { action(); fail("Expected auth rejection") }
        catch (e: RemoteAuthException) { assertEquals(code, e.code) }
    }

    @Test fun tokenIs256BitsAndOnlyHashIsStored() {
        val issued = registry.issue(client, RemoteAccessLevel.PLAYBACK_ONLY, grants)
        assertEquals(32, Base64.getUrlDecoder().decode(issued.token).size)
        assertEquals(client, registry.authenticate(issued.token).client)
        assertEquals(64, store.load().single().tokenHash!!.length)
        assertFalse(RemoteProtocol.json.encodeToString(store.load()).contains(issued.token))
        assertFalse(issued.toString().contains(issued.token))
        val restored = RemoteTokenRegistry(store)
        assertEquals(client, restored.authenticate(issued.token).client)
    }

    @Test fun invalidRevokedAndForgottenCredentialsAreRejected() {
        val token = registry.issue(client, RemoteAccessLevel.PLAYBACK_ONLY, grants).token
        expectCode(RemoteErrorCode.AUTH_DENIED) { registry.authenticate(secret) }
        expectCode(RemoteErrorCode.AUTH_DENIED) { registry.authenticate("Bearer $token") }
        assertTrue(registry.revoke(client.id))
        expectCode(RemoteErrorCode.AUTH_REVOKED) { registry.authenticate(token) }
        assertTrue(registry.clients().single().revoked)
        assertTrue(registry.clientSnapshots.value.single().revoked)
        assertTrue(registry.forget(client.id))
        assertTrue(store.load().isEmpty())
        expectCode(RemoteErrorCode.AUTH_DENIED) { registry.authenticate(token) }
    }

    @Test fun legacyRecordsLoadButCannotAuthenticateOrBecomeNewCredentials() {
        val legacy = PairedClientRecord(client.copy(app = "PYTHON", platform = RemotePlatform.LEGACY),
            tokenHash = sha256(secret))
        val old = RemoteTokenRegistry(InMemoryPairedClientStore(listOf(legacy)))
        assertTrue(old.clients().single().client.isLegacy)
        expectCode(RemoteErrorCode.AUTH_DENIED) { old.authenticate(secret) }
        try { old.issue(client, RemoteAccessLevel.PLAYBACK_ONLY, grants); fail("Legacy ID must not be reused") }
        catch (_: IllegalArgumentException) { }
        assertTrue(old.revoke(client.id))
        assertTrue(old.forget(client.id))
    }

    @Test fun permissionsAndLastConnectionCanChangeWithoutRotatingToken() {
        val token = registry.issue(client, RemoteAccessLevel.PLAYBACK_ONLY, grants).token
        now = 2_000
        registry.markConnected(client.id)
        registry.rename(client.id, "Office PC")
        registry.changeAccess(client.id, RemoteAccessLevel.CUSTOM, RemoteClientPermissions())
        val record = registry.authenticate(token)
        assertEquals(2_000L, record.lastConnectedEpochMs)
        assertEquals("Office PC", record.client.name)
        assertTrue(record.permissions.granted.isEmpty())
        assertEquals(RemoteAccessLevel.CUSTOM, record.accessLevel)
    }

    @Test fun rePairRotatesOldToken() {
        val first = registry.issue(client, RemoteAccessLevel.PLAYBACK_ONLY, grants).token
        val second = registry.issue(client, RemoteAccessLevel.PLAYBACK_ONLY, grants).token
        assertNotEquals(first, second)
        expectCode(RemoteErrorCode.AUTH_DENIED) { registry.authenticate(first) }
        registry.authenticate(second)
        assertEquals(1, registry.clients().size)
    }

    @Test fun pairingWaitsForLocalApprovalAndIgnoresRequestedGrants() {
        val pairing = manager()
        val challenge = pairing.request(request(), "192.168.1.2")
        assertEquals(6, challenge.code.length)
        assertEquals(challenge, prompts.single().challenge)
        assertFalse(prompts.single().toString().contains(secret))
        assertEquals(RemotePairingStatus.PENDING, pairing.poll(challenge.requestId, secret).status)
        assertTrue(store.load().isEmpty())
        assertFalse(pairing.approve(challenge.requestId, "bad", RemoteAccessLevel.FULL_CONTROL, grants))
        assertTrue(pairing.approve(challenge.requestId, challenge.code, RemoteAccessLevel.PLAYBACK_ONLY, grants))
        val result = pairing.poll(challenge.requestId, secret)
        assertEquals(RemotePairingStatus.APPROVED, result.status)
        assertEquals(grants, registry.authenticate(result.token!!).permissions)
        assertEquals(RemoteAccessLevel.PLAYBACK_ONLY, registry.clients().single().accessLevel)
        assertFalse(result.toString().contains(result.token!!))
        // A lost APPROVED response can be fetched again with the same secret; the token is not reissued.
        assertEquals(result.token, pairing.poll(challenge.requestId, secret).token)
        assertEquals(1, registry.clients().size)
        expectCode(RemoteErrorCode.AUTH_DENIED) { pairing.poll(challenge.requestId, "wrong".repeat(10)) }
    }

    @Test fun deniedAndExpiredPairingsNeverIssueTokens() {
        val pairing = manager()
        val denied = pairing.request(request(), "192.168.1.2")
        assertTrue(pairing.deny(denied.requestId))
        assertEquals(RemotePairingStatus.DENIED, pairing.poll(denied.requestId, secret).status)
        assertFalse(pairing.approve(denied.requestId, denied.code, RemoteAccessLevel.PLAYBACK_ONLY, grants))
        val expired = pairing.request(request(), "192.168.1.2")
        now = expired.expiresAtEpochMs
        assertFalse(pairing.approve(expired.requestId, expired.code, RemoteAccessLevel.PLAYBACK_ONLY, grants))
        assertEquals(RemotePairingStatus.EXPIRED, pairing.poll(expired.requestId, secret).status)
        assertTrue(store.load().isEmpty())
    }

    @Test fun approvedButUnclaimedPairingAlsoExpires() {
        val pairing = manager()
        val challenge = pairing.request(request(), "192.168.1.2")
        pairing.approve(challenge.requestId, challenge.code, RemoteAccessLevel.PLAYBACK_ONLY, grants)
        now = challenge.expiresAtEpochMs
        assertEquals(RemotePairingStatus.EXPIRED, pairing.poll(challenge.requestId, secret).status)
        assertTrue(store.load().isEmpty())
    }

    @Test fun wrongSecretCannotClaimAndRepeatedFailuresDeny() {
        val pairing = manager()
        val challenge = pairing.request(request(), "192.168.1.2")
        pairing.approve(challenge.requestId, challenge.code, RemoteAccessLevel.PLAYBACK_ONLY, grants)
        repeat(5) { expectCode(RemoteErrorCode.AUTH_DENIED) { pairing.poll(challenge.requestId, secret.reversed()) } }
        assertEquals(RemotePairingStatus.DENIED, pairing.poll(challenge.requestId, secret).status)
        assertTrue(store.load().isEmpty())
    }

    @Test fun requestsAreRateLimitedByOriginAndRecoverAfterWindow() {
        val pairing = manager()
        repeat(5) { pairing.request(request(), "192.168.1.2") }
        expectCode(RemoteErrorCode.RATE_LIMITED) { pairing.request(request(), "192.168.1.2") }
        pairing.request(request(), "192.168.1.3")
        now += 60_000
        pairing.request(request(), "192.168.1.2")
    }

    @Test fun globalLimitPreventsUnboundedOriginBookkeeping() {
        val pairing = RemotePairingManager(registry, { RemoteDeviceInfo("phone", "Phone") },
            prompts::add, clock = { now }, globalLimit = 3)
        repeat(3) { pairing.request(request(), "origin-$it") }
        expectCode(RemoteErrorCode.RATE_LIMITED) { pairing.request(request(), "new-origin") }
    }

    @Test fun maxPendingAndCancellationBoundRequestLifetime() {
        val pairing = RemotePairingManager(registry, { RemoteDeviceInfo("phone", "Phone") },
            prompts::add, clock = { now }, maxPending = 1)
        val challenge = pairing.request(request(), "192.168.1.2")
        expectCode(RemoteErrorCode.SERVER_BUSY) { pairing.request(request(), "192.168.1.3") }
        pairing.cancelAll()
        assertEquals(RemotePairingStatus.EXPIRED, pairing.poll(challenge.requestId, secret).status)
        pairing.request(request(), "192.168.1.3")
    }

    @Test fun persistenceFailureDoesNotInstallCredential() {
        val failing = object : PairedClientStore {
            override fun load() = emptyList<PairedClientRecord>()
            override fun save(clients: List<PairedClientRecord>) { throw IllegalStateException("disk") }
        }
        val registry = RemoteTokenRegistry(failing)
        try { registry.issue(client, RemoteAccessLevel.PLAYBACK_ONLY, grants); fail("Expected save failure") }
        catch (_: IllegalStateException) { }
        assertTrue(registry.clients().isEmpty())
        assertTrue(registry.clientSnapshots.value.isEmpty())
    }

    @Test fun failedPromptCannotLeaveApprovedOrPendingRequest() {
        var id = ""
        val pairing = RemotePairingManager(registry, { RemoteDeviceInfo("phone", "Phone") }, {
            id = it.challenge.requestId
            throw IllegalStateException("platform failure")
        }, clock = { now })
        expectCode(RemoteErrorCode.INTERNAL_ERROR) { pairing.request(request(), "192.168.1.2") }
        assertEquals(RemotePairingStatus.EXPIRED, pairing.poll(id, secret).status)
        assertTrue(store.load().isEmpty())
    }
}

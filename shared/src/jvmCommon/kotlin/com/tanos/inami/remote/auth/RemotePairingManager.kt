package com.tanos.inami.remote.auth

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.remote.protocol.*
import java.security.SecureRandom
import java.util.ArrayDeque

/** Only this sanitized object reaches Android's prompt/notification bridge. */
data class RemotePairingPrompt(
    val challenge: RemotePairingChallenge,
    val client: RemoteClientInfo,
    val requestedAccess: RemoteAccessLevel,
    val requestedPermissions: Set<RemotePermission>,
)

/** Local UI decisions are separate from the unauthenticated network request/poll API. */
class RemotePairingManager(
    private val registry: RemoteTokenRegistry,
    private val device: () -> RemoteDeviceInfo,
    private val showPrompt: (RemotePairingPrompt) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom(),
    private val ttlMs: Long = 120_000,
    private val rateWindowMs: Long = 60_000,
    private val perOriginLimit: Int = 5,
    private val globalLimit: Int = 30,
    private val maxPending: Int = 20,
) {
    init { require(ttlMs > 0 && rateWindowMs > 0 && perOriginLimit > 0 && globalLimit > 0 && maxPending > 0) }

    private class Pending(
        val prompt: RemotePairingPrompt,
        val secretHash: String,
        var status: RemotePairingStatus = RemotePairingStatus.PENDING,
        var access: RemoteAccessLevel = RemoteAccessLevel.PLAYBACK_ONLY,
        var permissions: RemoteClientPermissions = RemoteClientPermissions(),
        var claimed: Boolean = false,
        var failures: Int = 0,
        /** Kept until the request expires so a lost APPROVED response can be fetched again. */
        var issued: RemotePairingResult? = null,
    )
    private data class Attempt(val originHash: String, val at: Long)
    private val attempts = ArrayDeque<Attempt>()
    private val pending = mutableMapOf<String, Pending>()

    /** origin is supplied by the server socket, never by a client header. */
    fun request(request: RemotePairingRequest, origin: String): RemotePairingChallenge {
        val prompt = synchronized(this) {
            val now = clock()
            prune(now)
            val originHash = sha256(origin)
            if (attempts.size >= globalLimit || attempts.count { it.originHash == originHash } >= perOriginLimit)
                throw RemoteAuthException(RemoteErrorCode.RATE_LIMITED)
            attempts.addLast(Attempt(originHash, now))
            if (pending.size >= maxPending) throw RemoteAuthException(RemoteErrorCode.SERVER_BUSY)
            require(request.clientSecret.matches(Regex("[A-Za-z0-9_-]{43,128}")))
            require(!request.client.isLegacy && request.client.id.isNotBlank() && request.client.id.length <= 128)
            require(request.client.name.isNotBlank() && request.client.name.length <= 128)
            // Never grant any of these requested permissions until a local host decision.
            val challenge = RemotePairingChallenge(randomSecret(random),
                random.nextInt(1_000_000).toString().padStart(6, '0'), now + ttlMs)
            RemotePairingPrompt(challenge, request.client, request.requestedAccess,
                request.requestedPermissions.toSet()).also {
                pending[challenge.requestId] = Pending(it, sha256(request.clientSecret))
            }
        }
        try { showPrompt(prompt) } catch (failure: Exception) {
            synchronized(this) { pending.remove(prompt.challenge.requestId) }
            // Do not include callback exceptions, which can contain platform-private data.
            throw RemoteAuthException(RemoteErrorCode.INTERNAL_ERROR)
        }
        return prompt.challenge
    }

    /** Host-only entry point. The code protects against stale/mismatched UI decisions. */
    @Synchronized fun approve(
        requestId: String, code: String, access: RemoteAccessLevel, permissions: RemoteClientPermissions,
    ): Boolean {
        val request = pending[requestId] ?: return false
        if (clock() >= request.prompt.challenge.expiresAtEpochMs || request.status != RemotePairingStatus.PENDING)
            return false
        if (!MessageDigestCode.matches(code, request.prompt.challenge.code)) return false
        request.access = access
        request.permissions = RemoteClientPermissions(permissions.granted.toSet())
        request.status = RemotePairingStatus.APPROVED
        return true
    }

    @Synchronized fun deny(requestId: String): Boolean {
        val request = pending[requestId] ?: return false
        if (request.claimed || request.status == RemotePairingStatus.DENIED) return false
        request.status = RemotePairingStatus.DENIED
        return true
    }

    @Synchronized fun poll(requestId: String, clientSecret: String): RemotePairingResult {
        val request = pending[requestId] ?: return RemotePairingResult(requestId, RemotePairingStatus.EXPIRED)
        if (clientSecret.length > 128 || !constantTimeHashEquals(request.secretHash, sha256(clientSecret))) {
            request.failures++
            if (request.failures >= 5) request.status = RemotePairingStatus.DENIED
            throw RemoteAuthException(RemoteErrorCode.AUTH_DENIED)
        }
        if (clock() >= request.prompt.challenge.expiresAtEpochMs)
            return RemotePairingResult(requestId, RemotePairingStatus.EXPIRED)
        if (request.status != RemotePairingStatus.APPROVED)
            return RemotePairingResult(requestId, request.status)
        request.issued?.let { return it }
        val host = device()
        val issued = registry.issue(request.prompt.client, request.access, request.permissions)
        request.claimed = true
        return RemotePairingResult(requestId, RemotePairingStatus.APPROVED, host, issued.token, request.permissions)
            .also { request.issued = it }
    }

    /** Disabling the host invalidates every outstanding pairing flow. */
    @Synchronized fun cancelAll() { pending.clear() }

    private fun prune(now: Long) {
        pending.entries.removeAll { now >= it.value.prompt.challenge.expiresAtEpochMs }
        while (attempts.isNotEmpty() && now - attempts.first.at >= rateWindowMs) attempts.removeFirst()
    }
}

private object MessageDigestCode {
    fun matches(a: String, b: String): Boolean =
        a.length == 6 && constantTimeHashEquals(sha256(a), sha256(b))
}

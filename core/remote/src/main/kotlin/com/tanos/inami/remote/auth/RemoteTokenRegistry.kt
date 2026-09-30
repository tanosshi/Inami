package com.tanos.inami.remote.auth

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.remote.protocol.RemoteClientInfo
import com.tanos.inami.remote.protocol.RemoteClientPermissions
import com.tanos.inami.remote.protocol.RemoteErrorCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

class RemoteAuthException(val code: RemoteErrorCode) : IllegalStateException(code.name)

class IssuedRemoteToken(val token: String, val client: PairedClientRecord) {
    override fun toString(): String = "IssuedRemoteToken(token=[REDACTED])"
}

/** Serialize read/modify/write operations; save succeeds before credentials become usable. */
class RemoteTokenRegistry(
    private val store: PairedClientStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom(),
) {
    private var records = store.load().map(::snapshot)
    private val updates = MutableStateFlow(records.map(::snapshot))
    val clientSnapshots = updates.asStateFlow()

    @Synchronized fun clients(): List<PairedClientRecord> = records.map(::snapshot)

    @Synchronized fun issue(
        client: RemoteClientInfo,
        accessLevel: RemoteAccessLevel,
        permissions: RemoteClientPermissions,
    ): IssuedRemoteToken {
        require(!client.isLegacy && client.id.isNotBlank() && client.id.length <= 128)
        require(client.name.isNotBlank() && client.name.length <= 128)
        val previous = records.find { it.client.id == client.id }
        // A client-chosen ID must not convert an old legacy identity into a new credential.
        require(previous?.client?.isLegacy != true)
        val token = randomSecret(random)
        val record = PairedClientRecord(client, sha256(token), accessLevel,
            RemoteClientPermissions(permissions.granted.toSet()), clock())
        persist(records.filterNot { it.client.id == client.id } + record)
        return IssuedRemoteToken(token, snapshot(record))
    }

    @Synchronized fun authenticate(token: String): PairedClientRecord {
        if (!token.matches(Regex("[A-Za-z0-9_-]{43}"))) throw RemoteAuthException(RemoteErrorCode.AUTH_DENIED)
        val hash = sha256(token)
        // Evaluate all well-formed hashes with constant-time equality, never compare raw tokens.
        var match: PairedClientRecord? = null
        records.forEach { record ->
            if (record.tokenHash != null && constantTimeHashEquals(record.tokenHash, hash)) match = record
        }
        val record = match ?: throw RemoteAuthException(RemoteErrorCode.AUTH_DENIED)
        if (record.revoked) throw RemoteAuthException(RemoteErrorCode.AUTH_REVOKED)
        if (record.client.isLegacy) throw RemoteAuthException(RemoteErrorCode.AUTH_DENIED)
        return snapshot(record)
    }

    /** Called on a successful connection, not for every HTTP request. */
    @Synchronized fun markConnected(clientId: String) {
        update(clientId) { if (it.revoked || it.client.isLegacy) it else it.copy(lastConnectedEpochMs = clock()) }
    }

    @Synchronized fun revoke(clientId: String): Boolean = update(clientId) { it.copy(revoked = true) }
    @Synchronized fun forget(clientId: String): Boolean {
        if (records.none { it.client.id == clientId }) return false
        persist(records.filterNot { it.client.id == clientId })
        return true
    }

    @Synchronized fun rename(clientId: String, name: String): Boolean {
        require(name.isNotBlank() && name.length <= 128)
        return update(clientId) { it.copy(client = it.client.copy(name = name)) }
    }

    @Synchronized fun changeAccess(
        clientId: String, accessLevel: RemoteAccessLevel, permissions: RemoteClientPermissions,
    ): Boolean = update(clientId) {
        it.copy(accessLevel = accessLevel, permissions = RemoteClientPermissions(permissions.granted.toSet()))
    }

    private fun update(id: String, transform: (PairedClientRecord) -> PairedClientRecord): Boolean {
        if (records.none { it.client.id == id }) return false
        persist(records.map { if (it.client.id == id) transform(it) else it })
        return true
    }

    private fun persist(next: List<PairedClientRecord>) {
        store.save(next.map(::snapshot))
        records = next.map(::snapshot)
        updates.value = records.map(::snapshot)
    }

    private fun snapshot(record: PairedClientRecord) =
        record.copy(permissions = RemoteClientPermissions(record.permissions.granted.toSet()))
}

internal fun randomSecret(random: SecureRandom): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))

internal fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

internal fun constantTimeHashEquals(a: String, b: String): Boolean =
    MessageDigest.isEqual(a.toByteArray(Charsets.US_ASCII), b.toByteArray(Charsets.US_ASCII))

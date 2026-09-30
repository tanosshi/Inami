package com.tanos.inami.remote.auth

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.remote.protocol.RemoteClientInfo
import com.tanos.inami.remote.protocol.RemoteClientPermissions
import kotlinx.serialization.Serializable

/** Host-only persistence. Implementations must atomically replace the complete list. */
interface PairedClientStore {
    fun load(): List<PairedClientRecord>
    fun save(clients: List<PairedClientRecord>)
}

/** Never contains a bearer token. Legacy records are retained for display/revocation only. */
@Serializable
data class PairedClientRecord(
    val client: RemoteClientInfo,
    val tokenHash: String? = null,
    val accessLevel: RemoteAccessLevel = RemoteAccessLevel.PLAYBACK_ONLY,
    val permissions: RemoteClientPermissions = RemoteClientPermissions(),
    val createdAtEpochMs: Long = 0,
    val lastConnectedEpochMs: Long? = null,
    val revoked: Boolean = false,
) {
    override fun toString(): String = "PairedClientRecord(clientId=${client.id}, revoked=$revoked)"
}

class InMemoryPairedClientStore(initial: List<PairedClientRecord> = emptyList()) : PairedClientStore {
    private var records = initial.toList()
    @Synchronized override fun load(): List<PairedClientRecord> = records.toList()
    @Synchronized override fun save(clients: List<PairedClientRecord>) { records = clients.toList() }
}

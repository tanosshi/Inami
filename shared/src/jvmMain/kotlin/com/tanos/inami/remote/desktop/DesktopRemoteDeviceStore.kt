package com.tanos.inami.remote.desktop

import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.session.InamiDevice
import com.tanos.inami.remote.session.RemoteDeviceCacheState
import com.tanos.inami.remote.session.RemoteDeviceRegistry
import com.tanos.inami.remote.session.RemoteDeviceStore
import com.tanos.inami.remote.session.RemoteTargetValidation
import com.tanos.inami.remote.session.RemoteTargetValidator
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Known Remote devices as a small JSON file in app data. It holds identity, display name, endpoint,
 * pairing flag, last-connected time and last shared capabilities, never a token. Unreadable or
 * invalid content loads as an empty registry; invalid entries are skipped individually.
 *
 * Reads and writes of one store take turns: on Windows a file that is open for reading cannot be
 * atomically replaced, so an in-process read must never overlap a save. A replacement blocked by
 * another process (indexer, antivirus) is retried briefly before the error is reported.
 */
class DesktopRemoteDeviceStore(private val file: Path) : RemoteDeviceStore {
    private val io = Mutex()

    override suspend fun load(): RemoteDeviceRegistry = io.withLock { withContext(Dispatchers.IO) { read() } }

    override suspend fun save(registry: RemoteDeviceRegistry) {
        io.withLock { withContext(Dispatchers.IO) { write(registry) } }
    }

    private fun read(): RemoteDeviceRegistry {
        val text = try {
            Files.readString(file)
        } catch (_: NoSuchFileException) {
            return RemoteDeviceRegistry()
        }
        val stored = try {
            json.decodeFromString(StoredRegistry.serializer(), text)
        } catch (_: SerializationException) {
            return RemoteDeviceRegistry()
        } catch (_: IllegalArgumentException) {
            return RemoteDeviceRegistry()
        }
        val devices = stored.devices.mapNotNull { toDevice(it) }.distinctBy { it.id }
        val ids = devices.mapTo(HashSet()) { it.id }
        return RemoteDeviceRegistry(
            devices = devices,
            lastDeviceId = stored.lastDeviceId?.takeIf { it in ids },
            capabilities = stored.devices.filter { it.id in ids }.mapNotNull { entry -> entry.capabilities?.let { entry.id to it } }.toMap(),
            hostKeys = stored.devices.filter { it.id in ids }.mapNotNull { entry -> entry.identityKey?.let { entry.id to it } }.toMap(),
            protocolVersions = stored.devices.filter { it.id in ids }
                .mapNotNull { entry -> entry.protocolVersion?.takeIf { it > 0 }?.let { entry.id to it } }.toMap(),
            cacheStates = stored.devices.filter { it.id in ids }.mapNotNull { entry ->
                entry.cacheComplete?.let { entry.id to RemoteDeviceCacheState(it, entry.cacheSyncedEpochMs) }
            }.toMap(),
        )
    }

    private suspend fun write(registry: RemoteDeviceRegistry) {
        val stored = StoredRegistry(
            devices = registry.devices.map { device ->
                StoredDevice(
                    id = device.id,
                    displayName = device.displayName,
                    platform = device.platform,
                    host = device.lastHost,
                    port = device.lastPort,
                    paired = device.paired,
                    lastConnectedEpochMs = device.lastConnectedEpochMs,
                    capabilities = registry.capabilities[device.id],
                    identityKey = registry.hostKeys[device.id],
                    protocolVersion = registry.protocolVersions[device.id],
                    cacheComplete = registry.cacheStates[device.id]?.complete,
                    cacheSyncedEpochMs = registry.cacheStates[device.id]?.lastSyncedEpochMs,
                )
            },
            lastDeviceId = registry.lastDeviceId,
        )
        val directory = file.toAbsolutePath().parent
        Files.createDirectories(directory)
        val temp = Files.createTempFile(directory, "remote_devices_", ".tmp")
        try {
            Files.writeString(temp, json.encodeToString(StoredRegistry.serializer(), stored))
            replace(temp)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    private suspend fun replace(temp: Path) {
        var attempt = 0
        while (true) {
            try {
                try {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING)
                }
                return
            } catch (error: java.nio.file.AccessDeniedException) {
                if (++attempt >= REPLACE_ATTEMPTS) throw error
                delay(REPLACE_RETRY_MS * attempt)
            }
        }
    }

    private fun toDevice(entry: StoredDevice): InamiDevice? {
        if (entry.id.isEmpty() || entry.id.any(Char::isWhitespace)) return null
        val host = entry.host
        val port = entry.port
        val target = if (host != null && port != null) {
            (RemoteTargetValidator.validate(host, port) as? RemoteTargetValidation.Valid)?.target
        } else {
            null
        }
        return InamiDevice(
            id = entry.id,
            displayName = entry.displayName.ifBlank { entry.id },
            platform = entry.platform,
            lastHost = target?.host,
            lastPort = target?.port,
            paired = entry.paired,
            lastConnectedEpochMs = entry.lastConnectedEpochMs,
        )
    }

    @Serializable
    private data class StoredRegistry(
        val version: Int = VERSION,
        val devices: List<StoredDevice> = emptyList(),
        val lastDeviceId: String? = null,
    )

    @Serializable
    private data class StoredDevice(
        val id: String,
        val displayName: String = "",
        val platform: String = "UNKNOWN",
        val host: String? = null,
        val port: Int? = null,
        val paired: Boolean = false,
        val lastConnectedEpochMs: Long? = null,
        val capabilities: RemoteCapabilities? = null,
        val identityKey: String? = null,
        val protocolVersion: Int? = null,
        val cacheComplete: Boolean? = null,
        val cacheSyncedEpochMs: Long? = null,
    )

    private companion object {
        const val VERSION = 1
        const val REPLACE_ATTEMPTS = 5
        const val REPLACE_RETRY_MS = 20L
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}

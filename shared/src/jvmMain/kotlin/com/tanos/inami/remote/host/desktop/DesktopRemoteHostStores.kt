package com.tanos.inami.remote.host.desktop

import com.tanos.inami.data.AtomicFiles
import com.tanos.inami.data.WindowsCredentialStore
import com.tanos.inami.model.RemoteSettings
import com.tanos.inami.model.RemoteSharingSettings
import com.tanos.inami.remote.auth.PairedClientRecord
import com.tanos.inami.remote.auth.PairedClientStore
import com.tanos.inami.remote.auth.RemoteHostKey
import com.tanos.inami.remote.protocol.RemoteProtocol
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer

/**
 * This PC's "Share this device" settings, in app data. Reading them starts nothing: no listener, advertiser
 * or journal exists until the host is turned on.
 */
class DesktopRemoteHostSettingsStore(private val file: Path, defaultName: String) {
    private val current = MutableStateFlow(read() ?: RemoteSettings(deviceName = defaultName.take(128).ifBlank { "Inami" }))
    val settings: StateFlow<RemoteSettings> = current.asStateFlow()
    private val currentSharing = MutableStateFlow(current.value.sharing)
    val sharing: StateFlow<RemoteSharingSettings> = currentSharing.asStateFlow()

    suspend fun update(value: RemoteSettings) = withContext(Dispatchers.IO) {
        require(value.deviceName.isNotBlank() && value.deviceName.length <= 128)
        synchronized(this@DesktopRemoteHostSettingsStore) {
            AtomicFiles.write(file, RemoteProtocol.json.encodeToString(RemoteSettings.serializer(), value).encodeToByteArray())
            currentSharing.value = value.sharing
            current.value = value
        }
    }

    private fun read(): RemoteSettings? = runCatching {
        if (!Files.isRegularFile(file)) null
        else RemoteProtocol.json.decodeFromString(RemoteSettings.serializer(), Files.readString(file))
    }.getOrNull()
}

/** Only SHA-256 token hashes are stored; a damaged file grants no client access. */
class DesktopPairedClientStore(private val file: Path) : PairedClientStore {
    private val serializer = ListSerializer(PairedClientRecord.serializer())

    @Synchronized override fun load(): List<PairedClientRecord> {
        if (!Files.isRegularFile(file)) return emptyList()
        return try {
            RemoteProtocol.json.decodeFromString(serializer, Files.readString(file))
        } catch (_: kotlinx.serialization.SerializationException) {
            emptyList()
        } catch (_: java.io.IOException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
    }

    @Synchronized override fun save(clients: List<PairedClientRecord>) {
        AtomicFiles.write(file, RemoteProtocol.json.encodeToString(serializer, clients).encodeToByteArray())
    }
}

/**
 * The host's identity key, kept with DPAPI in [credentials] so clients recognise this PC after a restart. A
 * missing or damaged key is replaced, and paired clients then see a new identity and ask to pair again.
 */
class DesktopRemoteHostKeyStore(private val credentials: WindowsCredentialStore) {
    @Synchronized fun key(): RemoteHostKey {
        val stored = runCatching {
            val private = credentials.get(PRIVATE)?.let(Base64.getDecoder()::decode)
            val public = credentials.get(PUBLIC)?.let(Base64.getDecoder()::decode)
            if (private != null && public != null) RemoteHostKey.restore(private, public) else null
        }.getOrNull()
        if (stored != null) return stored
        val key = RemoteHostKey.generate()
        key.export()?.let { (private, public) ->
            credentials.put(PRIVATE, Base64.getEncoder().encodeToString(private))
            credentials.put(PUBLIC, Base64.getEncoder().encodeToString(public))
        }
        return key
    }

    private companion object {
        const val PRIVATE = "remote-host-key-private"
        const val PUBLIC = "remote-host-key-public"
    }
}

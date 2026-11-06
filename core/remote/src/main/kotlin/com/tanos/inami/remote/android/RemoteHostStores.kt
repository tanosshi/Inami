package com.tanos.inami.remote.android

import android.content.Context
import android.util.AtomicFile
import com.tanos.inami.model.RemoteSettings
import com.tanos.inami.remote.auth.PairedClientRecord
import com.tanos.inami.remote.auth.PairedClientStore
import com.tanos.inami.remote.protocol.RemoteProtocol
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
private data class HostPreferences(val deviceId: String, val settings: RemoteSettings = RemoteSettings())

/**
 * No listeners, scopes or server work are created by reading settings. Never included in app backups.
 * Reads its file when constructed: reach it through `dagger.Lazy<RemoteHostController>` resolved off Main.
 */
@Singleton
class RemoteSettingsStore @Inject constructor(@ApplicationContext context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "inami_remote_settings.json"))
    private var saved = (read()?.let { runCatching { RemoteProtocol.json.decodeFromString<HostPreferences>(it) }.getOrNull() }
        ?: HostPreferences(UUID.randomUUID().toString()).also { writeAtomic(file, RemoteProtocol.json.encodeToString(it)) })
        .let { stored ->
            // Other devices list this phone by its model until it is renamed (G09); the old fixed name counts as unset.
            // Earlier builds stored the raw model code ("Samsung SM-S926B"); that also counts as unset.
            val unset = stored.settings.deviceName == LEGACY_DEFAULT_NAME || stored.settings.deviceName == rawDefaultName()
            if (!unset || stored.settings.deviceName == defaultName()) stored
            else stored.copy(settings = stored.settings.copy(deviceName = defaultName()))
        }
    val deviceId: String get() = saved.deviceId
    private val current = MutableStateFlow(saved.settings)
    val settings = current.asStateFlow()
    private val currentSharing = MutableStateFlow(saved.settings.sharing)
    val sharing = currentSharing.asStateFlow()

    suspend fun update(value: RemoteSettings) = withContext(Dispatchers.IO) { persist(value) }

    @Synchronized private fun persist(value: RemoteSettings) {
        require(value.deviceName.isNotBlank() && value.deviceName.length <= 128)
        val next = saved.copy(settings = value)
        writeAtomic(file, RemoteProtocol.json.encodeToString(next))
        saved = next
        currentSharing.value = value.sharing
        current.value = value
    }

    private fun read(): String? = runCatching { file.openRead().bufferedReader().use { it.readText() } }.getOrNull()

    private companion object {
        const val LEGACY_DEFAULT_NAME = "Inami"

        fun defaultName(): String =
            FriendlyDeviceName.of(android.os.Build.MANUFACTURER.orEmpty(), android.os.Build.MODEL.orEmpty())

        fun rawDefaultName(): String =
            FriendlyDeviceName.raw(android.os.Build.MANUFACTURER.orEmpty(), android.os.Build.MODEL.orEmpty())
    }
}

/** Only SHA-256 token hashes are persisted. Raw bearer credentials never enter this store. */
@Singleton
class AndroidPairedClientStore @Inject constructor(@ApplicationContext context: Context) : PairedClientStore {
    private val file = AtomicFile(File(context.noBackupFilesDir, "inami_remote_clients.json"))
    @Synchronized override fun load(): List<PairedClientRecord> {
        if (!file.baseFile.exists()) return emptyList()
        return try {
            file.openRead().bufferedReader().use { RemoteProtocol.json.decodeFromString(it.readText()) }
        } catch (_: kotlinx.serialization.SerializationException) {
            emptyList() // Fail closed: corrupt records grant no client access.
        } catch (_: java.io.IOException) {
            emptyList()
        }
    }
    @Synchronized override fun save(clients: List<PairedClientRecord>) {
        writeAtomic(file, RemoteProtocol.json.encodeToString(clients))
    }
}

private fun writeAtomic(file: AtomicFile, value: String) {
    val stream = file.startWrite()
    try {
        stream.write(value.toByteArray(Charsets.UTF_8))
        file.finishWrite(stream)
    } catch (failure: Throwable) {
        file.failWrite(stream)
        throw failure
    }
}

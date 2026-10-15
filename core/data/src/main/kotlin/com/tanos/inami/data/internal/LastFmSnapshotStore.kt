package com.tanos.inami.data.internal

import android.content.Context
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal data class LastFmSnapshot<T>(val value: T, val savedAtMs: Long)

@Singleton
internal class LastFmSnapshotStore @Inject constructor(
    @ApplicationContext context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val directory = File(context.filesDir, DIRECTORY)

    suspend fun <T> read(username: String, name: String, serializer: KSerializer<T>): LastFmSnapshot<T>? =
        withContext(ioDispatcher) {
            val file = fileFor(username, name)
            if (!file.exists()) return@withContext null
            runCatching {
                val envelope = json.decodeFromString(Envelope.serializer(serializer), file.readText())
                LastFmSnapshot(envelope.value, envelope.savedAtMs)
            }.getOrElse {
                file.delete()
                null
            }
        }

    suspend fun <T> write(username: String, name: String, serializer: KSerializer<T>, value: T) {
        withContext(ioDispatcher) {
            runCatching {
                directory.mkdirs()
                val target = fileFor(username, name)
                val temp = File(directory, "${target.name}.tmp")
                temp.writeText(json.encodeToString(Envelope.serializer(serializer), Envelope(value, System.currentTimeMillis())))
                if (!temp.renameTo(target)) {
                    target.delete()
                    temp.renameTo(target)
                }
            }
        }
    }

    suspend fun clear(username: String) {
        withContext(ioDispatcher) {
            val prefix = accountKey(username)
            directory.listFiles()?.filter { it.name.startsWith(prefix) }?.forEach(File::delete)
        }
    }

    private fun fileFor(username: String, name: String) = File(directory, "${accountKey(username)}_$name.json")

    private fun accountKey(username: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(username.trim().lowercase().toByteArray())
            .take(8)
            .joinToString("") { "%02x".format(it) }

    @Serializable
    private data class Envelope<T>(val value: T, val savedAtMs: Long)

    private companion object {
        const val DIRECTORY = "lastfm_snapshots"
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }
    }
}

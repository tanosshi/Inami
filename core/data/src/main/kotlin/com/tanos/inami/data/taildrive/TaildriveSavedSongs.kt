package com.tanos.inami.data.taildrive

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.AtomicFiles
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Singleton
internal class TaildriveSavedSongs @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val file = File(context.filesDir, "taildrive/saved-songs.json")
    private val state = MutableStateFlow<Map<String, String>?>(null)
    private val mutex = Mutex()

    fun observe(): Flow<Map<String, String>> = state.onStart { load() }.filterNotNull()

    suspend fun snapshot(): Map<String, String> = load()

    suspend fun existingCopy(key: String): String? {
        val uri = load()[key] ?: return null
        val exists = withContext(ioDispatcher) {
            runCatching { DocumentFile.fromSingleUri(context, Uri.parse(uri))?.let { it.exists() && it.length() > 0 } }
                .getOrNull() == true
        }
        if (!exists) remove(key)
        return uri.takeIf { exists }
    }

    suspend fun put(key: String, uri: String) = update { it + (key to uri) }

    suspend fun remove(key: String) = update { it - key }

    private suspend fun load(): Map<String, String> {
        state.value?.let { return it }
        return mutex.withLock {
            state.value ?: withContext(ioDispatcher) { read() }.also { state.value = it }
        }
    }

    private suspend fun update(change: (Map<String, String>) -> Map<String, String>) {
        load()
        mutex.withLock {
            val current = state.value.orEmpty()
            val next = change(current)
            if (next == current) return
            state.value = next
            withContext(ioDispatcher) {
                runCatching { AtomicFiles.write(file.toPath(), json.encodeToString(serializer, next).toByteArray()) }
                    .onFailure { Log.w(TAG, "Couldn't save the Taildrive download list", it) }
            }
        }
    }

    private fun read(): Map<String, String> = runCatching {
        if (file.exists()) json.decodeFromString(serializer, file.readText()) else emptyMap()
    }.getOrElse {
        Log.w(TAG, "Taildrive download list was unreadable; starting fresh", it)
        emptyMap()
    }

    private companion object {
        const val TAG = "TaildriveSavedSongs"
        val json = Json { ignoreUnknownKeys = true }
        val serializer = MapSerializer(String.serializer(), String.serializer())
    }
}

package com.tanos.inami.data.internal

import android.content.Context
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Seed key to provider video id, kept on disk. A library seed has no video id of its own, so without this the
 * first rail load after every app start paid a provider search before the radio could even begin.
 */
@Singleton
internal class RailSeedIdStore @Inject constructor(
    @ApplicationContext context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val file = File(context.filesDir, FILE_NAME)
    private val mutex = Mutex()
    private val entries = object : LinkedHashMap<String, String>(INITIAL_CAPACITY, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>): Boolean =
            size > MAX_ENTRIES
    }
    private var loaded = false

    suspend fun get(key: String): String? = withContext(ioDispatcher) {
        mutex.withLock {
            loadOnce()
            entries[key]
        }
    }

    suspend fun put(key: String, videoId: String) {
        withContext(ioDispatcher) {
            mutex.withLock {
                loadOnce()
                if (entries[key] == videoId) return@withLock
                entries[key] = videoId
                persist()
            }
        }
    }

    private fun loadOnce() {
        if (loaded) return
        loaded = true
        val text = runCatching { if (file.exists()) file.readText() else "" }.getOrDefault("")
        if (text.isBlank()) return
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return
        json.keys().forEach { key ->
            json.optString(key).takeIf(String::isNotBlank)?.let { videoId -> entries[key] = videoId }
        }
    }

    private fun persist() {
        runCatching {
            val json = JSONObject()
            entries.forEach { (key, videoId) -> json.put(key, videoId) }
            val text = json.toString()
            val temp = File(file.parentFile, "$FILE_NAME.tmp")
            temp.writeText(text)
            if (!temp.renameTo(file)) {
                file.writeText(text)
                temp.delete()
            }
        }
    }

    private companion object {
        const val FILE_NAME = "rail_seed_video_ids.json"
        const val INITIAL_CAPACITY = 64
        const val MAX_ENTRIES = 200
    }
}

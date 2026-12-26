package com.tanos.inami.data.servers

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.tanos.inami.model.ServerLibraryMode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Serializable
internal data class ServerLibraryEntry(
    val mode: ServerLibraryMode = ServerLibraryMode.OFF,
    val lastRunAtMs: Long = 0L,
    val songCount: Int = 0,
    /** An update was asked for and hasn't started. */
    val requested: Boolean = false,
    /** Switched off, and its songs still have to go. Kept until they are gone, also over a restart. */
    val leaving: Boolean = false,
    /** The Taildrive folder the songs came from. */
    val folder: String? = null,
    /** The download that saves all its songs. */
    val downloadId: String? = null,
) {
    val enabled: Boolean get() = mode != ServerLibraryMode.OFF

    fun isDue(nowMs: Long): Boolean = enabled && (requested || nowMs - lastRunAtMs > DAY_MS)

    internal companion object {
        private const val DAY_MS = 24 * 60 * 60 * 1_000L
    }
}

/** Which servers are part of the library. The first use opens a file, so it belongs on a background thread. */
@Singleton
internal class ServerLibraryStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val preferences: SharedPreferences by lazy { context.getSharedPreferences(NAME, Context.MODE_PRIVATE) }
    private val state by lazy { MutableStateFlow(read()) }

    val entries: StateFlow<Map<String, ServerLibraryEntry>> get() = state

    operator fun get(sourceId: String): ServerLibraryEntry = state.value[sourceId] ?: ServerLibraryEntry()

    @Synchronized
    fun update(sourceId: String, change: (ServerLibraryEntry) -> ServerLibraryEntry) {
        val next = change(get(sourceId))
        val entries = if (next.enabled || next.leaving) state.value + (sourceId to next) else state.value - sourceId
        if (entries == state.value) return
        state.value = entries
        preferences.edit { putString(KEY, JSON.encodeToString(SERIALIZER, entries)) }
    }

    /** Changes a source only while it is part of the library; one switched off meanwhile stays off. */
    fun updateEnabled(sourceId: String, change: (ServerLibraryEntry) -> ServerLibraryEntry) =
        update(sourceId) { if (it.enabled) change(it) else it }

    private fun read(): Map<String, ServerLibraryEntry> =
        runCatching { preferences.getString(KEY, null)?.let { JSON.decodeFromString(SERIALIZER, it) } }.getOrNull().orEmpty()

    private companion object {
        const val NAME = "server_library"
        const val KEY = "sources"
        val JSON = Json { ignoreUnknownKeys = true }
        val SERIALIZER = MapSerializer(String.serializer(), ServerLibraryEntry.serializer())
    }
}

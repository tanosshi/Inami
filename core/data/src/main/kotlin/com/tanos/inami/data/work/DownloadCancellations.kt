package com.tanos.inami.data.work

import android.content.Context
import com.tanos.inami.model.DownloadFailureKind
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Downloads the user cancelled or paused. Each download lane is one WorkManager chain, and cancelling a chained
 * request also cancels everything queued behind it, so a stop is recorded here and the worker ends itself instead.
 * Persisted so a stop survives a process restart before the queued worker gets its turn. A pause stays recorded
 * until the download is resumed, so its row keeps reading as paused after the worker ended.
 *
 * The reason a download failed is kept here too: WorkManager forgets ended work after a day.
 */
@Singleton
internal class DownloadCancellations @Inject constructor(@ApplicationContext context: Context) {
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }
    private val ids by lazy { MutableStateFlow(preferences.getStringSet(KEY_IDS, emptySet()).orEmpty().toSet()) }
    private val pausedIds by lazy { MutableStateFlow(preferences.getStringSet(KEY_PAUSED_IDS, emptySet()).orEmpty().toSet()) }

    private val failurePreferences by lazy { context.getSharedPreferences(FAILURE_PREFERENCES, Context.MODE_PRIVATE) }
    private val failed by lazy { MutableStateFlow(readFailures()) }

    val cancelled: StateFlow<Set<String>> get() = ids.asStateFlow()

    val paused: StateFlow<Set<String>> get() = pausedIds.asStateFlow()

    /** The worker for [downloadId] should stop now, for a cancel or a pause. */
    operator fun contains(downloadId: String): Boolean = downloadId in ids.value || downloadId in pausedIds.value

    fun isPaused(downloadId: String): Boolean = downloadId in pausedIds.value

    fun cancel(downloadIds: Collection<String>) = synchronized(this) {
        write(KEY_PAUSED_IDS, pausedIds, pausedIds.value - downloadIds.toSet())
        write(KEY_IDS, ids, ids.value + downloadIds)
    }

    /** By download id. */
    val failures: StateFlow<Map<String, DownloadFailure>> get() = failed.asStateFlow()

    fun fail(downloadId: String, failure: DownloadFailure) = synchronized(this) {
        failed.value += downloadId to failure
        failurePreferences.edit().putString(downloadId, json.encodeToString(DownloadFailure.serializer(), failure)).apply()
    }

    fun clearFailures(downloadIds: Collection<String>) = synchronized(this) {
        val known = downloadIds.filter { it in failed.value }
        if (known.isEmpty()) return@synchronized
        failed.value -= known.toSet()
        failurePreferences.edit().apply { known.forEach(::remove) }.apply()
    }

    fun consume(downloadId: String) = synchronized(this) { write(KEY_IDS, ids, ids.value - downloadId) }

    fun pause(downloadId: String) = synchronized(this) { write(KEY_PAUSED_IDS, pausedIds, pausedIds.value + downloadId) }

    fun clearPause(downloadId: String) = synchronized(this) { write(KEY_PAUSED_IDS, pausedIds, pausedIds.value - downloadId) }

    private fun write(key: String, flow: MutableStateFlow<Set<String>>, next: Set<String>) {
        if (next == flow.value) return
        flow.value = next
        preferences.edit().putStringSet(key, next).apply()
    }

    private fun readFailures(): Map<String, DownloadFailure> = failurePreferences.all.mapNotNull { (id, saved) ->
        runCatching { json.decodeFromString(DownloadFailure.serializer(), saved as String) }.getOrNull()?.let { id to it }
    }.toMap()

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        const val FAILURE_PREFERENCES = "download_failures"
        const val PREFERENCES = "download_cancellations"
        const val KEY_IDS = "ids"
        const val KEY_PAUSED_IDS = "paused_ids"
    }
}

@Serializable
internal data class DownloadFailure(
    val reason: String,
    val kind: DownloadFailureKind,
    val recoveryAction: String? = null,
    val failedAtMs: Long = 0L,
)

package com.tanos.inami.data.work

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Downloads the user cancelled or paused. Each download lane is one WorkManager chain, and cancelling a chained
 * request also cancels everything queued behind it, so a stop is recorded here and the worker ends itself instead.
 * Persisted so a stop survives a process restart before the queued worker gets its turn. A pause stays recorded
 * until the download is resumed, so its row keeps reading as paused after the worker ended.
 */
@Singleton
internal class DownloadCancellations @Inject constructor(@ApplicationContext context: Context) {
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }
    private val ids by lazy { MutableStateFlow(preferences.getStringSet(KEY_IDS, emptySet()).orEmpty().toSet()) }
    private val pausedIds by lazy { MutableStateFlow(preferences.getStringSet(KEY_PAUSED_IDS, emptySet()).orEmpty().toSet()) }

    val cancelled: StateFlow<Set<String>> get() = ids.asStateFlow()

    val paused: StateFlow<Set<String>> get() = pausedIds.asStateFlow()

    /** The worker for [downloadId] should stop now, for a cancel or a pause. */
    operator fun contains(downloadId: String): Boolean = downloadId in ids.value || downloadId in pausedIds.value

    fun isPaused(downloadId: String): Boolean = downloadId in pausedIds.value

    fun cancel(downloadIds: Collection<String>) = synchronized(this) {
        write(KEY_PAUSED_IDS, pausedIds, pausedIds.value - downloadIds.toSet())
        write(KEY_IDS, ids, ids.value + downloadIds)
    }

    fun consume(downloadId: String) = synchronized(this) { write(KEY_IDS, ids, ids.value - downloadId) }

    fun pause(downloadId: String) = synchronized(this) { write(KEY_PAUSED_IDS, pausedIds, pausedIds.value + downloadId) }

    fun clearPause(downloadId: String) = synchronized(this) { write(KEY_PAUSED_IDS, pausedIds, pausedIds.value - downloadId) }

    private fun write(key: String, flow: MutableStateFlow<Set<String>>, next: Set<String>) {
        if (next == flow.value) return
        flow.value = next
        preferences.edit().putStringSet(key, next).apply()
    }

    private companion object {
        const val PREFERENCES = "download_cancellations"
        const val KEY_IDS = "ids"
        const val KEY_PAUSED_IDS = "paused_ids"
    }
}

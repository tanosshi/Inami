package com.tanos.inami.data.work

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Downloads the user cancelled. Each download lane is one WorkManager chain, and cancelling a chained request
 * also cancels everything queued behind it, so a cancel is recorded here and the worker ends itself instead.
 * Persisted so a cancel survives a process restart before the queued worker gets its turn.
 */
@Singleton
internal class DownloadCancellations @Inject constructor(@ApplicationContext context: Context) {
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }
    private val ids by lazy { MutableStateFlow(preferences.getStringSet(KEY_IDS, emptySet()).orEmpty().toSet()) }

    val cancelled: StateFlow<Set<String>> get() = ids.asStateFlow()

    operator fun contains(downloadId: String): Boolean = downloadId in ids.value

    fun cancel(downloadId: String) = update { it + downloadId }

    fun consume(downloadId: String) = update { it - downloadId }

    private fun update(transform: (Set<String>) -> Set<String>) = synchronized(this) {
        val next = transform(ids.value)
        if (next == ids.value) return@synchronized
        ids.value = next
        preferences.edit().putStringSet(KEY_IDS, next).apply()
    }

    private companion object {
        const val PREFERENCES = "download_cancellations"
        const val KEY_IDS = "ids"
    }
}

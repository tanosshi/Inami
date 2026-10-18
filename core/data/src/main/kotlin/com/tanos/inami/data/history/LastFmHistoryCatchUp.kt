package com.tanos.inami.data.history

import android.content.Context
import android.net.ConnectivityManager
import com.tanos.inami.data.LastFmImportNetworkPolicy
import com.tanos.inami.database.LastFmHistoryDao
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Checks for scrobbles made since the last visit each time the app starts, once the full history is on the device.
 * It downloads newest first and runs in the background without a notification. Screens keep what they already
 * show; the new plays count from the next time the user refreshes.
 */
@Singleton
class LastFmHistoryCatchUp @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val engine: LastFmHistoryImportEngine,
    private val dao: LastFmHistoryDao,
) {
    suspend fun run(username: String) {
        val import = dao.importFor(username.trim()) ?: return
        // A first download that never finished is resumed by its own job, and a paused one stays paused.
        if (!import.wasCompletedBefore() || import.state == LastFmHistoryImportEngine.STATE_PAUSED) return
        val lastRequestMs = import.lastSuccessfulRequestAtEpochMs ?: 0L
        if (System.currentTimeMillis() - lastRequestMs < MIN_INTERVAL_MS) return
        val policy = runCatching { LastFmImportNetworkPolicy.valueOf(import.networkPolicy) }
            .getOrDefault(LastFmImportNetworkPolicy.ANY)
        if (policy == LastFmImportNetworkPolicy.UNMETERED && isMetered()) return
        engine.runQuickIncrementalImport(import.username, policy)
    }

    private fun isMetered(): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true

    private companion object {
        const val MIN_INTERVAL_MS = 2 * 60 * 1_000L
    }
}

package com.tanos.inami.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.tanos.inami.data.internal.SettingsDataStore
import com.tanos.inami.data.scan.LibraryIndexer
import com.tanos.inami.data.scan.MediaStoreScanner
import com.tanos.inami.data.scan.SafScanner
import com.tanos.inami.model.ScanSource
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

@HiltWorker
internal class LibraryScanWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val mediaStoreScanner: MediaStoreScanner,
    private val safScanner: SafScanner,
    private val indexer: LibraryIndexer,
    private val settingsStore: SettingsDataStore,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        val source = inputData.getString(KEY_SOURCE)?.let {
            runCatching { ScanSource.valueOf(it) }.getOrNull()
        }

        // Surface the discovery phase immediately — walking a big SAF tree can take a while before
        indexer.scanState.value = com.tanos.inami.data.ScanState.Scanning(scanned = 0, total = 0)

        val ignoredTrees = settingsStore.ignoredSafTrees.first()
        val items = buildList {
            if (source == null || source == ScanSource.MEDIA_STORE) {
                addAll(mediaStoreScanner.scan(ignoredTrees))
            }
            if (source == null || source == ScanSource.SAF_TREE) {
                val trees = settingsStore.safTrees.first()
                if (trees.isNotEmpty()) addAll(safScanner.scan(trees, ignoredTrees))
            }
        }
        indexer.index(items)
        Result.success()
    }.getOrElse {
        indexer.scanState.value = com.tanos.inami.data.ScanState.Error(it.message ?: "Scan failed")
        // Retry transient failures (e.g. cursor closed mid-scan) with WorkManager backoff.
        Result.retry()
    }

    companion object {
        const val KEY_SOURCE = "scan_source"
        const val UNIQUE_PERIODIC = "inami_library_periodic_scan"
        const val UNIQUE_ONE_SHOT = "inami_library_oneshot_scan"
    }
}

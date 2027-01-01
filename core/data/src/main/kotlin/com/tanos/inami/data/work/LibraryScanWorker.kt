package com.tanos.inami.data.work

import com.tanos.inami.data.internal.AudioPermissionChecker
import com.tanos.inami.data.scan.ScanCoverage
import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.tanos.inami.data.MetadataRepository
import com.tanos.inami.data.PhoneMemory
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.audio.AudioIndexController
import com.tanos.inami.data.internal.SettingsDataStore
import com.tanos.inami.data.internal.MediaStoreChangeTracker
import com.tanos.inami.data.scan.LibraryIndexer
import com.tanos.inami.data.scan.MediaStoreScanner
import com.tanos.inami.data.scan.RawScanItem
import com.tanos.inami.data.scan.SafScanner
import com.tanos.inami.model.ScanSource
import dagger.Lazy
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.ForegroundInfo
import com.tanos.inami.data.scan.DuplicateHiding

@HiltWorker
internal class LibraryScanWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val mediaStoreScanner: MediaStoreScanner,
    private val safScanner: SafScanner,
    private val indexer: LibraryIndexer,
    private val settingsStore: SettingsDataStore,
    private val mediaStoreChangeTracker: MediaStoreChangeTracker,
    private val audioIndex: AudioIndexController,
    private val audioPermissionChecker: AudioPermissionChecker,
    private val metadataRepository: Lazy<MetadataRepository>,
    private val phoneMemory: PhoneMemory,
    private val duplicates: DuplicateHiding,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val quiet = inputData.getBoolean(KEY_QUIET, false)
        val source = inputData.getString(KEY_SOURCE)?.let { name -> ScanSource.entries.firstOrNull { it.name == name } }
        return try {
            if (quiet) scan(source, quiet = true) else indexer.shown { scan(source, quiet = false) }
            if (source != ScanSource.SAF_TREE) phoneMemory.scannedLibrary()
            Result.success()
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (error: Throwable) {
            Log.w(TAG, "Library scan failed", error)
            if (!quiet) indexer.scanState.value = ScanState.Error(error.toScanErrorMessage())
            // Retry transient failures (e.g. cursor closed mid-scan) with WorkManager backoff.
            // Error subtypes (LinkageError etc.) are permanent — retrying can never succeed.
            if (error is Exception) Result.retry() else Result.failure()
        }
    }

    /** Android 11 and older run a scan the user asked for as a foreground service, and ask for this first. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Library scan", NotificationManager.IMPORTANCE_LOW),
        )
        val notification = Notification.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(com.tanos.inami.common.R.drawable.ic_notification_app)
            .setContentTitle("Looking for your music")
            .setProgress(0, 0, true)
            .setOngoing(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private suspend fun scan(source: ScanSource?, quiet: Boolean) {
        val audioBefore = mediaStoreChangeTracker.currentAudio()
        val ignoredTrees = settingsStore.ignoredSafTrees.first()
        val quickLaunch = inputData.getBoolean(KEY_QUICK_LAUNCH, false)
        if (quickLaunch) {
            val journaledIds = settingsStore.debugCorruptedSongIds.first()
                .mapNotNullTo(mutableSetOf()) { it.toLongOrNull() }
            val repairIds = journaledIds + indexer.findLegacyDebugCorruption()
            val safItems = if (indexer.requiresSafRecovery(repairIds)) {
                safScanner.scan(settingsStore.safTrees.first(), ignoredTrees).items
            } else {
                emptyList()
            }
            val mediaStoreItems = mediaStoreScanner.scan(ignoredTrees)
            val done = indexer.refreshOnLaunch(mediaStoreItems + safItems, repairIds, mediaStoreCoverage(), quiet)
            settingsStore.edit { it.setDebugCorruptedSongIds(emptySet()) }
            mediaStoreChangeTracker.markSynced(audioBefore)
            runMetadataBackfillIfNeeded(mediaStoreItems)
            duplicates.recheck()
            followUp(done.added)
            return
        }

        val readsMediaStore = source != ScanSource.SAF_TREE
        val readsFolders = source != ScanSource.MEDIA_STORE
        val trees = if (readsFolders) settingsStore.safTrees.first() else emptySet()
        val listed = if (readsMediaStore) mediaStoreScanner.scan(ignoredTrees) else emptyList()
        val picked = safScanner.scan(trees, ignoredTrees)
        val items = listed + picked.items
        val removal = if (inputData.getBoolean(KEY_REMOVE_MISSING, true)) {
            ScanCoverage(
                mediaStore = readsMediaStore && mediaStoreCoverage().mediaStore,
                folders = readsFolders,
                unreadable = picked.unreadable,
            )
        } else {
            null
        }
        val done = indexer.index(items, removal, quiet)
        if (source == null || source == ScanSource.MEDIA_STORE) {
            mediaStoreChangeTracker.markSynced(audioBefore)
            runMetadataBackfillIfNeeded(items)
            if (source == null && settingsStore.metadataBackfillVersion.first() < FULL_SCAN_REPAIR_VERSION) {
                settingsStore.edit { it.setMetadataBackfillVersion(FULL_SCAN_REPAIR_VERSION) }
            }
        }
        duplicates.recheck()
        followUp(done.added)
    }

    /** Without the permission MediaStore lists almost nothing, which doesn't mean the songs are gone. */
    private fun mediaStoreCoverage() = ScanCoverage(mediaStore = audioPermissionChecker.isGranted(), folders = false)

    /**
     * A scan is the moment new songs appear: the audio index follows it so Smart Shuffle never ranks on nulls, and
     * automatic enrichment picks them up. Neither may fail a finished scan.
     */
    private suspend fun followUp(added: Int) {
        runCatching { audioIndex.schedule() }
        // An earlier attempt may have added songs before it was stopped; this one no longer counts them.
        val mayHaveNewSongs = added > 0 || runAttemptCount > 0
        val catchUp = inputData.getBoolean(KEY_CATCH_UP, false)
        if (mayHaveNewSongs || catchUp) runCatching { metadataRepository.get().enrichNewSongs(catchUp = !mayHaveNewSongs) }
    }

    /** One-shot per [CURRENT_METADATA_BACKFILL_VERSION]; version saved only after completion so it is retried if interrupted. */
    private suspend fun runMetadataBackfillIfNeeded(mediaStoreItems: List<RawScanItem>) {
        val version = settingsStore.metadataBackfillVersion.first()
        if (version >= CURRENT_METADATA_BACKFILL_VERSION) return
        if (version < 1) indexer.backfillMissingMetadata()
        indexer.repairFolderAlbums(mediaStoreItems)
        settingsStore.edit { it.setMetadataBackfillVersion(CURRENT_METADATA_BACKFILL_VERSION) }
    }

    private fun Throwable.toScanErrorMessage(): String = when (this) {
        is LinkageError -> "Inami isn't installed correctly. Install it again, then scan once more."
        is SecurityException -> "Inami isn't allowed to read the music on this phone."
        else -> "Your music couldn't be read. Try scanning again."
    }

    companion object {
        private const val TAG = "InamiScan"
        private const val CHANNEL_ID = "library_scan"
        private const val NOTIFICATION_ID = 7_410
        const val KEY_SOURCE = "scan_source"
        const val KEY_REMOVE_MISSING = "remove_missing"
        const val KEY_QUICK_LAUNCH = "quick_launch"

        /** Nobody waits for this scan, so it doesn't show as an activity. */
        const val KEY_QUIET = "quiet"

        /** Only the periodic scan also enriches songs an earlier run missed; pulling to refresh must not start that. */
        const val KEY_CATCH_UP = "enrich_catch_up"
        const val CURRENT_METADATA_BACKFILL_VERSION = 2

        /** One full scan repairs what older versions left: songs missing from one source, and dates never kept. */
        const val FULL_SCAN_REPAIR_VERSION = 4
        const val UNIQUE_PERIODIC = "inami_library_periodic_scan"
        const val UNIQUE_ONE_SHOT = "inami_library_oneshot_scan"
    }
}

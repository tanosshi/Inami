package com.tanos.inami.data.work

import com.tanos.inami.data.internal.AudioPermissionChecker
import com.tanos.inami.data.scan.ScanCoverage
import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.tanos.inami.data.MetadataRepository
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
import kotlinx.coroutines.flow.first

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
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        val source = inputData.getString(KEY_SOURCE)?.let {
            runCatching { ScanSource.valueOf(it) }.getOrNull()
        }

        val ignoredTrees = settingsStore.ignoredSafTrees.first()
        val quiet = inputData.getBoolean(KEY_QUIET, false)
        val quickLaunch = inputData.getBoolean(KEY_QUICK_LAUNCH, false)
        if (quickLaunch) {
            val journaledIds = settingsStore.debugCorruptedSongIds.first()
                .mapNotNullTo(mutableSetOf()) { it.toLongOrNull() }
            val repairIds = journaledIds + indexer.findLegacyDebugCorruption()
            val safItems = if (indexer.requiresSafRecovery(repairIds)) {
                indexer.scanState.value = com.tanos.inami.data.ScanState.Scanning(0, repairIds.size)
                safScanner.scan(settingsStore.safTrees.first(), ignoredTrees)
            } else {
                emptyList()
            }
            val mediaStoreItems = mediaStoreScanner.scan(ignoredTrees)
            indexer.refreshOnLaunch(mediaStoreItems + safItems, repairIds, quiet = quiet)
            settingsStore.edit { it.setDebugCorruptedSongIds(emptySet()) }
            mediaStoreChangeTracker.markCurrentAudioCountSynced()
            runMetadataBackfillIfNeeded(mediaStoreItems)
            hideDuplicatesIfEnabled()
            followUp()
            return@runCatching Result.success()
        }

        if (!quiet) indexer.scanState.value = com.tanos.inami.data.ScanState.Scanning(scanned = 0, total = 0)
        val readsMediaStore = source != ScanSource.SAF_TREE
        val readsFolders = source != ScanSource.MEDIA_STORE
        val trees = if (readsFolders) settingsStore.safTrees.first() else emptySet()
        val items = buildList {
            if (readsMediaStore) addAll(mediaStoreScanner.scan(ignoredTrees))
            if (trees.isNotEmpty()) addAll(safScanner.scan(trees, ignoredTrees))
        }
        val removal = if (inputData.getBoolean(KEY_REMOVE_MISSING, true)) {
            ScanCoverage(
                // Without the permission MediaStore lists almost nothing, which doesn't mean the songs are gone.
                mediaStore = readsMediaStore && audioPermissionChecker.isGranted(),
                folders = readsFolders,
                unreadableFolders = safScanner.unreadable(trees),
            )
        } else {
            null
        }
        indexer.index(items, removal, quiet)
        if (source == null || source == ScanSource.MEDIA_STORE) {
            mediaStoreChangeTracker.markCurrentAudioCountSynced()
            runMetadataBackfillIfNeeded(items)
            if (source == null && settingsStore.metadataBackfillVersion.first() < FULL_SCAN_REPAIR_VERSION) {
                settingsStore.edit { it.setMetadataBackfillVersion(FULL_SCAN_REPAIR_VERSION) }
            }
        }
        hideDuplicatesIfEnabled()
        followUp()
        Result.success()
    }.getOrElse {
        if (!inputData.getBoolean(KEY_QUIET, false)) {
            indexer.scanState.value = com.tanos.inami.data.ScanState.Error(it.toScanErrorMessage())
        }
        // Retry transient failures (e.g. cursor closed mid-scan) with WorkManager backoff.
        // Error subtypes (LinkageError etc.) are permanent — retrying can never succeed.
        if (it is Exception) Result.retry() else Result.failure()
    }

    /**
     * A scan is the moment new songs appear: the audio index follows it so Smart Shuffle never ranks on nulls, and
     * automatic enrichment picks them up. Neither may fail a finished scan.
     */
    private suspend fun followUp() {
        runCatching { audioIndex.schedule() }
        runCatching { metadataRepository.get().enrichNewSongs() }
    }

    /** Re-hides duplicates after every scan — the indexer's REPLACE upserts resurrect hidden rows. */
    private suspend fun hideDuplicatesIfEnabled() {
        if (settingsStore.hideDuplicatesEnabled.first()) indexer.hideDuplicates(settingsStore.duplicateRules.first())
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
        is LinkageError -> "Scan failed because of an inconsistent app build. Please reinstall the app and try again."
        is SecurityException -> "Scan failed: media access permission is missing."
        else -> message ?: "Scan failed"
    }

    companion object {
        const val KEY_SOURCE = "scan_source"
        const val KEY_REMOVE_MISSING = "remove_missing"
        const val KEY_QUICK_LAUNCH = "quick_launch"

        /** Nobody waits for this scan, so it doesn't show as an activity. */
        const val KEY_QUIET = "quiet"
        const val CURRENT_METADATA_BACKFILL_VERSION = 2

        /** Scans of one source used to drop the songs of the other; one full scan brings them back. */
        const val FULL_SCAN_REPAIR_VERSION = 3
        const val UNIQUE_PERIODIC = "inami_library_periodic_scan"
        const val UNIQUE_ONE_SHOT = "inami_library_oneshot_scan"
    }
}

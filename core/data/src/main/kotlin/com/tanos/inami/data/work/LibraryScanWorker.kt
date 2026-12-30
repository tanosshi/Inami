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

    private suspend fun scan(source: ScanSource?, quiet: Boolean) {
        val ignoredTrees = settingsStore.ignoredSafTrees.first()
        val quickLaunch = inputData.getBoolean(KEY_QUICK_LAUNCH, false)
        if (quickLaunch) {
            val journaledIds = settingsStore.debugCorruptedSongIds.first()
                .mapNotNullTo(mutableSetOf()) { it.toLongOrNull() }
            val repairIds = journaledIds + indexer.findLegacyDebugCorruption()
            val safItems = if (indexer.requiresSafRecovery(repairIds)) {
                safScanner.scan(settingsStore.safTrees.first(), ignoredTrees)
            } else {
                emptyList()
            }
            val mediaStoreItems = mediaStoreScanner.scan(ignoredTrees)
            val done = indexer.refreshOnLaunch(mediaStoreItems + safItems, repairIds, quiet = quiet)
            settingsStore.edit { it.setDebugCorruptedSongIds(emptySet()) }
            mediaStoreChangeTracker.markCurrentAudioCountSynced()
            runMetadataBackfillIfNeeded(mediaStoreItems)
            hideDuplicatesIfEnabled()
            followUp(done.added)
            return
        }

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
        val done = indexer.index(items, removal, quiet)
        if (source == null || source == ScanSource.MEDIA_STORE) {
            mediaStoreChangeTracker.markCurrentAudioCountSynced()
            runMetadataBackfillIfNeeded(items)
            if (source == null && settingsStore.metadataBackfillVersion.first() < FULL_SCAN_REPAIR_VERSION) {
                settingsStore.edit { it.setMetadataBackfillVersion(FULL_SCAN_REPAIR_VERSION) }
            }
        }
        hideDuplicatesIfEnabled()
        followUp(done.added)
    }

    /**
     * A scan is the moment new songs appear: the audio index follows it so Smart Shuffle never ranks on nulls, and
     * automatic enrichment picks them up. Neither may fail a finished scan.
     */
    private suspend fun followUp(added: Int) {
        runCatching { audioIndex.schedule() }
        // An earlier attempt may have added songs before it was stopped; this one no longer counts them.
        val mayHaveNewSongs = added > 0 || runAttemptCount > 0
        if (inputData.getBoolean(KEY_ENRICH_ONLY_IF_ADDED, false) && !mayHaveNewSongs) return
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
        is LinkageError -> "Inami isn't installed correctly. Install it again, then scan once more."
        is SecurityException -> "Inami isn't allowed to read the music on this phone."
        else -> "Your music couldn't be read. Try scanning again."
    }

    companion object {
        private const val TAG = "InamiScan"
        const val KEY_SOURCE = "scan_source"
        const val KEY_REMOVE_MISSING = "remove_missing"
        const val KEY_QUICK_LAUNCH = "quick_launch"

        /** Nobody waits for this scan, so it doesn't show as an activity. */
        const val KEY_QUIET = "quiet"

        /** Set on scans the app starts by itself on launch or a file change: without new songs they start no enrichment. */
        const val KEY_ENRICH_ONLY_IF_ADDED = "enrich_only_if_added"
        const val CURRENT_METADATA_BACKFILL_VERSION = 2

        /** Scans of one source used to drop the songs of the other; one full scan brings them back. */
        const val FULL_SCAN_REPAIR_VERSION = 3
        const val UNIQUE_PERIODIC = "inami_library_periodic_scan"
        const val UNIQUE_ONE_SHOT = "inami_library_oneshot_scan"
    }
}

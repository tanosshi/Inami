package com.tanos.inami.data.impl

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.internal.AudioPermissionChecker
import com.tanos.inami.data.internal.AudioPermissionStateTracker
import com.tanos.inami.data.internal.SettingsDataStore
import com.tanos.inami.data.internal.MediaStoreChangeTracker
import com.tanos.inami.data.internal.toSong
import com.tanos.inami.data.scan.LibraryIndexer
import com.tanos.inami.data.scan.MediaStoreScanner
import com.tanos.inami.data.scan.SafScanner
import com.tanos.inami.data.work.LibraryScanWorker
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.model.ScanSource
import com.tanos.inami.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.Lazy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import java.util.concurrent.atomic.AtomicBoolean
import android.provider.MediaStore

@Singleton
internal class LibraryRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsStore: SettingsDataStore,
    private val indexer: LibraryIndexer,
    private val mediaStoreScanner: MediaStoreScanner,
    private val safScanner: SafScanner,
    private val songDao: SongDao,
    private val albumDao: AlbumDao,
    private val artistDao: ArtistDao,
    private val genreDao: GenreDao,
    private val metadataCacheDao: MetadataCacheDao,
    private val workManager: Lazy<WorkManager>,
    private val mediaStoreChangeTracker: MediaStoreChangeTracker,
    private val audioPermissionChecker: AudioPermissionChecker,
    private val audioPermissionStateTracker: AudioPermissionStateTracker,
    @ApplicationScope private val applicationScope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : LibraryRepository {

    private val observingMediaStore = AtomicBoolean(false)
    private var mediaStoreChangeJob: Job? = null
    private val mediaStoreObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            onChange(selfChange, null)
        }

        override fun onChange(selfChange: Boolean, uri: Uri?) {
            mediaStoreChangeJob?.cancel()
            mediaStoreChangeJob = applicationScope.launch(ioDispatcher) {
                // File copies often produce several MediaStore notifications. Let them settle and scan once.
                delay(MEDIA_STORE_DEBOUNCE_MS)
                enqueueScan(
                    source = ScanSource.MEDIA_STORE,
                    removeMissing = true,
                    quickLaunch = true,
                    replaceExisting = false,
                )
            }
        }
    }

    override fun observeScanState(): Flow<ScanState> = indexer.scanState

    override suspend fun addSafTree(treeUri: String) = withContext(ioDispatcher) {
        persistTreeAccess(Uri.parse(treeUri))
        val trees = settingsStore.safTrees.first().toMutableSet().apply { add(treeUri) }
        settingsStore.edit { it.setSafTrees(trees) }
        indexer.scanState.value = ScanState.Scanning(scanned = 0, total = 0)
        val ignoredTrees = settingsStore.ignoredSafTrees.first()
        indexer.index(
            safScanner.scan(listOf(treeUri), ignoredTrees),
            removeMissing = false,
        )
        Unit
    }

    /**
     * Persists read always, write when the picker granted it. Requesting both at once throws when the
     * provider offers read-only access, which would otherwise drop the tree's grant entirely.
     */
    private fun persistTreeAccess(uri: Uri) {
        val resolver = context.contentResolver
        val writePersisted = runCatching {
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.isSuccess
        if (!writePersisted) {
            runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    override suspend fun removeSafTree(treeUri: String) = withContext(ioDispatcher) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(treeUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        val trees = settingsStore.safTrees.first().toMutableSet().apply { remove(treeUri) }
        settingsStore.edit { it.setSafTrees(trees) }
    }

    override fun observeSafTrees(): Flow<List<String>> =
        settingsStore.safTrees.map { it.toList().sorted() }

    override suspend fun addIgnoredSafTree(treeUri: String) = withContext(ioDispatcher) {
        val trees = settingsStore.ignoredSafTrees.first().toMutableSet().apply { add(treeUri) }
        settingsStore.edit { it.setIgnoredSafTrees(trees) }
    }

    override suspend fun removeIgnoredSafTree(treeUri: String) = withContext(ioDispatcher) {
        val trees = settingsStore.ignoredSafTrees.first().toMutableSet().apply { remove(treeUri) }
        settingsStore.edit { it.setIgnoredSafTrees(trees) }
    }

    override fun observeIgnoredSafTrees(): Flow<List<String>> =
        settingsStore.ignoredSafTrees.map { it.toList().sorted() }

    override suspend fun rescan(source: ScanSource?): InamiResult<Unit> = withContext(ioDispatcher) {
        enqueueScan(source = source, removeMissing = true)
    }

    override suspend fun refreshOnLaunch(): InamiResult<Unit> = withContext(ioDispatcher) {
        val permissionGranted = audioPermissionChecker.isGranted()
        onAudioPermissionState(permissionGranted)
        if (!permissionGranted) return@withContext InamiResult.Success(Unit)
        // The first frames own the CPU and the database; a change that happened while the app was closed can wait.
        delay(LAUNCH_CHANGE_CHECK_DELAY_MS)
        if (!mediaStoreChangeTracker.hasAudioCountChanged(databaseHasSongs = songDao.activeCount() > 0)) {
            return@withContext InamiResult.Success(Unit)
        }
        enqueueScan(
            source = ScanSource.MEDIA_STORE,
            removeMissing = true,
            quickLaunch = false,
            replaceExisting = true,
            expedited = false,
        )
    }

    override suspend fun onAudioPermissionState(granted: Boolean) = withContext(ioDispatcher) {
        val previous = audioPermissionStateTracker.lastGranted()
        audioPermissionStateTracker.record(granted)
        when {
            previous == null || previous == granted -> Unit
            !granted -> {
                songDao.markMediaStoreSongsUnavailable()
                Unit
            }
            else -> {
                songDao.markAllAvailable()
                val autoRescan = settingsStore.settings.first().autoRescanOnPermissionGrant
                if (autoRescan) {
                    enqueueScan(source = ScanSource.MEDIA_STORE, removeMissing = true)
                }
                Unit
            }
        }
    }

    override suspend fun removeDuplicatesNow(): Int = indexer.hideDuplicates(settingsStore.duplicateRules.first())

    override fun observeHiddenDuplicateCount(): Flow<Int> = songDao.observeHiddenDuplicateCount()

    override suspend fun unhideDuplicates() = indexer.unhideDuplicates()

    override fun startWatchingForChanges() {
        if (!observingMediaStore.compareAndSet(false, true)) return
        context.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            true,
            mediaStoreObserver,
        )
    }

    override suspend fun debugCorruptHalfLibrary(): Int = withContext(ioDispatcher) {
        val songs = songDao.getAllActive()
        val selected = songs.shuffled().take((songs.size + 1) / 2)
        selected.forEach { song ->
            val artworkFile = song.artworkUri
                ?.let(Uri::parse)
                ?.takeIf { it.scheme == "file" }
                ?.path
                ?.let(::File)
                ?.takeIf { it.isFile }
            val actions = buildList<suspend () -> Unit> {
                add { songDao.update(song.copy(artworkUri = null)) }
                add {
                    songDao.update(
                        song.copy(mediaUri = "debug-missing://song/${song.id}/${System.nanoTime()}"),
                    )
                }
                if (artworkFile != null) add { artworkFile.delete() }
            }
            actions.random().invoke()
        }
        val previouslyCorrupted = settingsStore.debugCorruptedSongIds.first()
        settingsStore.edit {
            it.setDebugCorruptedSongIds(
                previouslyCorrupted + selected.map { song -> song.id.toString() },
            )
        }
        selected.size
    }

    override suspend fun debugClearLibrary() = withContext(ioDispatcher) {
        songDao.clear()
        albumDao.clear()
        artistDao.clear()
        genreDao.clear()
        File(context.filesDir, "embedded_artwork").deleteRecursively()
        File(context.filesDir, com.tanos.inami.data.metadata.FetchedImageStore.DIR_NAME).deleteRecursively()
        com.tanos.inami.common.diagnostics.FakeLibrary.artworkDir(context).deleteRecursively()
        com.tanos.inami.common.diagnostics.FakeLibrary.artistArtDir(context).deleteRecursively()
        Unit
    }

    private fun enqueueScan(
        source: ScanSource?,
        removeMissing: Boolean,
        quickLaunch: Boolean = false,
        replaceExisting: Boolean = true,
        expedited: Boolean = true,
    ): InamiResult<Unit> {
        return runCatching {
            val requestBuilder = OneTimeWorkRequestBuilder<LibraryScanWorker>()
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInputData(
                    workDataOf(
                        LibraryScanWorker.KEY_SOURCE to source?.name,
                        LibraryScanWorker.KEY_REMOVE_MISSING to removeMissing,
                        LibraryScanWorker.KEY_QUICK_LAUNCH to quickLaunch,
                    ),
                )
            if (expedited && !quickLaunch) {
                requestBuilder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            workManager.get().enqueueUniqueWork(
                LibraryScanWorker.UNIQUE_ONE_SHOT,
                if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                requestBuilder.build(),
            )
        }.fold(
            onSuccess = { InamiResult.Success(Unit) },
            onFailure = { InamiResult.Error(it) },
        )
    }

    override fun schedulePeriodicScan() {
        val request = PeriodicWorkRequestBuilder<LibraryScanWorker>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.get().enqueueUniquePeriodicWork(
            LibraryScanWorker.UNIQUE_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    override fun cancelPeriodicScan() {
        workManager.get().cancelUniqueWork(LibraryScanWorker.UNIQUE_PERIODIC)
    }

    override fun observePeriodicScanScheduled(): Flow<Boolean> =
        workManager.get().getWorkInfosForUniqueWorkFlow(LibraryScanWorker.UNIQUE_PERIODIC)
            .map { infos -> infos.any { !it.state.isFinished } }

    private companion object {
        const val MEDIA_STORE_DEBOUNCE_MS = 1_500L

        /** Lets the launch frames finish before the launch library check opens the database and queries MediaStore. */
        const val LAUNCH_CHANGE_CHECK_DELAY_MS = 1_500L
    }

    override suspend fun songsNeedingEnrichment(limit: Int): List<Song> = withContext(ioDispatcher) {
        val ids = metadataCacheDao.songIdsNeedingEnrichment(limit)
        if (ids.isEmpty()) return@withContext emptyList()
        val songsById = songDao.getByIds(ids).associateBy { it.id }
        ids.mapNotNull { songsById[it]?.toSong() }
    }
}

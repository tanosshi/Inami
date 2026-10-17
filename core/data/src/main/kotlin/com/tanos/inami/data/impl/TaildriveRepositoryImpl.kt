package com.tanos.inami.data.impl

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.TaildriveException
import com.tanos.inami.data.TaildriveFailure
import com.tanos.inami.data.TaildriveRepository
import com.tanos.inami.data.TaildriveUris
import com.tanos.inami.data.taildrive.DavEntry
import com.tanos.inami.data.taildrive.TaildriveFiles
import com.tanos.inami.data.taildrive.TaildriveSavedSongs
import com.tanos.inami.data.taildrive.TaildriveWebDav
import com.tanos.inami.data.work.DownloadWorker
import com.tanos.inami.data.work.NetworkWorkPolicies
import com.tanos.inami.data.work.TaildriveDownloadWorker
import com.tanos.inami.model.DownloadFailureKind
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.TaildriveFile
import com.tanos.inami.model.TaildriveFolder
import com.tanos.inami.model.TaildriveListing
import com.tanos.inami.model.TaildrivePath
import com.tanos.inami.model.TaildriveSettings
import com.tanos.inami.model.TaildriveTapAction
import com.tanos.inami.model.TaildriveTransfer
import com.tanos.inami.model.songLabel
import com.tanos.inami.network.http.NetworkAccessPolicy
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withContext

@Singleton
internal class TaildriveRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val webDav: TaildriveWebDav,
    private val savedSongs: TaildriveSavedSongs,
    private val workManager: WorkManager,
    private val settingsRepository: SettingsRepository,
    private val networkAccess: NetworkAccessPolicy,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : TaildriveRepository {

    override fun observeSettings(): Flow<TaildriveSettings> = dataStore.data
        .map { prefs ->
            TaildriveSettings(
                startFolder = prefs[START_FOLDER]?.let(TaildrivePath::fromKey)?.takeIf { it.depth > 0 },
                tapAction = prefs[TAP_ACTION]
                    ?.let { runCatching { TaildriveTapAction.valueOf(it) }.getOrNull() }
                    ?: TaildriveTapAction.STREAM,
            )
        }
        .distinctUntilChanged()

    override suspend fun setStartFolder(path: TaildrivePath?) {
        dataStore.edit { prefs ->
            if (path == null || path.depth == 0) prefs.remove(START_FOLDER) else prefs[START_FOLDER] = path.key
        }
    }

    override suspend fun setTapAction(action: TaildriveTapAction) {
        dataStore.edit { it[TAP_ACTION] = action.name }
    }

    override suspend fun list(path: TaildrivePath): TaildriveListing {
        val entries = webDav.list(path)
        return withContext(ioDispatcher) {
            val visible = entries.filterNot { TaildriveFiles.isHidden(it.path.name) }
            val files = visible.filterNot(DavEntry::isFolder)
            val cover = TaildriveFiles.pickCover(files.map { it.path.name })
            TaildriveListing(
                path = path,
                folders = visible.filter(DavEntry::isFolder)
                    .map { TaildriveFolder(it.path) }
                    .sortedWith(compareBy(TaildriveFiles.naturalOrder) { it.name }),
                songs = files.filter { path.isInsideShare && TaildriveFiles.isAudio(it.path.name, it.mimeType) }
                    .map { TaildriveFile(it.path, it.sizeBytes, it.mimeType, it.modifiedAtMillis) }
                    .sortedWith(compareBy(TaildriveFiles.naturalOrder) { it.name }),
                artworkUrl = cover?.let { TaildriveUris.urlOf(path.child(it)) },
            )
        }
    }

    override suspend fun prepareStreaming(songs: List<TaildriveFile>, artworkUrl: String?): List<MediaItemSpec> =
        withContext(ioDispatcher) {
            val saved = savedSongs.snapshot()
            songs.map { song ->
                val local = if (song.path.key in saved) savedSongs.existingCopy(song.path.key) else null
                val label = song.path.songLabel()
                MediaItemSpec(
                    id = TaildriveUris.mediaId(song.path),
                    uri = local ?: TaildriveUris.urlOf(song.path),
                    title = label.title,
                    artist = label.artist,
                    album = label.album,
                    artworkUri = artworkUrl,
                    source = if (local != null) SongSource.LOCAL else SongSource.STREAM,
                )
            }
        }

    override fun prepareDownload(song: TaildriveFile): Flow<TaildriveTransfer> = flow {
        savedSongs.existingCopy(song.path.key)?.let { uri ->
            emit(TaildriveTransfer.Completed(uri))
            return@flow
        }
        try {
            enqueue(song.path, folder = false)
        } catch (error: TaildriveException) {
            emit(TaildriveTransfer.Failed(error.message.orEmpty(), error.failure == TaildriveFailure.NO_DOWNLOAD_FOLDER))
            return@flow
        }
        emitAll(
            workManager.getWorkInfosForUniqueWorkFlow(uniqueWorkName(song.path))
                .mapNotNull { infos ->
                    val work = infos.firstOrNull { !it.state.isFinished } ?: infos.firstOrNull()
                    if (work?.state == WorkInfo.State.CANCELLED) {
                        TaildriveTransfer.Failed("The download was cancelled.", needsDownloadFolder = false)
                    } else {
                        work?.toTransfer()
                    }
                }
                .distinctUntilChanged()
                .transformWhile { transfer ->
                    emit(transfer)
                    transfer !is TaildriveTransfer.Completed && transfer !is TaildriveTransfer.Failed
                },
        )
    }.flowOn(ioDispatcher)

    override suspend fun download(song: TaildriveFile) {
        if (savedSongs.existingCopy(song.path.key) == null) enqueue(song.path, folder = false)
    }

    override suspend fun downloadFolder(folder: TaildrivePath) {
        if (!folder.isInsideShare) throw TaildriveException(TaildriveFailure.NOT_FOUND)
        enqueue(folder, folder = true)
    }

    override fun observeTransfers(): Flow<Map<String, TaildriveTransfer>> =
        workManager.getWorkInfosByTagFlow(TAILDRIVE_TAG)
            .map { infos ->
                infos.groupBy { info -> info.tags.firstOrNull { it.startsWith(PATH_TAG_PREFIX) }?.removePrefix(PATH_TAG_PREFIX) }
                    .mapNotNull { (key, works) ->
                        val work = works.firstOrNull { !it.state.isFinished } ?: works.firstOrNull()
                        val transfer = work?.toTransfer()?.takeUnless { it is TaildriveTransfer.Completed }
                        if (key == null || transfer == null) null else key to transfer
                    }
                    .toMap()
            }
            .distinctUntilChanged()
            .flowOn(ioDispatcher)

    override fun observeSavedSongs(): Flow<Set<String>> =
        savedSongs.observe().map { it.keys }.distinctUntilChanged()

    override suspend fun cancelTransfer(path: TaildrivePath) {
        withContext(ioDispatcher) { workManager.cancelUniqueWork(uniqueWorkName(path)).result.get() }
    }

    private suspend fun enqueue(path: TaildrivePath, folder: Boolean) {
        if (networkAccess.isOffline) throw TaildriveException(TaildriveFailure.OFFLINE_MODE)
        val tree = settingsRepository.observeSettings().first().downloadTreeUri?.takeIf(String::isNotBlank)
            ?: throw TaildriveException(TaildriveFailure.NO_DOWNLOAD_FOLDER)
        val request = OneTimeWorkRequestBuilder<TaildriveDownloadWorker>()
            .setConstraints(NetworkWorkPolicies.downloadConstraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, RETRY_BACKOFF_SECONDS, TimeUnit.SECONDS)
            .setInputData(
                workDataOf(
                    TaildriveDownloadWorker.KEY_PATH to path.key,
                    TaildriveDownloadWorker.KEY_FOLDER to folder,
                    TaildriveDownloadWorker.KEY_DEST_TREE to tree,
                ),
            )
            .apply {
                DownloadRepositoryImpl.downloadListTags(UUID.randomUUID().toString(), path.name).forEach { addTag(it) }
                addTag(TAILDRIVE_TAG)
                addTag(PATH_TAG_PREFIX + path.key)
            }
            .build()
        withContext(ioDispatcher) {
            workManager.enqueueUniqueWork(uniqueWorkName(path), ExistingWorkPolicy.KEEP, request).result.get()
        }
    }

    private fun WorkInfo.toTransfer(): TaildriveTransfer? = when (state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> TaildriveTransfer.Queued(retrying = runAttemptCount > 0)
        WorkInfo.State.RUNNING -> TaildriveTransfer.Running(
            progress = progress.getFloat(DownloadWorker.KEY_PROGRESS, 0f)
                .takeIf { progress.getBoolean(TaildriveDownloadWorker.KEY_FRACTION_KNOWN, false) },
            filesDone = progress.getInt(TaildriveDownloadWorker.KEY_FILES_DONE, 0),
            filesTotal = progress.getInt(TaildriveDownloadWorker.KEY_FILES_TOTAL, 0),
            status = progress.getString(DownloadWorker.KEY_LINE),
        )
        WorkInfo.State.SUCCEEDED -> TaildriveTransfer.Completed(
            localUri = outputData.getString(DownloadWorker.KEY_LIBRARY_URI).orEmpty(),
            skippedFiles = outputData.getInt(TaildriveDownloadWorker.KEY_SKIPPED, 0),
        )
        WorkInfo.State.FAILED -> TaildriveTransfer.Failed(
            message = outputData.getString(DownloadWorker.KEY_FAILURE) ?: "Saving from Taildrive failed.",
            needsDownloadFolder = outputData.getString(DownloadWorker.KEY_FAILURE_KIND) ==
                DownloadFailureKind.DESTINATION_PERMISSION.name,
        )
        WorkInfo.State.CANCELLED -> null
    }

    private fun uniqueWorkName(path: TaildrivePath) = "taildrive:${path.key}"

    private companion object {
        const val TAILDRIVE_TAG = "inami_taildrive"
        const val PATH_TAG_PREFIX = "inami_taildrive_path:"
        const val RETRY_BACKOFF_SECONDS = 20L
        val START_FOLDER = stringPreferencesKey("taildrive_start_folder")
        val TAP_ACTION = stringPreferencesKey("taildrive_tap_action")
    }
}

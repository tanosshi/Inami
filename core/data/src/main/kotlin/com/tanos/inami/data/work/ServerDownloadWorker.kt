package com.tanos.inami.data.work

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.common.causeChain
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MusicServerException
import com.tanos.inami.data.MusicServerFailure
import com.tanos.inami.data.OwnNetwork
import com.tanos.inami.data.TaildriveException
import com.tanos.inami.data.TaildriveFailure
import com.tanos.inami.data.impl.DownloadRepositoryImpl
import com.tanos.inami.data.scan.LibraryIndexer
import com.tanos.inami.data.servers.NameTakenException
import com.tanos.inami.data.servers.OwnSongSaver
import com.tanos.inami.data.servers.ServerLibraryReader
import com.tanos.inami.data.taildrive.LocalWriteException
import com.tanos.inami.data.taildrive.SaveFolderUnavailableException
import com.tanos.inami.model.DownloadFailureKind
import com.tanos.inami.model.DownloadPhase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Saves the original file of a song on one of the user's servers or Taildrive, or of every song a source has in the
 * library ([MusicServerUris.library]). [DownloadRepositoryImpl] queues, pauses and retries it.
 */
@HiltWorker
internal class ServerDownloadWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val saver: OwnSongSaver,
    private val indexer: LibraryIndexer,
    private val libraryRepository: LibraryRepository,
    private val cancellations: DownloadCancellations,
    private val downloadFolder: DownloadFolderAccess,
) : CoroutineWorker(appContext, params), OwnSongSaver.Listener {

    private val title = inputData.getString(DownloadWorker.KEY_TITLE).orEmpty()
    private val downloadId = tags.firstOrNull { it.startsWith(DownloadRepositoryImpl.DOWNLOAD_TAG_PREFIX) }
        ?.removePrefix(DownloadRepositoryImpl.DOWNLOAD_TAG_PREFIX)
        ?: id.toString()

    private var songsDone = 0
    private var songsTotal = 1
    private var lastPhase: DownloadPhase? = null
    private var lastReportAt = 0L
    private var lastNotificationAt = 0L
    private var sampleAt = 0L
    private var sampleBytes = 0L
    private var bytesPerSecond = 0L

    override val stopped: Boolean get() = downloadId in cancellations

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (isReplaced()) return@withContext replaced()
        if (stopped) return@withContext stoppedResult()
        val uri = inputData.getString(DownloadWorker.KEY_SOURCE_URL).orEmpty()
        val library = MusicServerUris.parse(uri)?.takeIf { it.part == MusicServerUris.Part.LIBRARY }
        if (library == null && !OwnNetwork.isOwn(uri)) {
            return@withContext fail("This download lost its address.", DownloadFailureKind.PROCESSING)
        }
        val tree = downloadFolder.usableFolder(inputData.getString(DownloadWorker.KEY_DEST_TREE)) ?: return@withContext noFolder()
        runCatching { setForeground(downloadForegroundInfo(appContext, id, title, null)) }
        saver.pruneStaleParts()
        try {
            if (library != null) return@withContext saveLibrary(library.serverId, tree)
            val saved = saver.save(uri, tree, this@ServerDownloadWorker) ?: return@withContext stoppedResult()
            addToLibrary(tree, listOf(saved))
            Result.success(workDataOf(DownloadWorker.KEY_LIBRARY_URI to saved))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            currentCoroutineContext().ensureActive()
            failureResult(error)
        }
    }

    /**
     * Saved songs join the library in groups while this runs, and each takes the place of its online row. A song that
     * can't be saved is passed over; a server that can't be reached ends the run, and the next one goes on from there.
     */
    private suspend fun saveLibrary(sourceId: String, tree: String): Result {
        val tried = HashSet<Long>()
        val waiting = ArrayList<String>()
        var last: String? = null
        var passedOver = 0
        try {
            while (true) {
                val rows = indexer.ownRows(ServerLibraryReader.addressesOf(sourceId)).filter { !it.isDeleted && it.id !in tried }
                if (rows.isEmpty()) break
                songsTotal = tried.size + rows.size
                for (row in rows) {
                    tried += row.id
                    val address = LibraryStreams.parse(row.mediaUri)?.sourceUrl
                    val saved = try {
                        address?.let { saver.save(it, tree, this) ?: return stoppedResult() }
                    } catch (error: Exception) {
                        if (!error.concernsOneSong()) throw error
                        Log.i(TAG, "A song was passed over: ${error.javaClass.simpleName}")
                        null
                    }
                    songsDone++
                    if (saved == null) {
                        passedOver++
                        continue
                    }
                    last = saved
                    waiting += saved
                    if (waiting.size >= LIBRARY_GROUP) {
                        addToLibrary(tree, waiting.toList())
                        waiting.clear()
                    }
                }
            }
        } finally {
            if (waiting.isNotEmpty()) withContext(NonCancellable) { addToLibrary(tree, waiting) }
        }
        return when {
            last != null -> Result.success(workDataOf(DownloadWorker.KEY_LIBRARY_URI to last))
            passedOver > 0 -> fail(
                if (passedOver == 1) "1 song couldn't be saved." else "None of these $passedOver songs could be saved.",
                DownloadFailureKind.SOURCE_UNAVAILABLE,
            )
            else -> Result.success()
        }
    }

    private fun Exception.concernsOneSong(): Boolean = when (this) {
        is NameTakenException -> true
        is MusicServerException -> failure == MusicServerFailure.NOT_FOUND || failure == MusicServerFailure.BAD_RESPONSE
        is TaildriveException -> failure == TaildriveFailure.NOT_FOUND
        else -> causeChain().any { it is MusicServerException && it.failure == MusicServerFailure.NOT_FOUND }
    }

    private suspend fun addToLibrary(tree: String, files: List<String>) {
        try {
            libraryRepository.addDownloadedFiles(tree, files)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "The saved songs wait for the next library scan", error)
        }
    }

    override suspend fun onProgress(phase: DownloadPhase, received: Long, total: Long?) {
        val now = SystemClock.elapsedRealtime()
        // Many small files in a row would report each of their phases.
        val force = phase != lastPhase && songsTotal == 1
        if (!force && now - lastReportAt < REPORT_INTERVAL_MS) return
        lastPhase = phase
        lastReportAt = now
        if (received < sampleBytes || sampleAt == 0L) {
            sampleAt = now
            sampleBytes = received
        } else if (now - sampleAt >= SPEED_WINDOW_MS) {
            bytesPerSecond = (received - sampleBytes) * 1_000L / (now - sampleAt)
            sampleAt = now
            sampleBytes = received
        }
        val inSong = total?.takeIf { it > 0 }?.let { (received.toFloat() / it).coerceIn(0f, 1f) }
        val fraction = if (songsTotal == 1) inSong else ((songsDone + (inSong ?: 0f)) / songsTotal).coerceIn(0f, 1f)
        val oneSong = songsTotal == 1
        setProgress(
            workDataOf(
                DownloadWorker.KEY_PHASE to phase.name,
                DownloadWorker.KEY_PROGRESS to (fraction ?: 0f),
                DownloadWorker.KEY_LINE to when {
                    !oneSong -> "Saving ${(songsDone + 1).coerceAtMost(songsTotal)} of $songsTotal"
                    phase == DownloadPhase.CONNECTING -> "Connecting"
                    phase == DownloadPhase.MOVING_TO_DESTINATION -> "Moving to the download folder"
                    else -> "Saving the original file"
                },
                DownloadWorker.KEY_ETA to if (oneSong && total != null && bytesPerSecond > 0) (total - received) / bytesPerSecond else -1L,
                // One song's bytes next to the progress of all of them would only confuse.
                DownloadWorker.KEY_BYTES_RECEIVED to if (oneSong) received else 0L,
                DownloadWorker.KEY_TOTAL_BYTES to if (oneSong) total ?: -1L else -1L,
                DownloadWorker.KEY_BYTES_PER_SECOND to bytesPerSecond,
            ),
        )
        if (force || now - lastNotificationAt >= NOTIFICATION_INTERVAL_MS) {
            lastNotificationAt = now
            runCatching { setForeground(downloadForegroundInfo(appContext, id, title, fraction)) }
        }
    }

    private fun failureResult(error: Throwable): Result {
        val serverError = error.causeChain().firstNotNullOfOrNull { it as? MusicServerException }
        val taildriveError = error.causeChain().firstNotNullOfOrNull { it as? TaildriveException }
        val retryable = when {
            serverError != null -> serverError.failure in RETRYABLE
            taildriveError != null -> taildriveError.failure in RETRYABLE_TAILDRIVE
            // A connection that breaks while the file is read fails outside the client, without a reason of its own.
            else -> error is IOException
        }
        return when {
            error is NameTakenException -> fail(error.message.orEmpty(), DownloadFailureKind.DESTINATION_EXISTS)
            error is SaveFolderUnavailableException || error is SecurityException -> noFolder()
            error is LocalWriteException -> if (error.causeChain().any { it.message.orEmpty().contains("ENOSPC") }) {
                fail("This device is out of storage space. Free some space and retry.", DownloadFailureKind.STORAGE_FULL)
            } else {
                fail("The song couldn't be written to the download folder.", DownloadFailureKind.PROCESSING)
            }
            retryable && runAttemptCount < MAX_ATTEMPTS -> Result.retry()
            serverError == null && taildriveError == null && !retryable -> {
                Log.e(TAG, "Server download $id failed", error)
                fail("Saving from your server stopped unexpectedly.", DownloadFailureKind.UNKNOWN)
            }
            else -> fail(
                serverError?.message ?: taildriveError?.message ?: MusicServerFailure.UNREACHABLE.message,
                when {
                    retryable || serverError?.failure == MusicServerFailure.OFFLINE_MODE ||
                        taildriveError?.failure == TaildriveFailure.OFFLINE_MODE -> DownloadFailureKind.NETWORK
                    serverError?.failure == MusicServerFailure.NOT_FOUND || serverError?.failure == MusicServerFailure.REMOVED ||
                        taildriveError?.failure == TaildriveFailure.NOT_FOUND -> DownloadFailureKind.SOURCE_UNAVAILABLE
                    else -> DownloadFailureKind.UNKNOWN
                },
            )
        }
    }

    private fun fail(reason: String, kind: DownloadFailureKind, recovery: String = ""): Result {
        Log.w(TAG, "Server download $id failed: $reason")
        cancellations.fail(downloadId, DownloadFailure(reason, kind, recovery.ifBlank { null }, System.currentTimeMillis()))
        // Success on purpose: a failed work would also fail every download queued behind it in its lane.
        return Result.success(
            workDataOf(
                DownloadWorker.KEY_FAILURE to reason,
                DownloadWorker.KEY_FAILURE_KIND to kind.name,
                DownloadWorker.KEY_RECOVERY_ACTION to recovery,
            ),
        )
    }

    private fun noFolder(): Result = fail(
        (downloadFolder.problem.value ?: DownloadFolderProblem.NO_ACCESS).reason,
        DownloadFailureKind.DESTINATION_PERMISSION,
        recovery = "Choose download folder",
    )

    private fun stoppedResult(): Result {
        if (cancellations.isPaused(downloadId)) return Result.success(workDataOf(DownloadWorker.KEY_PAUSED to true))
        cancellations.consume(downloadId)
        inputData.getString(DownloadWorker.KEY_SOURCE_URL)?.let(saver::forget)
        return Result.success(workDataOf(DownloadWorker.KEY_CANCELLED to true))
    }

    private companion object {
        const val TAG = "ServerDownload"
        const val MAX_ATTEMPTS = 4

        /** How many saved songs join the library at once; each group makes its lists load again. */
        const val LIBRARY_GROUP = 20
        const val REPORT_INTERVAL_MS = 400L
        const val NOTIFICATION_INTERVAL_MS = 1_500L
        const val SPEED_WINDOW_MS = 1_000L
        val RETRYABLE = setOf(MusicServerFailure.UNREACHABLE, MusicServerFailure.TIMEOUT, MusicServerFailure.SERVER)
        val RETRYABLE_TAILDRIVE = setOf(TaildriveFailure.UNREACHABLE, TaildriveFailure.TIMEOUT, TaildriveFailure.DEVICE_OFFLINE)
    }
}

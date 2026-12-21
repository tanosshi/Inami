package com.tanos.inami.data.work

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.TaildriveException
import com.tanos.inami.data.TaildriveFailure
import com.tanos.inami.data.message
import com.tanos.inami.data.taildrive.DavEntry
import com.tanos.inami.data.taildrive.LocalWriteException
import com.tanos.inami.data.taildrive.SaveFolderUnavailableException
import com.tanos.inami.data.taildrive.TaildriveFiles
import com.tanos.inami.data.taildrive.TaildriveSaveTree
import com.tanos.inami.data.taildrive.TaildriveSavedSongs
import com.tanos.inami.data.taildrive.TaildriveWebDav
import com.tanos.inami.data.taildrive.toTaildriveException
import com.tanos.inami.model.DownloadFailureKind
import com.tanos.inami.model.DownloadPhase
import com.tanos.inami.model.TaildrivePath
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

@HiltWorker
internal class TaildriveDownloadWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val webDav: TaildriveWebDav,
    private val savedSongs: TaildriveSavedSongs,
    private val libraryRepository: LibraryRepository,
) : CoroutineWorker(appContext, params) {

    private val partDirectory = File(appContext.cacheDir, "taildrive")

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val path = inputData.getString(KEY_PATH)?.let(TaildrivePath::fromKey)?.takeIf { it.isInsideShare }
            ?: return@withContext fail("This download lost its Taildrive location.", DownloadFailureKind.PROCESSING)
        val folder = inputData.getBoolean(KEY_FOLDER, false)
        val treeUri = inputData.getString(KEY_DEST_TREE)
            ?: return@withContext fail(TaildriveFailure.NO_DOWNLOAD_FOLDER.message, DownloadFailureKind.DESTINATION_PERMISSION)
        runCatching { setForeground(downloadForegroundInfo(appContext, id, path.name, null)) }
        pruneStaleParts()
        try {
            save(path, folder, treeUri)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            currentCoroutineContext().ensureActive()
            failureResult(error)
        }
    }

    private suspend fun save(path: TaildrivePath, folder: Boolean, treeUri: String): Result {
        val progress = Progress(path.name)
        progress.report(DownloadPhase.CONNECTING, force = true)
        val destination = TaildriveSaveTree.open(appContext, treeUri)
        val files = if (folder) plan(path) else listOf(PlannedFile(path, sizeBytes = -1L, isSong = true))
        if (files.none(PlannedFile::isSong)) {
            return fail("There are no songs in “${path.name}” to save.", DownloadFailureKind.PROCESSING)
        }
        progress.start(files)
        val songs = LinkedHashSet<String>()
        var skipped = 0
        for (file in files) {
            currentCoroutineContext().ensureActive()
            val directory = destination.directory(file.path.pathInShare.dropLast(1))
            val name = TaildriveFiles.safeName(file.path.name)
            val existing = directory.find(name)
            val uri = when {
                existing == null -> try {
                    val part = partFileFor(file.path)
                    fetch(file, part, progress)
                    progress.report(DownloadPhase.MOVING_TO_DESTINATION, force = true)
                    directory.publish(part, name, tag = part.nameWithoutExtension.take(12)).uri.toString()
                        .also { part.delete() }
                } catch (error: TaildriveException) {
                    if (!folder || error.failure != TaildriveFailure.NOT_FOUND) throw error
                    null
                }
                file.sizeBytes < 0 || runCatching { existing.length() }.getOrNull() == file.sizeBytes ->
                    existing.uri.toString()
                // A different file already has this name; it is never overwritten.
                else -> null
            }
            if (uri == null) {
                if (file.isSong) skipped++
            } else if (file.isSong) {
                savedSongs.put(file.path.key, uri)
                songs += uri
            }
            progress.finishFile(file)
        }
        if (songs.isNotEmpty()) libraryRepository.addDownloadedFiles(treeUri, songs)
        val saved = songs.lastOrNull()
            ?: return fail("None of these songs could be saved; files with the same names are already there.")
        return Result.success(
            workDataOf(
                DownloadWorker.KEY_LIBRARY_URI to saved,
                KEY_SKIPPED to skipped,
            ),
        )
    }

    private suspend fun plan(root: TaildrivePath): List<PlannedFile> {
        val planned = mutableListOf<PlannedFile>()
        val pending = ArrayDeque(listOf(root))
        while (pending.isNotEmpty() && planned.size < MAX_FILES) {
            currentCoroutineContext().ensureActive()
            val folder = pending.removeFirst()
            val entries = webDav.list(folder).filterNot { TaildriveFiles.isHidden(it.path.name) }
            val files = entries.filterNot(DavEntry::isFolder)
            val songs = files.filter { TaildriveFiles.isAudio(it.path.name, it.mimeType) }
                .sortedWith(compareBy(TaildriveFiles.naturalOrder) { it.path.name })
            if (songs.isNotEmpty()) {
                planned += songs.map { PlannedFile(it.path, it.sizeBytes, isSong = true) }
                val songNames = songs.mapTo(HashSet()) { TaildriveFiles.baseNameOf(it.path.name).lowercase() }
                val cover = TaildriveFiles.pickCover(files.map { it.path.name })
                files.filter { it.path.name == cover || TaildriveFiles.isLyricsSidecar(it.path.name, songNames) }
                    .mapTo(planned) { PlannedFile(it.path, it.sizeBytes, isSong = false) }
            }
            if (folder.depth - root.depth < MAX_FOLDER_DEPTH) {
                entries.filter(DavEntry::isFolder)
                    .sortedWith(compareBy(TaildriveFiles.naturalOrder) { it.path.name })
                    .forEach { pending.addLast(it.path) }
            }
        }
        return planned
    }

    private suspend fun fetch(file: PlannedFile, part: File, progress: Progress) {
        partDirectory.mkdirs()
        var offset = if (part.exists()) part.length() else 0L
        if (file.sizeBytes in 1..offset) {
            if (offset == file.sizeBytes) return
            part.delete()
            offset = 0L
        }
        val response = webDav.open(file.path, offset)
        val closeOnCancel = currentCoroutineContext().job.invokeOnCompletion { runCatching { response.close() } }
        try {
            response.use {
                if (response.code == TaildriveWebDav.HTTP_RANGE_NOT_SATISFIABLE) {
                    // The part file is already complete, or the song changed on the server since it started.
                    val total = response.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                    if (total != null && total == offset) return
                    part.delete()
                    throw TaildriveException(TaildriveFailure.UNREACHABLE, detail = "The song changed while it was saving.")
                }
                val resuming = response.code == TaildriveWebDav.HTTP_PARTIAL_CONTENT
                val start = if (resuming) offset else 0L
                val total = if (resuming) {
                    response.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                } else {
                    response.body?.contentLength()?.takeIf { it >= 0 }
                } ?: file.sizeBytes.takeIf { it > 0 }
                val body = response.body ?: throw TaildriveException(TaildriveFailure.BAD_RESPONSE)
                var received = start
                progress.onBytes(received, total)
                try {
                    FileOutputStream(part, resuming).use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(READ_BUFFER_BYTES)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = try {
                                    input.read(buffer)
                                } catch (error: IOException) {
                                    throw error.toTaildriveException()
                                }
                                if (read == -1) break
                                try {
                                    output.write(buffer, 0, read)
                                } catch (error: IOException) {
                                    throw LocalWriteException(error)
                                }
                                received += read
                                progress.onBytes(received, total)
                            }
                        }
                    }
                } catch (error: IOException) {
                    if (error is LocalWriteException) throw error
                    throw LocalWriteException(error)
                }
                if (total != null && part.length() != total) {
                    throw TaildriveException(TaildriveFailure.UNREACHABLE, detail = "The connection dropped while saving.")
                }
            }
        } finally {
            closeOnCancel.dispose()
        }
    }

    private fun failureResult(error: Throwable): Result {
        val retryable = error is TaildriveException && error.failure in RETRYABLE
        if (retryable && runAttemptCount < MAX_ATTEMPTS) {
            Log.i(TAG, "Taildrive download $id will retry: ${error.message}")
            return Result.retry()
        }
        return when (error) {
            is TaildriveException -> fail(
                reason = if (retryable) "${error.message} Inami tried $MAX_ATTEMPTS times." else error.message.orEmpty(),
                kind = if (retryable) DownloadFailureKind.NETWORK else DownloadFailureKind.UNKNOWN,
            )
            is SaveFolderUnavailableException, is SecurityException -> fail(
                reason = error.message ?: "Inami can no longer write to the download folder.",
                kind = DownloadFailureKind.DESTINATION_PERMISSION,
            )
            is LocalWriteException -> if (error.isStorageFull()) {
                fail("This device is out of storage space. Free some space and try again.", DownloadFailureKind.STORAGE_FULL)
            } else {
                fail("The song couldn't be written to the download folder.", DownloadFailureKind.PROCESSING)
            }
            else -> {
                Log.e(TAG, "Taildrive download $id failed", error)
                fail("Saving from Taildrive stopped unexpectedly.", DownloadFailureKind.UNKNOWN)
            }
        }
    }

    private fun fail(reason: String, kind: DownloadFailureKind = DownloadFailureKind.UNKNOWN): Result {
        Log.w(TAG, "Taildrive download $id failed: $reason")
        val recovery = when (kind) {
            DownloadFailureKind.DESTINATION_PERMISSION -> "Choose download folder"
            DownloadFailureKind.STORAGE_FULL -> "Free storage space"
            DownloadFailureKind.NETWORK -> "Check that Tailscale is connected"
            else -> ""
        }
        return Result.failure(
            workDataOf(
                DownloadWorker.KEY_FAILURE to reason,
                DownloadWorker.KEY_FAILURE_KIND to kind.name,
                DownloadWorker.KEY_RECOVERY_ACTION to recovery,
            ),
        )
    }

    private fun LocalWriteException.isStorageFull(): Boolean =
        generateSequence(this as Throwable) { it.cause }.any { cause ->
            cause.message?.let { "ENOSPC" in it || "No space left" in it } == true
        }

    private fun partFileFor(path: TaildrivePath): File {
        val digest = MessageDigest.getInstance("SHA-1").digest(path.key.toByteArray())
        return File(partDirectory, digest.joinToString("") { "%02x".format(it) } + ".part")
    }

    private fun pruneStaleParts() {
        val cutoff = System.currentTimeMillis() - STALE_PART_AGE_MS
        partDirectory.listFiles()?.filter { it.lastModified() < cutoff }?.forEach(File::delete)
    }

    private data class PlannedFile(val path: TaildrivePath, val sizeBytes: Long, val isSong: Boolean)

    private inner class Progress(private val title: String) {
        private var songsTotal = 0
        private var songsDone = 0
        private var bytesTotal: Long? = null
        private var bytesBefore = 0L
        private var current: PlannedFile? = null
        private var currentBytes = 0L
        private var currentTotal: Long? = null
        private var lastReportAt = 0L
        private var lastNotificationAt = 0L
        private var speedSampleAt = SystemClock.elapsedRealtime()
        private var speedSampleBytes = 0L
        private var bytesPerSecond = 0L

        fun start(files: List<PlannedFile>) {
            songsTotal = files.count(PlannedFile::isSong)
            bytesTotal = files.sumOf { it.sizeBytes.coerceAtLeast(0) }.takeIf { files.all { file -> file.sizeBytes >= 0 } }
            current = files.firstOrNull()
        }

        suspend fun onBytes(received: Long, total: Long?) {
            currentBytes = received
            currentTotal = total
            report(DownloadPhase.DOWNLOADING)
        }

        suspend fun finishFile(file: PlannedFile) {
            bytesBefore += file.sizeBytes.coerceAtLeast(currentBytes)
            if (file.isSong) songsDone++
            currentBytes = 0L
            currentTotal = null
            current = null
            report(DownloadPhase.DOWNLOADING, force = true)
        }

        suspend fun report(phase: DownloadPhase, force: Boolean = false) {
            val now = SystemClock.elapsedRealtime()
            if (!force && now - lastReportAt < REPORT_INTERVAL_MS) return
            lastReportAt = now
            val receivedOverall = bytesBefore + currentBytes
            if (now - speedSampleAt >= SPEED_WINDOW_MS) {
                bytesPerSecond = ((receivedOverall - speedSampleBytes).coerceAtLeast(0) * 1_000L) / (now - speedSampleAt)
                speedSampleAt = now
                speedSampleBytes = receivedOverall
            }
            val fraction = fraction(receivedOverall)
            val total = bytesTotal ?: currentTotal?.takeIf { songsTotal <= 1 }
            val eta = if (total != null && bytesPerSecond > 0) (total - receivedOverall).coerceAtLeast(0) / bytesPerSecond else -1L
            val line = when {
                phase == DownloadPhase.CONNECTING -> "Connecting to Taildrive"
                phase == DownloadPhase.MOVING_TO_DESTINATION -> "Moving to the download folder"
                songsTotal > 1 -> "Saving ${(songsDone + 1).coerceAtMost(songsTotal)} of $songsTotal"
                else -> "Saving from Taildrive"
            }
            setProgress(
                workDataOf(
                    DownloadWorker.KEY_PHASE to phase.name,
                    DownloadWorker.KEY_PROGRESS to (fraction ?: 0f),
                    DownloadWorker.KEY_LINE to line,
                    DownloadWorker.KEY_ETA to eta,
                    DownloadWorker.KEY_BYTES_RECEIVED to receivedOverall,
                    DownloadWorker.KEY_TOTAL_BYTES to (total ?: -1L),
                    DownloadWorker.KEY_BYTES_PER_SECOND to bytesPerSecond,
                    KEY_FRACTION_KNOWN to (fraction != null),
                    KEY_FILES_DONE to songsDone,
                    KEY_FILES_TOTAL to songsTotal,
                ),
            )
            if (force || now - lastNotificationAt >= NOTIFICATION_INTERVAL_MS) {
                lastNotificationAt = now
                runCatching { setForeground(downloadForegroundInfo(appContext, id, title, fraction)) }
            }
        }

        private fun fraction(receivedOverall: Long): Float? {
            bytesTotal?.takeIf { it > 0 }?.let { return (receivedOverall.toFloat() / it).coerceIn(0f, 1f) }
            if (songsTotal == 0) return null
            val inFile = currentTotal?.takeIf { it > 0 }?.let { currentBytes.toFloat() / it } ?: 0f
            if (songsTotal == 1 && currentTotal == null) return null
            return ((songsDone + inFile) / songsTotal).coerceIn(0f, 1f)
        }
    }

    companion object {
        private const val TAG = "TaildriveDownload"
        const val KEY_PATH = "taildrive_path"
        const val KEY_FOLDER = "taildrive_folder"
        const val KEY_DEST_TREE = "dest_tree"
        const val KEY_SKIPPED = "taildrive_skipped"
        const val KEY_FILES_DONE = "taildrive_files_done"
        const val KEY_FILES_TOTAL = "taildrive_files_total"
        const val KEY_FRACTION_KNOWN = "taildrive_fraction_known"

        private val RETRYABLE = setOf(TaildriveFailure.UNREACHABLE, TaildriveFailure.TIMEOUT, TaildriveFailure.DEVICE_OFFLINE)
        private const val MAX_ATTEMPTS = 6
        private const val MAX_FILES = 20_000
        private const val MAX_FOLDER_DEPTH = 12
        private const val READ_BUFFER_BYTES = 64 * 1024
        private const val REPORT_INTERVAL_MS = 400L
        private const val NOTIFICATION_INTERVAL_MS = 1_500L
        private const val SPEED_WINDOW_MS = 1_000L
        private val STALE_PART_AGE_MS = TimeUnit.DAYS.toMillis(3)
    }
}

package com.tanos.inami.data.work

import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.SpotifyIds
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.providerCategory
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.DownloadFolderAccess
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tanos.inami.common.ProviderDiagnostics
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.impl.DownloadRepositoryImpl
import com.tanos.inami.data.impl.fetchMetadataWithPrimaryArtistRetry
import com.tanos.inami.data.internal.TagEdit
import com.tanos.inami.data.internal.TagWriter
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.model.DownloadFailureKind
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadPhase
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.network.YtDlpEngine
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import com.tanos.inami.network.YtDlpResult
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference

internal fun preferredDownloadAlbum(sourceAlbum: String?, enrichedAlbum: String?): String? =
    enrichedAlbum?.takeIf(String::isNotBlank) ?: sourceAlbum?.takeIf(String::isNotBlank)

internal data class DownloadTransfer(
    val bytesReceived: Long,
    val totalBytes: Long?,
    val bytesPerSecond: Long,
)

internal fun parseYtDlpTransfer(line: String, progress: Float): DownloadTransfer {
    val totalBytes = TRANSFER_TOTAL_REGEX.find(line)?.toBytes()
    val bytesPerSecond = TRANSFER_SPEED_REGEX.find(line)?.toBytes() ?: 0L
    val reportedBytes = TRANSFER_RECEIVED_REGEX.find(line)?.toBytes()
    val bytesReceived = totalBytes?.times(progress.coerceIn(0f, 1f))?.toLong()
        ?: reportedBytes
        ?: 0L
    return DownloadTransfer(bytesReceived, totalBytes, bytesPerSecond)
}

private fun MatchResult.toBytes(): Long {
    val value = groupValues[1].toDoubleOrNull() ?: return 0L
    val multiplier = when (groupValues[2].uppercase()) {
        "KIB" -> 1_024.0
        "MIB" -> 1_048_576.0
        "GIB" -> 1_073_741_824.0
        "KB" -> 1_000.0
        "MB" -> 1_000_000.0
        "GB" -> 1_000_000_000.0
        else -> 1.0
    }
    return (value * multiplier).toLong().coerceAtLeast(0L)
}

private val TRANSFER_TOTAL_REGEX = Regex("(?i)\\bof\\s+~?\\s*([0-9]+(?:\\.[0-9]+)?)\\s*(KiB|MiB|GiB|KB|MB|GB)\\b")
private val TRANSFER_SPEED_REGEX = Regex("(?i)\\bat\\s+([0-9]+(?:\\.[0-9]+)?)\\s*(KiB|MiB|GiB|KB|MB|GB)/s\\b")
private val TRANSFER_RECEIVED_REGEX = Regex("(?i)\\b([0-9]+(?:\\.[0-9]+)?)\\s*(KiB|MiB|GiB|KB|MB|GB)\\s+at\\b")

private val NOT_IN_FILE_TAGS = setOf(CustomProviderCategory.COMMENTS, CustomProviderCategory.ARTIST_COVERS)

/**
 * What a downloaded file can hold. Comments and artist pictures never go into it, and Last.fm comments alone take
 * several seconds per song, one song at a time.
 */
internal fun Collection<MetadataEnricherOption>.forFileTags(): Set<MetadataEnricherOption> =
    filterTo(LinkedHashSet()) { it.providerCategory !in NOT_IN_FILE_TAGS }

@HiltWorker
internal class DownloadWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    ytDlpEngineSlot: Optional<YtDlpEngine>,
    private val tagWriter: TagWriter,
    private val tagCleaner: com.tanos.inami.data.DownloadedFileTagCleaner,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val metadataFetcher: MetadataFetcher,
    private val cancellations: DownloadCancellations,
    private val telemetry: TelemetryRepository,
    private val downloadFolder: DownloadFolderAccess,
    private val streamingRepository: dagger.Lazy<StreamingRepository>,
) : CoroutineWorker(appContext, params) {
    private val ytDlpEngine: YtDlpEngine? = ytDlpEngineSlot.getOrNull()

    private val downloadId: String by lazy {
        tags.firstOrNull { it.startsWith(DownloadRepositoryImpl.DOWNLOAD_TAG_PREFIX) }
            ?.removePrefix(DownloadRepositoryImpl.DOWNLOAD_TAG_PREFIX)
            ?: id.toString()
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (isReplaced()) return@withContext replaced()
        val requestedUrl = inputData.getString(KEY_SOURCE_URL) ?: return@withContext fail("missing source url")
        val format = inputData.getString(KEY_FORMAT)?.let { runCatching { DownloadFormat.valueOf(it) }.getOrNull() }
            ?: DownloadFormat.MP3
        val title = inputData.getString(KEY_TITLE).orEmpty()
        val artist = inputData.getString(KEY_ARTIST).orEmpty()
        val album = inputData.getString(KEY_ALBUM).orEmpty()
        val embedThumb = inputData.getBoolean(KEY_EMBED_THUMB, true)
        val processId = id.toString()
        if (downloadId in cancellations) return@withContext cancelled()
        // Checked before anything is loaded: a song that can't be saved must not cost data and battery.
        val folder = downloadFolder.usableFolder(inputData.getString(KEY_DEST_TREE)) ?: return@withContext noFolder()
        if (appContext.cacheDir.usableSpace < MIN_FREE_BYTES) {
            return@withContext fail("This device is out of storage space. Free some space and retry.", DownloadFailureKind.STORAGE_FULL)
        }

        Log.i(TAG, "Starting $format download $processId")
        telemetry.record("download", "start:${format.name}")
        tryForeground(foregroundInfo(0f, title))

        val engine = ytDlpEngine ?: return@withContext fail("Downloads aren't part of this version of Inami")
        if (!engine.isInitialized) {
            reportProgress(DownloadPhase.PREPARING, 0f, 0L, "Preparing download engine")
            when (val init = engine.init()) {
                is YtDlpResult.Err -> return@withContext fail("yt-dlp init failed: ${init.message}")
                is YtDlpResult.Ok -> Unit
            }
        }

        val cacheDir = File(appContext.cacheDir, "downloads").apply { mkdirs() }
        val processDir = File(cacheDir, processId)
        try {
        reportProgress(
            DownloadPhase.RESOLVING,
            0f,
            0L,
            "Resolving ${format.name} audio source",
        )
        val sourceUrl = if (SpotifyIds.trackUriIn(requestedUrl) == null) {
            requestedUrl
        } else {
            val song = RemoteTrack(
                sourceId = requestedUrl,
                sourceUrl = requestedUrl,
                title = title,
                artist = artist,
                durationMs = inputData.getLong(KEY_DURATION, 0L),
                backend = StreamSource.NEWPIPE,
            )
            streamingRepository.get().playableTrack(song).getOrThrow()?.sourceUrl
                ?: return@withContext fail("This song isn't on YouTube Music, so it can't be downloaded.")
        }
        val takenName = AtomicReference<String?>()
        val onTransfer: (Float, Long, String) -> Unit = { progress, eta, line ->
            val name = announcedFileName(line, format)
            if (name == null) {
                val transfer = parseYtDlpTransfer(line, progress)
                val phase = if (progress <= 0f && transfer.bytesReceived == 0L) {
                    DownloadPhase.CONNECTING
                } else {
                    DownloadPhase.DOWNLOADING
                }
                setProgressAsync(downloadProgressData(phase, progress, eta, line, transfer))
                setForegroundAsync(foregroundInfo(progress, title))
            } else if (takenName.get() == null && isInFolder(folder, name)) {
                takenName.set(name)
                engine.cancel(processId)
            }
        }
        val firstTry = engine.download(
            sourceUrl = sourceUrl,
            outputDir = cacheDir.absolutePath,
            processId = processId,
            audioFormat = format.ytArg,
            embedThumbnail = embedThumb,
            onProgress = onTransfer,
        )
        takenName.get()?.let { return@withContext failNameTaken(it) }
        val downloaded = if (firstTry is YtDlpResult.Err && downloadId !in cancellations && canUseOwnSource(sourceUrl, firstTry.message)) {
            Log.i(TAG, "YouTube turned yt-dlp away for $processId; asking the sources that play the song")
            reportProgress(DownloadPhase.SWITCHING_SOURCE, 0f, 0L, "Trying another source")
            val track = RemoteTrack(
                sourceId = sourceUrl,
                sourceUrl = sourceUrl,
                title = title,
                artist = artist,
                durationMs = inputData.getLong(KEY_DURATION, 0L),
                backend = StreamSource.NEWPIPE,
            )
            val file = downloadFromOwnSource(track, streamingRepository.get(), stopped = { downloadId in cancellations }) { stream ->
                engine.downloadAddress(stream, track, cacheDir.absolutePath, processId, format.ytArg, embedThumb, onTransfer)
            }
            telemetry.record("download", if (file == null) "ownSource:failed" else "ownSource:ok")
            file?.let { YtDlpResult.Ok(it) } ?: firstTry
        } else {
            firstTry
        }
        takenName.get()?.let { return@withContext failNameTaken(it) }

        when (downloaded) {
            is YtDlpResult.Err -> return@withContext fail(downloaded.message)
            is YtDlpResult.Ok -> {
                val cacheFile = File(downloaded.value)
                if (!cacheFile.exists()) return@withContext fail("download produced no file")

                reportProgress(DownloadPhase.PROCESSING, 1f, 0L, "Processing downloaded audio")
                val settings = settingsRepository.observeSettings().first()
                val enriched = if (settings.enricherBehavior.allows(com.tanos.inami.model.EnrichmentContext.DOWNLOADS)) {
                    val options = settings.metadataEnricherOptions.ifEmpty { MetadataEnricherOption.entries }.forFileTags()
                    runCatching {
                        fetchMetadataWithPrimaryArtistRetry(
                            input = MetadataInput(title = title, artist = artist, album = album, sourceUrl = sourceUrl),
                            existing = null,
                            onRetry = { retryLabel ->
                                setProgressAsync(
                                    downloadProgressData(
                                        DownloadPhase.PROCESSING,
                                        1f,
                                        0L,
                                        "Looking for song info as $retryLabel",
                                    ),
                                )
                            },
                        ) { retryInput, retryExisting ->
                            metadataFetcher.fetch(
                                input = retryInput,
                                existing = retryExisting,
                                options = options,
                                customProviders = settings.customMetadataProviders.filter { it.enabled && it.category !in NOT_IN_FILE_TAGS },
                                onProgress = { step ->
                                    setProgressAsync(
                                        downloadProgressData(
                                            DownloadPhase.PROCESSING,
                                            1f,
                                            0L,
                                            "Enriching: $step",
                                        ),
                                    )
                                },
                            )
                        }
                    }.onFailure { error ->
                        if (error is CancellationException) throw error
                        Log.w(TAG, "Download metadata enrichment failed for $title", error)
                    }.getOrNull()
                } else {
                    null
                }
                reportProgress(DownloadPhase.TAGGING, 1f, 0L, "Writing song info into the file")
                val resolvedAlbum = preferredDownloadAlbum(album, enriched?.album)
                if (enriched == null) {
                    runCatching { tagWriter.writeBasicTags(cacheFile, title, artist, resolvedAlbum) }
                } else {
                    tagWriter.writeBasicTags(cacheFile, title, artist, resolvedAlbum)
                    tagWriter.writeTags(
                        TagEdit(
                            sourceUri = cacheFile.toURI().toString(),
                            title = enriched.title ?: title,
                            artist = enriched.artist ?: artist,
                            album = resolvedAlbum,
                            genre = enriched.genres.joinToString(", ").ifBlank { null },
                            year = enriched.releaseDate?.take(4)?.toIntOrNull(),
                            lyrics = enriched.lyrics,
                        ),
                    )
                }
                tagCleaner.clean(cacheFile)

                reportProgress(
                    DownloadPhase.MOVING_TO_DESTINATION,
                    1f,
                    0L,
                    "Publishing completed file",
                )
                if (downloadId in cancellations) return@withContext cancelled()
                // Asked again: the user may have picked another folder while the song was loading.
                val destTreeUri = downloadFolder.usableFolder(inputData.getString(KEY_DEST_TREE)) ?: return@withContext noFolder()
                val libraryUri = when (val publish = copyIntoTree(destTreeUri, cacheFile)) {
                    is PublishResult.Success -> publish.uri
                    is PublishResult.Failure -> return@withContext fail(
                        publish.reason,
                        publish.kind,
                        publish.recoveryAction,
                    )
                }

                mediaScan(libraryUri)
                runCatching { libraryRepository.addDownloadedFiles(destTreeUri, listOf(libraryUri)) }
                    .onFailure { Log.w(TAG, "The saved song waits for the next library scan", it) }
                Log.i(TAG, "Completed $format download $processId at $libraryUri")
                telemetry.record("download", "done:${format.name}")
                Result.success(workDataOf(KEY_LIBRARY_URI to libraryUri))
            }
        }
        } catch (cancel: CancellationException) {
            ytDlpEngine?.cancel(processId)
            throw cancel
        } catch (error: Exception) {
            Log.w(TAG, "Download $processId crashed", error)
            fail(error.message ?: error.javaClass.simpleName)
        } finally {
            runCatching { processDir.deleteRecursively() }
                .onFailure { Log.w(TAG, "Could not clean temporary download files", it) }
        }
    }

    private fun isInFolder(treeUri: String, name: String): Boolean = runCatching {
        DocumentFile.fromTreeUri(appContext, Uri.parse(treeUri))?.findFile(name) != null
    }.getOrDefault(false)

    private fun failNameTaken(name: String): Result = fail(nameTaken(name), DownloadFailureKind.DESTINATION_EXISTS, NAME_TAKEN_ACTION)

    private fun nameTaken(name: String) = "A file named $name already exists. It was not overwritten."

    /** Publishes [cacheFile] into [treeUri] without exposing a partial or overwritten final file. */
    private fun copyIntoTree(treeUri: String, cacheFile: File): PublishResult {
        val tree = runCatching { DocumentFile.fromTreeUri(appContext, Uri.parse(treeUri)) }.getOrNull()
            ?: return PublishResult.Failure(
                "The download folder is no longer available.",
                DownloadFailureKind.DESTINATION_PERMISSION,
                "Choose download folder",
            )
        val canWrite = runCatching { tree.canWrite() }.getOrDefault(false)
        if (!canWrite) {
            return PublishResult.Failure(
                "Inami no longer has permission to write to the download folder.",
                DownloadFailureKind.DESTINATION_PERMISSION,
                "Choose download folder",
            )
        }
        val existing = runCatching { tree.findFile(cacheFile.name) }
            .getOrElse {
                return PublishResult.Failure(
                    "Inami couldn't inspect the download folder.",
                    DownloadFailureKind.DESTINATION_PERMISSION,
                    "Choose download folder",
                )
            }
        if (existing != null) {
            return PublishResult.Failure(nameTaken(cacheFile.name), DownloadFailureKind.DESTINATION_EXISTS, NAME_TAKEN_ACTION)
        }

        val temporaryName = ".inami-${id}.part"
        runCatching { tree.findFile(temporaryName)?.delete() }
        var temporary: DocumentFile? = null
        return try {
            temporary = tree.createFile(PART_FILE_TYPE, temporaryName)
                ?: return PublishResult.Failure(
                    "The destination refused to create a temporary file.",
                    DownloadFailureKind.DESTINATION_PERMISSION,
                    "Choose download folder",
                )
            val output = appContext.contentResolver.openOutputStream(temporary.uri, "w")
            if (output == null) {
                temporary.delete()
                return PublishResult.Failure(
                    "The destination refused the file write.",
                    DownloadFailureKind.DESTINATION_PERMISSION,
                    "Choose download folder",
                )
            }
            output.use { stream ->
                cacheFile.inputStream().use { input -> input.copyTo(stream) }
            }
            if (!temporary.renameTo(cacheFile.name)) {
                temporary.delete()
                return PublishResult.Failure(
                    "The destination couldn't publish the completed file.",
                    DownloadFailureKind.PROCESSING,
                )
            }
            PublishResult.Success(temporary.uri.toString())
        } catch (error: SecurityException) {
            runCatching { temporary?.delete() }
            PublishResult.Failure(
                "Inami no longer has permission to write to the download folder.",
                DownloadFailureKind.DESTINATION_PERMISSION,
                "Choose download folder",
            )
        } catch (error: Throwable) {
            runCatching { temporary?.delete() }
            val kind = failureKind(error.message.orEmpty())
            PublishResult.Failure(
                reason = if (kind == DownloadFailureKind.STORAGE_FULL) {
                    "The destination is out of storage space. Free space and retry."
                } else {
                    "The completed file couldn't be moved to the destination."
                },
                kind = kind,
                recoveryAction = if (kind == DownloadFailureKind.STORAGE_FULL) "Free storage space" else null,
            )
        }
    }

    private sealed interface PublishResult {
        data class Success(val uri: String) : PublishResult
        data class Failure(
            val reason: String,
            val kind: DownloadFailureKind,
            val recoveryAction: String? = null,
        ) : PublishResult
    }

    private suspend fun reportProgress(
        phase: DownloadPhase,
        progress: Float,
        etaSeconds: Long,
        line: String,
    ) {
        setProgress(downloadProgressData(phase, progress, etaSeconds, line))
    }

    private fun downloadProgressData(
        phase: DownloadPhase,
        progress: Float,
        etaSeconds: Long,
        line: String,
        transfer: DownloadTransfer = DownloadTransfer(0L, null, 0L),
    ) = workDataOf(
        KEY_PHASE to phase.name,
        KEY_PROGRESS to progress.coerceIn(0f, 1f),
        KEY_ETA to etaSeconds,
        KEY_LINE to ProviderDiagnostics.redact(line).take(MAX_PROGRESS_LINE_LENGTH),
        KEY_BYTES_RECEIVED to transfer.bytesReceived,
        KEY_TOTAL_BYTES to (transfer.totalBytes ?: UNKNOWN_TOTAL_BYTES),
        KEY_BYTES_PER_SECOND to transfer.bytesPerSecond,
    )

    private fun mediaScan(uri: String) {
        // SAF document URIs are scanned by the system; trigger a scan for the underlying path when
        runCatching {
            MediaScannerConnection.scanFile(appContext, arrayOf(Uri.parse(uri).path ?: return), null, null)
        }
    }

    private fun fail(
        reason: String,
        kind: DownloadFailureKind = failureKind(reason),
        recoveryAction: String? = when (kind) {
            DownloadFailureKind.STORAGE_FULL -> "Free storage space"
            DownloadFailureKind.DESTINATION_PERMISSION -> "Choose download folder"
            else -> null
        },
    ): Result {
        // A cancelled yt-dlp process ends in an error; it is still the user's cancel, not a failure.
        if (downloadId in cancellations) return cancelled()
        Log.e(TAG, "Download $id failed: ${ProviderDiagnostics.redact(reason).take(MAX_FAILURE_LENGTH)}")
        val safeReason = ProviderDiagnostics.redact(shownFailure(reason, kind)).take(MAX_FAILURE_LENGTH)
        telemetry.record("download", "failed:${kind.name}")
        cancellations.fail(downloadId, DownloadFailure(safeReason, kind, recoveryAction, System.currentTimeMillis()))
        // Reported as success with a failure payload: a FAILED request would also fail every download queued
        // behind it in the same lane, and those would show no reason at all.
        return Result.success(
            workDataOf(
                KEY_FAILURE to safeReason,
                KEY_FAILURE_KIND to kind.name,
                KEY_RECOVERY_ACTION to recoveryAction.orEmpty(),
            ),
        )
    }

    private fun noFolder(): Result = fail(
        (downloadFolder.problem.value ?: DownloadFolderProblem.NO_ACCESS).reason,
        DownloadFailureKind.DESTINATION_PERMISSION,
    )

    private fun cancelled(): Result {
        if (cancellations.isPaused(downloadId)) {
            Log.i(TAG, "Download $downloadId paused")
            return Result.success(workDataOf(KEY_PAUSED to true))
        }
        cancellations.consume(downloadId)
        Log.i(TAG, "Download $downloadId cancelled")
        telemetry.record("download", "cancelled")
        return Result.success(workDataOf(KEY_CANCELLED to true))
    }

    private fun foregroundInfo(progress: Float, title: String): ForegroundInfo =
        downloadForegroundInfo(appContext, id, title, progress)

    companion object {
        private const val TAG = "DownloadWorker"

        const val KEY_SOURCE_URL = "source_url"
        const val KEY_DEST_TREE = "dest_tree"
        const val KEY_FORMAT = "format"
        const val KEY_TITLE = "title"
        const val KEY_ARTIST = "artist"
        const val KEY_ALBUM = "album"
        const val KEY_EMBED_THUMB = "embed_thumb"
        const val KEY_DURATION = "duration"

        const val KEY_PHASE = "phase"
        const val KEY_PROGRESS = "progress"
        const val KEY_ETA = "eta"
        const val KEY_LINE = "line"
        const val KEY_BYTES_RECEIVED = "bytes_received"
        const val KEY_TOTAL_BYTES = "total_bytes"
        const val KEY_BYTES_PER_SECOND = "bytes_per_second"
        const val KEY_LIBRARY_URI = "library_uri"
        const val KEY_FAILURE = "failure"
        const val KEY_CANCELLED = "cancelled"
        const val KEY_PAUSED = "paused"
        const val KEY_FAILURE_KIND = "failure_kind"
        const val KEY_RECOVERY_ACTION = "recovery_action"

        /** With an audio type the folder adds its own ending, and a part that is left behind shows up as a song. */
        private const val PART_FILE_TYPE = "application/octet-stream"
        private const val NAME_TAKEN_ACTION = "Choose another folder or remove the existing file"
        private const val MIN_FREE_BYTES = 50L * 1024 * 1024
        private const val UNKNOWN_TOTAL_BYTES = -1L
        private const val MAX_PROGRESS_LINE_LENGTH = 240
        private const val MAX_FAILURE_LENGTH = 500
    }
}

/** The name the finished song gets, when [line] is yt-dlp telling its path. The ending changes with the conversion. */
internal fun announcedFileName(line: String, format: DownloadFormat): String? {
    if (!line.startsWith(YtDlpEngine.FILE_NAME_LINE)) return null
    val file = File(line.removePrefix(YtDlpEngine.FILE_NAME_LINE).trim())
    return "${file.nameWithoutExtension}.${format.ytArg}"
}

private val SIGN_IN_CHECK_HINTS = listOf("not a bot", "sign in to confirm", "po token")
private val UNAVAILABLE_SOURCE_HINTS = listOf(
    "video unavailable",
    "video is not available",
    "private video",
    "has been removed",
    "has been terminated",
    "available in your country",
)
private val TOOL_OUTPUT = Regex("""(ERROR|WARNING):|Traceback|yt-dlp|YoutubeDL""")

internal fun failureKind(reason: String): DownloadFailureKind {
    val normalized = reason.lowercase()
    return when {
        // The answer carries links, so it has to be recognised before the "http" of a lost connection.
        SIGN_IN_CHECK_HINTS.any(normalized::contains) -> DownloadFailureKind.SIGN_IN_CHECK
        "requested format" !in normalized && UNAVAILABLE_SOURCE_HINTS.any(normalized::contains) ->
            DownloadFailureKind.SOURCE_UNAVAILABLE
        listOf("no space", "enospc", "disk full", "storage full").any(normalized::contains) ->
            DownloadFailureKind.STORAGE_FULL
        listOf("permission", "access denied", "eacces", "securityexception").any(normalized::contains) ->
            DownloadFailureKind.DESTINATION_PERMISSION
        listOf("timeout", "network", "connection", "dns", "http", "address associated", "resolve host").any(normalized::contains) ->
            DownloadFailureKind.NETWORK
        else -> DownloadFailureKind.PROCESSING
    }
}

/** What the user reads. The downloader's own output only goes to the log. */
internal fun shownFailure(reason: String, kind: DownloadFailureKind): String = when {
    kind == DownloadFailureKind.SOURCE_UNAVAILABLE ->
        "This YouTube upload is unavailable: removed, private or blocked in your region."
    kind == DownloadFailureKind.SIGN_IN_CHECK ->
        "YouTube asked for a sign-in check. Try again later, or connect your YouTube account in Settings › Accounts & sources."
    !TOOL_OUTPUT.containsMatchIn(reason) -> reason
    kind == DownloadFailureKind.NETWORK -> "The connection dropped. Check it and try again."
    kind == DownloadFailureKind.STORAGE_FULL -> "Your storage is full. Free some space and try again."
    kind == DownloadFailureKind.DESTINATION_PERMISSION -> "Inami can't write to the download folder. Choose it again."
    else -> "This song couldn't be downloaded. Try again, or pick another version."
}

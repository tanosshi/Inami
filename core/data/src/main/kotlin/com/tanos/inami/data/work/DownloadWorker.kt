package com.tanos.inami.data.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tanos.inami.common.ProviderDiagnostics
import com.tanos.inami.common.PlaybackHaptics
import com.tanos.inami.data.ACTION_OPEN_DOWNLOADS
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.SettingsRepository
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
import com.tanos.inami.network.YtDlpResult
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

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

@HiltWorker
internal class DownloadWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val ytDlpEngine: YtDlpEngine,
    private val tagWriter: TagWriter,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val metadataFetcher: MetadataFetcher,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val sourceUrl = inputData.getString(KEY_SOURCE_URL) ?: return@withContext fail("missing source url")
        val destTreeUri = inputData.getString(KEY_DEST_TREE) ?: return@withContext fail("missing dest tree")
        val format = inputData.getString(KEY_FORMAT)?.let { runCatching { DownloadFormat.valueOf(it) }.getOrNull() }
            ?: DownloadFormat.MP3
        val title = inputData.getString(KEY_TITLE).orEmpty()
        val artist = inputData.getString(KEY_ARTIST).orEmpty()
        val album = inputData.getString(KEY_ALBUM).orEmpty()
        val embedThumb = inputData.getBoolean(KEY_EMBED_THUMB, true)
        val processId = id.toString()

        Log.i(TAG, "Starting $format download $processId")
        setForeground(foregroundInfo(0f, title))

        // Ensure the native runtime is up (idempotent). TODO: YoutubeDL.init(context) must
        if (!ytDlpEngine.isInitialized) {
            reportProgress(DownloadPhase.PREPARING, 0f, 0L, "Preparing download engine")
            when (val init = ytDlpEngine.init()) {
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
        val downloaded = ytDlpEngine.download(
            sourceUrl = sourceUrl,
            outputDir = cacheDir.absolutePath,
            processId = processId,
            audioFormat = format.ytArg,
            embedThumbnail = embedThumb,
        ) { progress, eta, line ->
            val transfer = parseYtDlpTransfer(line, progress)
            val phase = if (progress <= 0f && transfer.bytesReceived == 0L) {
                DownloadPhase.CONNECTING
            } else {
                DownloadPhase.DOWNLOADING
            }
            setProgressAsync(downloadProgressData(phase, progress, eta, line, transfer))
            setForegroundAsync(foregroundInfo(progress, title))
        }

        when (downloaded) {
            is YtDlpResult.Err -> return@withContext fail(downloaded.message)
            is YtDlpResult.Ok -> {
                val cacheFile = File(downloaded.value)
                if (!cacheFile.exists()) return@withContext fail("download produced no file")

                reportProgress(DownloadPhase.PROCESSING, 1f, 0L, "Processing downloaded audio")
                val settings = settingsRepository.observeSettings().first()
                val enriched = if (settings.enricherBehavior.allows(com.tanos.inami.model.EnrichmentContext.DOWNLOADS)) {
                    val options = settings.metadataEnricherOptions.ifEmpty {
                        MetadataEnricherOption.entries.toSet()
                    }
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
                                        "Enriching metadata: retrying with $retryLabel",
                                    ),
                                )
                            },
                        ) { retryInput, retryExisting ->
                            metadataFetcher.fetch(
                                input = retryInput,
                                existing = retryExisting,
                                options = options,
                                customProviders = settings.customMetadataProviders.filter { it.enabled },
                                onProgress = { step ->
                                    setProgressAsync(
                                        downloadProgressData(
                                            DownloadPhase.PROCESSING,
                                            1f,
                                            0L,
                                            "Enriching metadata: $step",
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
                reportProgress(DownloadPhase.TAGGING, 1f, 0L, "Writing metadata tags")
                val resolvedAlbum = preferredDownloadAlbum(album, enriched?.album)
                if (enriched == null) {
                    runCatching { tagWriter.writeBasicTags(cacheFile, title, artist, resolvedAlbum) }
                } else {
                    tagWriter.writeBasicTags(cacheFile, title, artist, resolvedAlbum)
                    tagWriter.writeTags(
                        TagEdit(
                            sourceUri = cacheFile.toURI().toString(),
                            isSafSourced = false,
                            title = enriched.title ?: title,
                            artist = enriched.artist ?: artist,
                            album = resolvedAlbum,
                            genre = enriched.genres.joinToString(", ").ifBlank { null },
                            year = enriched.releaseDate?.take(4)?.toIntOrNull(),
                            lyrics = enriched.lyrics,
                        ),
                    )
                }

                reportProgress(
                    DownloadPhase.MOVING_TO_DESTINATION,
                    1f,
                    0L,
                    "Publishing completed file",
                )
                val libraryUri = when (val publish = copyIntoTree(destTreeUri, cacheFile, format)) {
                    is PublishResult.Success -> publish.uri
                    is PublishResult.Failure -> return@withContext fail(
                        publish.reason,
                        publish.kind,
                        publish.recoveryAction,
                    )
                }

                mediaScan(libraryUri)
                runCatching { libraryRepository.addSafTree(destTreeUri) }
                Log.i(TAG, "Completed $format download $processId at $libraryUri")
                PlaybackHaptics.playCastSearch(appContext)
                Result.success(workDataOf(KEY_LIBRARY_URI to libraryUri))
            }
        }
        } catch (cancel: CancellationException) {
            ytDlpEngine.cancel(processId)
            throw cancel
        } finally {
            runCatching { processDir.deleteRecursively() }
                .onFailure { Log.w(TAG, "Could not clean temporary download files", it) }
        }
    }

    /** Publishes [cacheFile] into [treeUri] without exposing a partial or overwritten final file. */
    private fun copyIntoTree(treeUri: String, cacheFile: File, format: DownloadFormat): PublishResult {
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
                    "Inami could not inspect the download folder.",
                    DownloadFailureKind.DESTINATION_PERMISSION,
                    "Choose download folder",
                )
            }
        if (existing != null) {
            return PublishResult.Failure(
                "A file named ${cacheFile.name} already exists. It was not overwritten.",
                DownloadFailureKind.DESTINATION_EXISTS,
                "Choose another folder or remove the existing file",
            )
        }

        val mime = if (format == DownloadFormat.FLAC) "audio/flac" else "audio/mpeg"
        val temporaryName = ".inami-${id}.part"
        runCatching { tree.findFile(temporaryName)?.delete() }
        var temporary: DocumentFile? = null
        return try {
            temporary = tree.createFile(mime, temporaryName)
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
                    "The destination could not publish the completed file.",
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
                    "The completed file could not be moved to the destination."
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

    private fun failureKind(reason: String): DownloadFailureKind {
        val normalized = reason.lowercase()
        return when {
            listOf("no space", "enospc", "disk full", "storage full").any(normalized::contains) ->
                DownloadFailureKind.STORAGE_FULL
            listOf("permission", "access denied", "eacces", "securityexception").any(normalized::contains) ->
                DownloadFailureKind.DESTINATION_PERMISSION
            listOf("timeout", "network", "connection", "dns", "http").any(normalized::contains) ->
                DownloadFailureKind.NETWORK
            else -> DownloadFailureKind.PROCESSING
        }
    }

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
        val safeReason = ProviderDiagnostics.redact(reason).take(MAX_FAILURE_LENGTH)
        Log.e(TAG, "Download $id failed: $safeReason")
        PlaybackHaptics.playCastSearch(appContext)
        return Result.failure(
            workDataOf(
                KEY_FAILURE to safeReason,
                KEY_FAILURE_KIND to kind.name,
                KEY_RECOVERY_ACTION to recoveryAction.orEmpty(),
            ),
        )
    }

    private fun foregroundInfo(progress: Float, title: String): ForegroundInfo {
        val manager = appContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val openDownloadsIntent = appContext.packageManager
            .getLaunchIntentForPackage(appContext.packageName)
            ?.apply { action = ACTION_OPEN_DOWNLOADS }
            ?: Intent()
        val contentIntent = PendingIntent.getActivity(
            appContext,
            OPEN_DOWNLOADS_REQUEST_CODE,
            openDownloadsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val percent = (progress.coerceIn(0f, 1f) * 100).toInt()
        val notification: Notification = Notification.Builder(appContext, CHANNEL_ID)
            .setContentTitle("Downloads are in progress")
            .setContentText(title.takeIf(String::isNotBlank)?.let { "$it · $percent%" } ?: "$percent%")
            .setProgress(100, percent, false)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentIntent(contentIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
        val notificationId = NOTIFICATION_ID_BASE + (id.hashCode() and 0x0fff)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    companion object {
        private const val TAG = "DownloadWorker"

        const val KEY_SOURCE_URL = "source_url"
        const val KEY_DEST_TREE = "dest_tree"
        const val KEY_FORMAT = "format"
        const val KEY_TITLE = "title"
        const val KEY_ARTIST = "artist"
        const val KEY_ALBUM = "album"
        const val KEY_EMBED_THUMB = "embed_thumb"

        const val KEY_PHASE = "phase"
        const val KEY_PROGRESS = "progress"
        const val KEY_ETA = "eta"
        const val KEY_LINE = "line"
        const val KEY_BYTES_RECEIVED = "bytes_received"
        const val KEY_TOTAL_BYTES = "total_bytes"
        const val KEY_BYTES_PER_SECOND = "bytes_per_second"
        const val KEY_LIBRARY_URI = "library_uri"
        const val KEY_FAILURE = "failure"
        const val KEY_FAILURE_KIND = "failure_kind"
        const val KEY_RECOVERY_ACTION = "recovery_action"

        private const val UNKNOWN_TOTAL_BYTES = -1L
        private const val MAX_PROGRESS_LINE_LENGTH = 240
        private const val MAX_FAILURE_LENGTH = 500

        const val CHANNEL_ID = "inami_downloads"
        private const val NOTIFICATION_ID_BASE = 4201
        private const val OPEN_DOWNLOADS_REQUEST_CODE = 4
    }
}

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
import com.tanos.inami.common.SharedHaptics
import com.tanos.inami.data.ACTION_OPEN_DOWNLOADS
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.impl.fetchMetadataWithPrimaryArtistRetry
import com.tanos.inami.data.internal.TagEdit
import com.tanos.inami.data.internal.TagWriter
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpResult
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal fun preferredDownloadAlbum(sourceAlbum: String?, enrichedAlbum: String?): String? =
    enrichedAlbum?.takeIf(String::isNotBlank) ?: sourceAlbum?.takeIf(String::isNotBlank)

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

        Log.i(TAG, "Starting $format download $processId for $sourceUrl")
        setForeground(foregroundInfo(0f, title))

        // Ensure the native runtime is up (idempotent). TODO: YoutubeDL.init(context) must
        if (!ytDlpEngine.isInitialized) {
            setProgress(workDataOf(KEY_PROGRESS to 0f, KEY_ETA to 0L, KEY_LINE to "Initializing yt-dlp runtime"))
            when (val init = ytDlpEngine.init()) {
                is YtDlpResult.Err -> return@withContext fail("yt-dlp init failed: ${init.message}")
                is YtDlpResult.Ok -> Unit
            }
        }

        val cacheDir = File(appContext.cacheDir, "downloads").apply { mkdirs() }
        setProgress(
            workDataOf(
                KEY_PROGRESS to 0f,
                KEY_ETA to 0L,
                KEY_LINE to "Starting yt-dlp ${format.name} extraction and conversion",
            ),
        )
        val downloaded = ytDlpEngine.download(
            sourceUrl = sourceUrl,
            outputDir = cacheDir.absolutePath,
            processId = processId,
            audioFormat = format.ytArg,
            embedThumbnail = embedThumb,
        ) { progress, eta, line ->
            setProgressAsync(workDataOf(KEY_PROGRESS to progress, KEY_ETA to eta, KEY_LINE to line))
            setForegroundAsync(foregroundInfo(progress, title))
        }

        when (downloaded) {
            is YtDlpResult.Err -> return@withContext fail(downloaded.message)
            is YtDlpResult.Ok -> {
                val cacheFile = File(downloaded.value)
                if (!cacheFile.exists()) return@withContext fail("download produced no file")

                setProgress(workDataOf(KEY_PROGRESS to 1f, KEY_ETA to 0L, KEY_LINE to "Writing tags"))
                val settings = settingsRepository.observeSettings().first()
                val enriched = if (settings.autoEnrichEnabled) {
                    val options = settings.metadataEnricherOptions.ifEmpty {
                        MetadataEnricherOption.entries.toSet()
                    }
                    runCatching {
                        fetchMetadataWithPrimaryArtistRetry(
                            input = MetadataInput(title = title, artist = artist, album = album, sourceUrl = sourceUrl),
                            existing = null,
                            onRetry = { retryLabel ->
                                setProgressAsync(
                                    workDataOf(
                                        KEY_PROGRESS to 1f,
                                        KEY_ETA to 0L,
                                        KEY_LINE to "Enriching metadata: retrying with $retryLabel",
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
                                        workDataOf(
                                            KEY_PROGRESS to 1f,
                                            KEY_ETA to 0L,
                                            KEY_LINE to "Enriching metadata: $step",
                                        ),
                                    )
                                },
                            )
                        }
                    }.onFailure { error ->
                        Log.w(TAG, "Download metadata enrichment failed for $title", error)
                    }.getOrNull()
                } else {
                    null
                }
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

                setProgress(workDataOf(KEY_PROGRESS to 1f, KEY_ETA to 0L, KEY_LINE to "Copying into the music library"))
                val libraryUri = copyIntoTree(destTreeUri, cacheFile, format)
                    ?: return@withContext fail("could not copy into download tree")

                runCatching { cacheFile.delete() }
                runCatching { cacheFile.parentFile?.delete() }
                mediaScan(libraryUri)
                runCatching { libraryRepository.addSafTree(destTreeUri) }
                Log.i(TAG, "Completed $format download $processId at $libraryUri")
                SharedHaptics.playCastSearch(appContext)
                Result.success(workDataOf(KEY_LIBRARY_URI to libraryUri))
            }
        }
    }

    /** Copies [cacheFile] into the persisted SAF [treeUri] and returns the new document URI. */
    private fun copyIntoTree(treeUri: String, cacheFile: File, format: DownloadFormat): String? {
        val tree = DocumentFile.fromTreeUri(appContext, Uri.parse(treeUri)) ?: return null
        val mime = if (format == DownloadFormat.FLAC) "audio/flac" else "audio/mpeg"
        val target = tree.createFile(mime, cacheFile.name) ?: return null
        appContext.contentResolver.openOutputStream(target.uri)?.use { out ->
            cacheFile.inputStream().use { it.copyTo(out) }
        } ?: return null
        return target.uri.toString()
    }

    private fun mediaScan(uri: String) {
        // SAF document URIs are scanned by the system; trigger a scan for the underlying path when
        runCatching {
            MediaScannerConnection.scanFile(appContext, arrayOf(Uri.parse(uri).path ?: return), null, null)
        }
    }

    private fun fail(reason: String): Result {
        Log.e(TAG, "Download $id failed: $reason")
        SharedHaptics.playCastSearch(appContext)
        return Result.failure(workDataOf(KEY_FAILURE to reason))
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

        const val KEY_PROGRESS = "progress"
        const val KEY_ETA = "eta"
        const val KEY_LINE = "line"
        const val KEY_LIBRARY_URI = "library_uri"
        const val KEY_FAILURE = "failure"

        const val CHANNEL_ID = "inami_downloads"
        private const val NOTIFICATION_ID_BASE = 4201
        private const val OPEN_DOWNLOADS_REQUEST_CODE = 4
    }
}

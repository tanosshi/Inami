package com.tanos.inami.data.storage

import android.content.Context
import com.tanos.inami.model.StorageArea
import java.io.File

/**
 * Where each part of Inami keeps its files. Folder names mirror the constants of the modules that own them;
 * Storage Sense only reads sizes here, so a renamed folder shows up under "Other" instead of breaking anything.
 */
internal object StorageFolders {
    fun artworkCache(context: Context) = File(context.cacheDir, "inami_artwork_cache")

    fun crashReports(context: Context) = File(context.filesDir, "crash_reports")

    fun lastFmHistory(context: Context) = File(context.filesDir, "lastfm-history")

    fun databases(context: Context): File = context.getDatabasePath(PLACEHOLDER_DB).parentFile ?: File(context.dataDir, "databases")

    fun temporaryRoots(context: Context, includeDownloadWork: Boolean): List<File> = buildList {
        listOf("font-import", "cover-edits", "player-looks", "head-tracking").forEach { add(File(context.cacheDir, it)) }
        if (includeDownloadWork) {
            listOf("downloads", "taildrive", "soulseek", "soulseek_save").forEach { add(File(context.cacheDir, it)) }
        }
    }

    /** Folders per area; [StorageArea.APP] and [StorageArea.OTHER] are computed, not walked. */
    fun byArea(context: Context): Map<StorageArea, List<File>> {
        val cache = context.cacheDir
        val files = context.filesDir
        val noBackup = context.noBackupFilesDir
        return mapOf(
            StorageArea.LIBRARY_DATA to listOf(databases(context), File(files.parentFile, "datastore")),
            StorageArea.ARTWORK_CACHE to listOf(artworkCache(context)),
            StorageArea.SAVED_ARTWORK to listOf(
                File(files, "fetched_artwork"),
                File(files, "embedded_artwork"),
                File(files, "edited-covers"),
                File(noBackup, "remote_artwork"),
                File(noBackup, "old-tags"),
            ),
            StorageArea.STREAM_CACHE to listOf(File(cache, "media_stream_cache"), File(cache, "soulseek_stream"), File(cache, "soulseek_replay")),
            StorageArea.WAVEFORMS to listOf(File(cache, "waveforms")),
            StorageArea.LAST_FM to listOf(
                lastFmHistory(context),
                File(files, "lastfm_snapshots"),
                File(files, "lastfm_profile_avatars"),
            ),
            StorageArea.YOUTUBE to listOf(
                File(noBackup, "youtubedl-android"),
                File(cache, "yt-dlp"),
                File(noBackup, "search_metadata.json"),
            ),
            StorageArea.SOULSEEK to listOfNotNull(context.getExternalFilesDir("SoulseekDownloads")),
            StorageArea.TEMPORARY to temporaryRoots(context, includeDownloadWork = true),
            StorageArea.CRASH_REPORTS to listOf(crashReports(context)),
        )
    }

    private const val PLACEHOLDER_DB = "inami.db"
}

internal fun File.treeSize(): Long = when {
    !exists() -> 0L
    isFile -> length()
    else -> walkTopDown().filter(File::isFile).sumOf(File::length)
}

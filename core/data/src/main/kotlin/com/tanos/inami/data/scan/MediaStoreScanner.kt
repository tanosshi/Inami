package com.tanos.inami.data.scan

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal class MediaStoreScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun scan(
        ignoredTreeUris: Collection<String> = emptyList(),
    ): List<RawScanItem> = withContext(ioDispatcher) {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = buildList {
            addAll(
                listOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.ALBUM_ID,
                    MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.TRACK,
                    MediaStore.Audio.Media.YEAR,
                    MediaStore.Audio.Media.DATE_MODIFIED,
                    MediaStore.Audio.Media.DATE_ADDED,
                    MediaStore.Audio.Media.SIZE,
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.MIME_TYPE,
                ),
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.AudioColumns.GENRE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
                add(MediaStore.MediaColumns.VOLUME_NAME)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Audio.Media.DATA)
            }
        }.toTypedArray()
        // Stock Android has no DSD MIME type, so DSD rows often lack IS_MUSIC.
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR " +
            "LOWER(${MediaStore.Audio.Media.DISPLAY_NAME}) LIKE '%.dsf' OR " +
            "LOWER(${MediaStore.Audio.Media.DISPLAY_NAME}) LIKE '%.dff'"
        val items = mutableListOf<RawScanItem>()
        val ignoredFolders = IgnoredFolderMatcher.fromTreeUris(ignoredTreeUris)

        context.contentResolver.query(collection, projection, selection, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val trackCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val yearCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val dateModCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val displayNameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val mimeTypeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val genreCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndexOrThrow(MediaStore.Audio.AudioColumns.GENRE)
            } else {
                -1
            }
            val relativePathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            } else {
                -1
            }
            val volumeNameCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.VOLUME_NAME)
            } else {
                -1
            }
            @Suppress("DEPRECATION")
            val absolutePathCol = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                val sizeBytes = cursor.getLong(sizeCol)
                if (!isScannableAudioFile(
                        name = cursor.getString(displayNameCol),
                        mimeType = cursor.getString(mimeTypeCol),
                        sizeBytes = sizeBytes,
                    )
                ) {
                    continue
                }

                val relativePath = relativePathCol.takeIf { it >= 0 }?.let(cursor::getString)
                val volumeName = volumeNameCol.takeIf { it >= 0 }?.let(cursor::getString)
                val absolutePath = absolutePathCol.takeIf { it >= 0 }?.let(cursor::getString)
                if (ignoredFolders.containsMediaStoreItem(relativePath, volumeName, absolutePath)) {
                    continue
                }

                val id = cursor.getLong(idCol)
                val contentUri = ContentUris.withAppendedId(collection, id)
                val albumId = cursor.getLong(albumIdCol)
                val artworkUri = ContentUris.withAppendedId(ALBUM_ART_BASE, albumId).toString()
                val album = cursor.getString(albumCol).knownTagOr(UNKNOWN_ALBUM)
                val rawTrack = cursor.getInt(trackCol)
                val trackNumber = if (rawTrack > 1000) rawTrack % 1000 else rawTrack

                items += RawScanItem(
                    id = id,
                    displayName = cursor.getString(displayNameCol).orEmpty(),
                    title = cursor.getString(titleCol).orEmpty().ifBlank { "Unknown" },
                    artist = cursor.getString(artistCol).knownTagOr("Unknown Artist"),
                    album = album,
                    durationMs = cursor.getLong(durationCol),
                    trackNumber = trackNumber,
                    year = cursor.getInt(yearCol),
                    sourceUri = contentUri.toString(),
                    artworkUri = artworkUri,
                    dateModifiedSec = cursor.getLong(dateModCol),
                    dateAddedSec = cursor.getLong(dateAddedCol),
                    sizeBytes = sizeBytes,
                    genre = genreCol.takeIf { it >= 0 }?.let(cursor::getString),
                    mimeType = cursor.getString(mimeTypeCol),
                    albumFromFolder = album != UNKNOWN_ALBUM &&
                        album.equals(folderName(relativePath, absolutePath), ignoreCase = true),
                )
            }
        }
        items
    }

    /** Where each audio file lies, in the form [storageFileKey] gives. Empty before Android 10, which has no such columns. */
    suspend fun fileKeys(): Map<Long, String> = withContext(ioDispatcher) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext emptyMap()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.MediaColumns.VOLUME_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
        buildMap {
            context.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, null, null, null)
                ?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val volume = cursor.getString(1) ?: continue
                        val name = cursor.getString(3) ?: continue
                        storageFileKey("$volume:${cursor.getString(2).orEmpty().trimEnd('/')}/$name")?.let { put(cursor.getLong(0), it) }
                    }
                }
        }
    }

    /** MediaStore writes a missing tag as [MediaStore.UNKNOWN_STRING], not as an empty one. */
    private fun String?.knownTagOr(fallback: String): String =
        orEmpty().takeUnless { it.isBlank() || it == MediaStore.UNKNOWN_STRING } ?: fallback

    private fun folderName(relativePath: String?, absolutePath: String?): String? =
        relativePath?.trimEnd('/')?.substringAfterLast('/')?.takeIf(String::isNotEmpty)
            ?: absolutePath?.substringBeforeLast('/', "")?.substringAfterLast('/')?.takeIf(String::isNotEmpty)

    private companion object {
        const val UNKNOWN_ALBUM = "Unknown Album"
        val ALBUM_ART_BASE = android.net.Uri.parse("content://media/external/audio/albumart")
    }
}

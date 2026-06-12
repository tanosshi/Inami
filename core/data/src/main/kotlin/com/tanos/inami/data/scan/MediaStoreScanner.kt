package com.tanos.inami.data.scan

import android.content.ContentUris
import android.content.Context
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
    suspend fun scan(): List<RawScanItem> = withContext(ioDispatcher) {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.SIZE,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val items = mutableListOf<RawScanItem>()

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
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val contentUri = ContentUris.withAppendedId(collection, id)
                val albumId = cursor.getLong(albumIdCol)
                val artworkUri = ContentUris.withAppendedId(ALBUM_ART_BASE, albumId).toString()
                val rawTrack = cursor.getInt(trackCol)
                val trackNumber = if (rawTrack > 1000) rawTrack % 1000 else rawTrack

                items += RawScanItem(
                    id = id,
                    title = cursor.getString(titleCol).orEmpty().ifBlank { "Unknown" },
                    artist = cursor.getString(artistCol).orEmpty().ifBlank { "Unknown Artist" },
                    album = cursor.getString(albumCol).orEmpty().ifBlank { "Unknown Album" },
                    durationMs = cursor.getLong(durationCol),
                    trackNumber = trackNumber,
                    year = cursor.getInt(yearCol),
                    sourceUri = contentUri.toString(),
                    artworkUri = artworkUri,
                    dateModifiedSec = cursor.getLong(dateModCol),
                    sizeBytes = cursor.getLong(sizeCol),
                )
            }
        }
        items
    }

    private companion object {
        val ALBUM_ART_BASE = android.net.Uri.parse("content://media/external/audio/albumart")
    }
}

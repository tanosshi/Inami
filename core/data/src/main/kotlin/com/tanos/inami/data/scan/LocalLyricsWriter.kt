package com.tanos.inami.data.scan

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

internal sealed interface LyricsWriteOutcome {
    data object Success : LyricsWriteOutcome
    data class Skipped(val reason: String) : LyricsWriteOutcome
    data class Failed(val reason: String) : LyricsWriteOutcome
}

@Singleton
internal class LocalLyricsWriter @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun write(
        sourceUri: String,
        displayName: String,
        isSafSourced: Boolean,
        lyrics: String,
    ): LyricsWriteOutcome {
        val uri = runCatching { Uri.parse(sourceUri) }.getOrNull()
            ?: return LyricsWriteOutcome.Skipped("Invalid song URI")
        val lrcName = "${File(displayName).nameWithoutExtension}.lrc"
        return try {
            when (uri.scheme) {
                "file" -> writeFile(File(uri.path.orEmpty()), lrcName, lyrics)
                "content" -> if (isSafSourced) {
                    writeDocumentSibling(uri, lrcName, lyrics)
                } else {
                    writeMediaStoreSibling(uri, lrcName, lyrics)
                }
                null -> writeFile(File(sourceUri), lrcName, lyrics)
                else -> LyricsWriteOutcome.Skipped("Unsupported URI scheme")
            }
        } catch (error: SecurityException) {
            LyricsWriteOutcome.Skipped("Storage permission is required")
        } catch (error: Throwable) {
            LyricsWriteOutcome.Failed(error.message ?: "Could not write LRC file")
        }
    }

    private fun writeFile(audioFile: File, lrcName: String, lyrics: String): LyricsWriteOutcome {
        val parent = audioFile.parentFile ?: return LyricsWriteOutcome.Skipped("Song folder unavailable")
        if (!parent.canWrite()) return LyricsWriteOutcome.Skipped("Song folder is read-only")
        File(parent, lrcName).writeText(lyrics)
        return LyricsWriteOutcome.Success
    }

    private fun writeDocumentSibling(uri: Uri, lrcName: String, lyrics: String): LyricsWriteOutcome {
        if (!DocumentsContract.isDocumentUri(context, uri)) {
            return LyricsWriteOutcome.Skipped("Song is not a writable document")
        }
        val documentId = DocumentsContract.getDocumentId(uri)
        val separator = documentId.lastIndexOf('/')
        if (separator < 0) return LyricsWriteOutcome.Skipped("Song folder unavailable")
        val parentId = documentId.substring(0, separator)
        val siblingId = "$parentId/$lrcName"
        val sibling = DocumentsContract.buildDocumentUriUsingTree(uri, siblingId)
        if (writeUri(sibling, lyrics)) return LyricsWriteOutcome.Success

        val parent = DocumentsContract.buildDocumentUriUsingTree(uri, parentId)
        val created = DocumentsContract.createDocument(
            context.contentResolver,
            parent,
            LRC_MIME_TYPE,
            lrcName,
        ) ?: return LyricsWriteOutcome.Skipped("Could not create a file in the song folder")
        return if (writeUri(created, lyrics)) LyricsWriteOutcome.Success
        else LyricsWriteOutcome.Failed("Could not write the created LRC file")
    }

    private fun writeMediaStoreSibling(uri: Uri, lrcName: String, lyrics: String): LyricsWriteOutcome {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            val path = context.contentResolver.query(
                uri,
                arrayOf(MediaStore.Audio.Media.DATA),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: return LyricsWriteOutcome.Skipped("Song path unavailable")
            return writeFile(File(path), lrcName, lyrics)
        }

        val details = context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.VOLUME_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) null else cursor.getString(0) to cursor.getString(1)
        } ?: return LyricsWriteOutcome.Skipped("Song folder unavailable")
        val collection = MediaStore.Files.getContentUri(details.second)
        val existing = context.contentResolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(details.first, lrcName),
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                android.content.ContentUris.withAppendedId(collection, cursor.getLong(0))
            } else {
                null
            }
        }
        val target = existing ?: context.contentResolver.insert(
            collection,
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, lrcName)
                put(MediaStore.MediaColumns.MIME_TYPE, LRC_MIME_TYPE)
                put(MediaStore.MediaColumns.RELATIVE_PATH, details.first)
            },
        ) ?: return LyricsWriteOutcome.Skipped("Android did not allow creating the LRC file")
        return if (writeUri(target, lyrics)) LyricsWriteOutcome.Success
        else LyricsWriteOutcome.Failed("Could not write the LRC file")
    }

    private fun writeUri(uri: Uri, lyrics: String): Boolean = runCatching {
        context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { writer ->
            writer.write(lyrics)
            true
        } ?: false
    }.getOrDefault(false)

    private companion object {
        const val LRC_MIME_TYPE = "text/plain"
    }
}

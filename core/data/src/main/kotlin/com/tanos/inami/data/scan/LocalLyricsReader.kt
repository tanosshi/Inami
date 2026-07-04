package com.tanos.inami.data.scan

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class LocalLyricsReader @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    data class LocalLyrics(val text: String, val origin: Origin) {
        enum class Origin { SIDECAR, EMBEDDED }
    }

    fun read(sourceUri: String?): LocalLyrics? {
        if (sourceUri.isNullOrBlank()) return null
        val uri = runCatching { Uri.parse(sourceUri) }.getOrNull()
        val sidecar = uri?.let(::readContentSidecar)
        if (!sidecar.isNullOrBlank()) return LocalLyrics(sidecar, LocalLyrics.Origin.SIDECAR)
        val file = runCatching { resolveFile(sourceUri) }.getOrNull() ?: return null
        readSidecar(file)?.let { return LocalLyrics(it, LocalLyrics.Origin.SIDECAR) }
        return readEmbedded(file)?.let { LocalLyrics(it, LocalLyrics.Origin.EMBEDDED) }
    }

    private fun readContentSidecar(uri: Uri): String? {
        if (uri.scheme != "content") return null
        return readDocumentSidecar(uri) ?: readMediaStoreSidecar(uri)
    }

    private fun readDocumentSidecar(uri: Uri): String? = runCatching {
        if (!DocumentsContract.isDocumentUri(context, uri)) return@runCatching null
        val documentId = DocumentsContract.getDocumentId(uri)
        val separator = documentId.lastIndexOf('/')
        if (separator < 0) return@runCatching null
        val parentId = documentId.substring(0, separator)
        val audioName = documentId.substring(separator + 1)
        val baseName = File(audioName).nameWithoutExtension
        for (extension in SIDECAR_EXTENSIONS) {
            val sibling = DocumentsContract.buildDocumentUriUsingTree(
                uri,
                "$parentId/$baseName.$extension",
            )
            readText(sibling)?.takeIf { it.isNotBlank() }?.let { return@runCatching it }
        }
        null
    }.getOrNull()

    private fun readMediaStoreSidecar(uri: Uri): String? = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || uri.authority != MediaStore.AUTHORITY) {
            return@runCatching null
        }
        val projection = arrayOf(
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.VOLUME_NAME,
        )
        val details = context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            Triple(
                cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)),
                cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)),
                cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.VOLUME_NAME)),
            )
        } ?: return@runCatching null
        val baseName = File(details.first).nameWithoutExtension
        val files = MediaStore.Files.getContentUri(details.third)
        for (extension in SIDECAR_EXTENSIONS) {
            val candidateName = "$baseName.$extension"
            val candidate = context.contentResolver.query(
                files,
                arrayOf(MediaStore.Files.FileColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(details.second, candidateName),
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) null
                else android.content.ContentUris.withAppendedId(files, cursor.getLong(0))
            }
            candidate?.let(::readText)?.takeIf { it.isNotBlank() }?.let { return@runCatching it }
        }
        null
    }.getOrNull()

    private fun readText(uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    }.getOrNull()

    private fun readSidecar(file: File): String? = runCatching {
        val base = file.nameWithoutExtension
        val parent = file.parentFile ?: return@runCatching null
        for (ext in SIDECAR_EXTENSIONS) {
            val candidate = File(parent, "$base.$ext")
            if (candidate.exists() && candidate.canRead()) {
                val text = candidate.readText()
                if (text.isNotBlank()) return@runCatching text
            }
        }
        null
    }.getOrNull()

    private fun readEmbedded(file: File): String? = runCatching {
        if (!file.exists() || !file.canRead()) return@runCatching null
        val tag = AudioFileIO.read(file).tag ?: return@runCatching null
        val lyrics = runCatching { tag.getFirst(FieldKey.LYRICS) }.getOrNull()?.trim()
        lyrics?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun resolveFile(sourceUri: String): File? {
        val uri = runCatching { Uri.parse(sourceUri) }.getOrNull() ?: return null
        when (uri.scheme) {
            "file" -> uri.path?.let { return File(it).takeIf(File::exists) }
            "content" -> {
                @Suppress("DEPRECATION")
                val projection = arrayOf(MediaStore.Audio.Media.DATA)
                runCatching {
                    context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            @Suppress("DEPRECATION")
                            val path = cursor.getString(
                                cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA),
                            )
                            if (!path.isNullOrBlank()) return File(path).takeIf(File::exists)
                        }
                    }
                }
            }
            null -> return File(sourceUri).takeIf(File::exists)
        }
        return null
    }

    private companion object {
        val SIDECAR_EXTENSIONS = listOf("lrc", "txt")
    }
}

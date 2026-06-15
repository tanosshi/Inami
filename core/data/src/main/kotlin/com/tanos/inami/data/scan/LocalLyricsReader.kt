package com.tanos.inami.data.scan

import android.content.Context
import android.net.Uri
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

    fun read(sourceUri: String?): String? {
        if (sourceUri.isNullOrBlank()) return null
        val file = runCatching { resolveFile(sourceUri) }.getOrNull() ?: return null
        return readSidecar(file) ?: readEmbedded(file)
    }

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

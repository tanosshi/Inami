package com.tanos.inami.data.internal

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

/** Resolves a song's `content://` / `file://` source URI to a readable [File], or null (e.g. SAF documents). */
internal class AudioSourceFileResolver @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun resolveFile(sourceUri: String): File? {
        val uri = runCatching { Uri.parse(sourceUri) }.getOrNull() ?: return null
        when (uri.scheme) {
            "file" -> uri.path?.let { return File(it).takeIf(File::exists) }
            "content" -> {
                @Suppress("DEPRECATION")
                val projection = arrayOf(MediaStore.Audio.Media.DATA)
                runCatching {
                    context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            @Suppress("DEPRECATION")
                            val path = c.getString(c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA))
                            if (!path.isNullOrBlank()) return File(path).takeIf(File::exists)
                        }
                    }
                }
            }
        }
        return null
    }
}

package com.tanos.inami.data.scan

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import kotlin.math.absoluteValue

internal class SafScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun scan(treeUris: Collection<String>): List<RawScanItem> = withContext(ioDispatcher) {
        treeUris.flatMap { treeUri ->
            val root = runCatching {
                DocumentFile.fromTreeUri(context, Uri.parse(treeUri))
            }.getOrNull() ?: return@flatMap emptyList()
            buildList { walk(root, this) }
        }
    }

    private fun walk(dir: DocumentFile, out: MutableList<RawScanItem>) {
        for (child in dir.listFiles()) {
            when {
                child.isDirectory -> walk(child, out)
                child.isFile && child.isAudio() -> out += child.toRawItem()
            }
        }
    }

    private fun DocumentFile.isAudio(): Boolean {
        val type = type
        if (type != null && type.startsWith("audio/")) return true
        val name = name?.lowercase() ?: return false
        return AUDIO_EXTENSIONS.any { name.endsWith(it) }
    }

    private fun DocumentFile.toRawItem(): RawScanItem {
        val uriString = uri.toString()
        // Stable synthetic id for SAF tracks (no MediaStore row id): hash of the document uri.
        val syntheticId = -(uriString.hashCode().toLong().absoluteValue) - 1
        val displayName = name ?: "Unknown"
        val title = File(displayName).nameWithoutExtension.ifBlank { displayName }
        return RawScanItem(
            id = syntheticId,
            title = title,
            artist = "Unknown Artist",
            album = "Unknown Album",
            durationMs = 0L,
            trackNumber = 0,
            year = 0,
            sourceUri = uriString,
            artworkUri = null,
            dateModifiedSec = lastModified() / 1000L,
            sizeBytes = length(),
        )
    }

    private companion object {
        val AUDIO_EXTENSIONS = listOf(".mp3", ".flac", ".m4a", ".aac", ".ogg", ".opus", ".wav", ".wma")
    }
}

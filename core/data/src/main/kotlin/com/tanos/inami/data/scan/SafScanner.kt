package com.tanos.inami.data.scan

import android.provider.DocumentsContract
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
    suspend fun scan(
        treeUris: Collection<String>,
        ignoredTreeUris: Collection<String> = emptyList(),
    ): List<RawScanItem> = withContext(ioDispatcher) {
        val ignoredFolders = IgnoredFolderMatcher.fromTreeUris(ignoredTreeUris)
        treeUris.flatMap { treeUri ->
            val root = runCatching {
                DocumentFile.fromTreeUri(context, Uri.parse(treeUri))
            }.getOrNull() ?: return@flatMap emptyList()
            if (ignoredFolders.containsDocument(root.uri)) return@flatMap emptyList()
            buildList { walk(root, ignoredFolders, this) }
        }
    }

    /** Folders that can't be read now, such as after a lost permission. Their songs are out of reach, not gone. */
    suspend fun unreadable(treeUris: Collection<String>): Set<String> = withContext(ioDispatcher) {
        treeUris.filterNotTo(HashSet()) { treeUri ->
            runCatching { DocumentFile.fromTreeUri(context, Uri.parse(treeUri))?.canRead() }.getOrNull() == true
        }
    }

    /** Single files inside [treeUri], with the same ids a scan of the whole folder gives them. */
    suspend fun files(
        treeUri: String,
        fileUris: Collection<String>,
        ignoredTreeUris: Collection<String>,
    ): List<RawScanItem> = withContext(ioDispatcher) {
        val ignoredFolders = IgnoredFolderMatcher.fromTreeUris(ignoredTreeUris)
        val tree = Uri.parse(treeUri)
        fileUris.mapNotNull { fileUri ->
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getDocumentId(Uri.parse(fileUri)))
            DocumentFile.fromSingleUri(context, uri)
                ?.takeIf { it.isFile && !ignoredFolders.containsDocument(uri) && isScannableAudioFile(it.name, it.type, it.length()) }
                ?.toRawItem()
        }
    }

    private fun walk(
        dir: DocumentFile,
        ignoredFolders: IgnoredFolderMatcher,
        out: MutableList<RawScanItem>,
    ) {
        for (child in dir.listFiles()) {
            when {
                ignoredFolders.containsDocument(child.uri) -> Unit
                child.isDirectory -> walk(child, ignoredFolders, out)
                child.isFile && isScannableAudioFile(child.name, child.type, child.length()) ->
                    out += child.toRawItem()
            }
        }
    }

    private fun DocumentFile.toRawItem(): RawScanItem {
        val uriString = uri.toString()
        // Stable synthetic id for SAF tracks (no MediaStore row id): hash of the document uri.
        val syntheticId = -(uriString.hashCode().toLong().absoluteValue) - 1
        val displayName = name ?: "Unknown"
        val title = File(displayName).nameWithoutExtension.ifBlank { displayName }
        return RawScanItem(
            id = syntheticId,
            displayName = displayName,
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
}

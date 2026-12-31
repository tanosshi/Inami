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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** [unreadable] holds the start of every address that couldn't be looked at, so songs below it aren't taken for gone. */
internal class SafScan(val items: List<RawScanItem>, val unreadable: Set<String>)

internal class SafScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun scan(
        treeUris: Collection<String>,
        ignoredTreeUris: Collection<String> = emptyList(),
    ): SafScan = withContext(ioDispatcher) {
        val ignoredFolders = IgnoredFolderMatcher.fromTreeUris(ignoredTreeUris)
        val items = ArrayList<RawScanItem>()
        val unreadable = HashSet<String>()
        treeUris.forEach { treeUri -> walk(treeUri, ignoredFolders, items, unreadable) }
        SafScan(items, unreadable)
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

    private suspend fun walk(
        treeUri: String,
        ignoredFolders: IgnoredFolderMatcher,
        items: MutableList<RawScanItem>,
        unreadable: MutableSet<String>,
    ) {
        val tree = Uri.parse(treeUri)
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()
        if (rootId == null) {
            unreadable += "$treeUri/document/"
            return
        }
        if (ignoredFolders.containsDocument(DocumentsContract.buildDocumentUriUsingTree(tree, rootId))) return
        val waiting = ArrayDeque(listOf(rootId))
        while (waiting.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val folderId = waiting.removeLast()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderId)
            val read = runCatching {
                context.contentResolver.query(children, COLUMNS, null, null, null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0) ?: continue)
                        if (ignoredFolders.containsDocument(uri)) continue
                        val name = cursor.getString(1)
                        val type = cursor.getString(2)
                        val size = if (cursor.isNull(3)) 0L else cursor.getLong(3)
                        if (type == DocumentsContract.Document.MIME_TYPE_DIR) {
                            waiting.addLast(cursor.getString(0))
                        } else if (isScannableAudioFile(name, type, size)) {
                            items += rawItem(uri, name, if (cursor.isNull(4)) 0L else cursor.getLong(4), size)
                        }
                    }
                    true
                }
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            if (read != true) {
                unreadable += if (folderId == rootId) {
                    "$treeUri/document/"
                } else {
                    DocumentsContract.buildDocumentUriUsingTree(tree, folderId).toString() + ENCODED_SLASH
                }
            }
        }
    }

    private fun DocumentFile.toRawItem(): RawScanItem = rawItem(uri, name, lastModified(), length())

    private fun rawItem(uri: Uri, name: String?, modifiedMs: Long, sizeBytes: Long): RawScanItem {
        val uriString = uri.toString()
        val displayName = name ?: "Unknown"
        val title = File(displayName).nameWithoutExtension.ifBlank { displayName }
        return RawScanItem(
            id = folderSongId(uriString),
            displayName = displayName,
            title = title,
            artist = "Unknown Artist",
            album = "Unknown Album",
            durationMs = 0L,
            trackNumber = 0,
            year = 0,
            sourceUri = uriString,
            artworkUri = null,
            dateModifiedSec = modifiedMs / 1000L,
            dateAddedSec = modifiedMs / 1000L,
            sizeBytes = sizeBytes,
        )
    }

    private companion object {
        const val ENCODED_SLASH = "%2F"
        val COLUMNS = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
    }
}

/**
 * Songs in picked folders have no number of their own, so it is made from their address and stays the same in every
 * scan. Two addresses can meet on one number; the next [attempt] then gives another.
 */
internal fun folderSongId(uri: String, attempt: Int = 0): Long =
    -((if (attempt == 0) uri else "$uri#$attempt").hashCode().toLong().absoluteValue) - 1

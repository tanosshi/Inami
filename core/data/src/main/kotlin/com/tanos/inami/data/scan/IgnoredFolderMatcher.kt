package com.tanos.inami.data.scan

import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri

internal class IgnoredFolderMatcher private constructor(
    private val folders: List<IgnoredFolder>,
) {
    fun containsDocument(uri: Uri): Boolean {
        val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
            ?: runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
            ?: return false
        val candidate = parseStoragePath(documentId) ?: return false
        val authority = uri.authority.orEmpty()
        return folders.any { folder ->
            folder.authority == authority &&
                volumesMatch(folder.storage.volume, candidate.volume) &&
                isSameOrDescendant(candidate.path, folder.storage.path)
        }
    }

    fun containsMediaStoreItem(
        relativePath: String?,
        volumeName: String?,
        absolutePath: String?,
    ): Boolean {
        val candidatePath = relativePath?.normalizeStoragePath()
        if (candidatePath != null) {
            val candidateVolume = volumeName?.normalizeStorageVolume()
            return folders.any { folder ->
                (candidateVolume == null || volumesMatch(folder.storage.volume, candidateVolume)) &&
                    isSameOrDescendant(candidatePath, folder.storage.path)
            }
        }

        val absoluteDirectory = absolutePath
            ?.substringBeforeLast('/', missingDelimiterValue = "")
            ?.normalizeStoragePath()
            ?: return false
        return folders.any { folder ->
            folder.storage.path.isEmpty() ||
                absoluteDirectory == folder.storage.path ||
                absoluteDirectory.endsWith("/${folder.storage.path}") ||
                absoluteDirectory.contains("/${folder.storage.path}/")
        }
    }

    companion object {
        fun fromTreeUris(treeUris: Collection<String>): IgnoredFolderMatcher =
            IgnoredFolderMatcher(
                treeUris.mapNotNull { treeUri ->
                    val uri = runCatching { treeUri.toUri() }.getOrNull() ?: return@mapNotNull null
                    val documentId = runCatching {
                        DocumentsContract.getTreeDocumentId(uri)
                    }.getOrNull() ?: return@mapNotNull null
                    parseStoragePath(documentId)?.let { storage ->
                        IgnoredFolder(
                            authority = uri.authority.orEmpty(),
                            storage = storage,
                        )
                    }
                },
            )
    }
}

private data class IgnoredFolder(
    val authority: String,
    val storage: StoragePath,
)

internal data class StoragePath(
    val volume: String,
    val path: String,
)

internal fun parseStoragePath(documentId: String): StoragePath? {
    val separator = documentId.indexOf(':')
    if (separator < 0) return null
    return StoragePath(
        volume = documentId.substring(0, separator).normalizeStorageVolume(),
        path = documentId.substring(separator + 1).normalizeStoragePath(),
    )
}

/** One text per file on the phone, whether it is reached through a picked folder or through MediaStore. */
internal fun storageFileKey(documentId: String): String? = parseStoragePath(documentId)?.let { "${it.volume}:${it.path}" }

internal fun isSameOrDescendant(candidatePath: String, folderPath: String): Boolean {
    val candidate = candidatePath.normalizeStoragePath()
    val folder = folderPath.normalizeStoragePath()
    return folder.isEmpty() || candidate == folder || candidate.startsWith("$folder/")
}

private fun volumesMatch(first: String, second: String): Boolean =
    first.normalizeStorageVolume() == second.normalizeStorageVolume()

private fun String.normalizeStorageVolume(): String =
    lowercase().let { volume ->
        when (volume) {
            "external", "external_primary", "primary" -> "primary"
            else -> volume
        }
    }

private fun String.normalizeStoragePath(): String =
    replace('\\', '/')
        .trim()
        .trim('/')
        .replace(Regex("/+"), "/")
        .lowercase()

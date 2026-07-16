package com.tanos.inami.feature.library.model

import com.tanos.inami.model.Song

data class FolderNode(
    val path: String,
    val displayName: String,
    val trackCount: Int,
)

fun List<Song>.toFolderNodes(): List<FolderNode> {
    return groupingBy { it.parentFolderPath() }
        .eachCount()
        .map { (path, count) -> FolderNode(path = path, displayName = path.folderDisplayName(), trackCount = count) }
        .sortedBy { it.displayName.lowercase() }
}

fun List<Song>.songsInFolder(path: String): List<Song> = filter { it.parentFolderPath() == path }

fun Song.parentFolderPath(): String {
    val raw = sourceUri.substringBefore('?').trimEnd('/')
    val decoded = raw
        .removePrefix("file://")
        .removePrefix("content://")
        .trimStart('/')
    val lastSep = decoded.lastIndexOf('/')
    return if (lastSep <= 0) "(root)" else decoded.substring(0, lastSep)
}

private fun String.folderDisplayName(): String {
    if (this == "(root)") return this
    val tail = substringAfterLast('/')
    return tail.ifBlank { this }
}

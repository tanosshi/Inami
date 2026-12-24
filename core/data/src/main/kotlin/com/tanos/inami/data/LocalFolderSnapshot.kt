package com.tanos.inami.data

import com.tanos.inami.database.SongFolderCountRow

/**
 * A library's folders when a song's folder can't be read from its URI (Android, R06): [folderOfSong] maps each
 * song to its folder, as [LocalFolderPaths] builds it. The tree is the same [LocalFolderTree] the desktop uses,
 * so both platforms browse folders alike.
 */
class LocalFolderSnapshot private constructor(
    val tree: LocalFolderTree,
    private val songsByFolder: Map<Long, List<Long>>,
) {
    /** Songs directly inside [folderId]; none for a folder that no longer exists. */
    fun songIds(folderId: Long): List<Long> = songsByFolder[folderId].orEmpty()

    /** Songs in any of [folderIds] and in the folders inside them. */
    fun songIdsUnder(folderIds: Set<Long>): Set<Long> = songsByFolder
        .filterKeys { id -> generateSequence(id) { tree.folder(it)?.parentId }.any { it in folderIds } }
        .values.flatMapTo(HashSet()) { it }

    /** How many of [songs] each of [folderIds] holds, the folders inside them included. */
    fun countsUnder(folderIds: Set<Long>, songs: Set<Long>): Map<Long, Int> {
        val counts = HashMap<Long, Int>()
        songsByFolder.forEach { (id, inside) ->
            val owner = generateSequence(id) { tree.folder(it)?.parentId }.firstOrNull { it in folderIds } ?: return@forEach
            counts.merge(owner, inside.count { it in songs }, Int::plus)
        }
        return counts
    }

    companion object {
        fun build(folderOfSong: Map<Long, String>): LocalFolderSnapshot {
            val counts = folderOfSong.values.groupingBy { it }.eachCount().map { (uri, count) -> SongFolderCountRow(uri, count) }
            val songs = folderOfSong.entries.groupBy({ LocalFolderTree.idOf(it.value) }, { it.key })
                .mapValues { (_, ids) -> ids.sorted() }
            return LocalFolderSnapshot(LocalFolderTree.build(counts), songs)
        }
    }
}

/**
 * Folder keys for songs whose URI doesn't hold a path. Every key ends with "/" and names the storage volume
 * first, so the same folder name on two volumes stays two folders. "%" is escaped because folder names are
 * decoded when shown.
 */
object LocalFolderPaths {
    /** A SAF document ID such as `primary:Music/Air/01.mp3` gives `primary/Music/Air/`. */
    fun fromSafDocument(documentId: String?): String? {
        val volume = documentId?.substringBefore(':', "")?.takeIf(String::isNotBlank) ?: return null
        val folder = documentId.substringAfter(':').trim('/').substringBeforeLast('/', "")
        return key(listOf(volume) + folder.split('/'))
    }

    /** MediaStore's volume and relative path (Android 10 and later), such as `external_primary` and `Music/Air/`. */
    fun fromRelativePath(volume: String?, relativePath: String?): String? {
        val name = volume?.takeIf(String::isNotBlank) ?: return null
        return key(listOf(name) + relativePath.orEmpty().split('/'))
    }

    /** MediaStore's file path (before Android 10), such as `/storage/emulated/0/Music/Air/01.mp3`. */
    fun fromFilePath(path: String?): String? {
        if (path == null || !path.startsWith('/')) return null
        return key(path.substringBeforeLast('/').split('/'), leadingSlash = true)
    }

    /** Performance lab songs: `inami-fake://library/<artist>/<album>/<file>` sits under a "Perf lab" root. */
    fun fromFakeLibrary(pathSegments: List<String>): String? =
        key(listOf("Perf lab") + pathSegments.dropLast(1))

    private fun key(segments: List<String>, leadingSlash: Boolean = false): String? {
        val clean = segments.filter { it.isNotEmpty() && it != "." && it != ".." }
        if (clean.isEmpty()) return null
        return clean.joinToString("/", prefix = if (leadingSlash) "/" else "", postfix = "/") { it.replace("%", "%25") }
    }
}

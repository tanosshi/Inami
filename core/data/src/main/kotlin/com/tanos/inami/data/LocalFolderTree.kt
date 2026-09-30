package com.tanos.inami.data

import com.tanos.inami.database.SongFolderCountRow
import com.tanos.inami.model.LibraryFolder

/**
 * Folders of a local library, built from each song's folder URI. The shared start of every path (such as
 * `C:/Users/me/`) is skipped, so the browser opens at the folders that actually hold music. IDs are stable
 * hashes of the folder URI, so they survive rescans.
 */
class LocalFolderTree private constructor(
    private val byId: Map<Long, LibraryFolder>,
    private val uris: Map<Long, String>,
) {
    fun uri(id: Long): String? = uris[id]

    fun folder(id: Long): LibraryFolder? = byId[id]

    fun children(parentId: Long?): List<LibraryFolder> =
        byId.values.filter { it.parentId == parentId }.sortedWith(compareBy({ it.name?.lowercase() }, { it.id }))

    private class Node(val uri: String, val name: String, val parent: Node?) {
        val children = linkedMapOf<String, Node>()
        var songCount = 0
    }

    companion object {
        fun build(rows: List<SongFolderCountRow>): LocalFolderTree {
            val root = Node("", "", null)
            for (row in rows) {
                val uri = row.folderUri
                if (!uri.endsWith('/')) continue
                var start = uri.indexOf("://").let { if (it < 0) 0 else it + 3 }
                while (start < uri.length && uri[start] == '/') start++
                val segments = uri.substring(start).split('/').filter(String::isNotEmpty)
                if (segments.isEmpty()) continue
                var node = root
                var prefix = uri.substring(0, start)
                for (segment in segments) {
                    prefix += "$segment/"
                    node = node.children.getOrPut(segment) { Node(prefix, decode(segment), node) }
                }
                node.songCount += row.songCount
            }
            // Skip the chain of folders that only lead to the music, like drive and user folders.
            val tops = root.children.values.map { top ->
                var node = top
                while (node.children.size == 1 && node.songCount == 0) node = node.children.values.single()
                node
            }
            val byId = linkedMapOf<Long, LibraryFolder>()
            val uris = hashMapOf<Long, String>()
            fun add(node: Node, parentId: Long?) {
                val id = idOf(node.uri)
                byId[id] = LibraryFolder(id, node.name, parentId, node.songCount, node.children.size)
                uris[id] = node.uri
                node.children.values.forEach { add(it, id) }
            }
            tops.forEach { add(it, null) }
            return LocalFolderTree(byId, uris)
        }

        /** Stable positive ID for a folder URI (64-bit FNV-1a). */
        fun idOf(folderUri: String): Long {
            var hash = -0x340d631b7bdddcdbL
            for (byte in folderUri.encodeToByteArray()) {
                hash = hash xor (byte.toLong() and 0xff)
                hash *= 0x100000001b3L
            }
            return (hash and Long.MAX_VALUE).takeIf { it != 0L } ?: 1L
        }

        /** Percent-decodes a URI segment for display; malformed escapes are shown as written. */
        internal fun decode(segment: String): String {
            if ('%' !in segment) return segment
            val bytes = ArrayList<Byte>(segment.length)
            var i = 0
            while (i < segment.length) {
                val c = segment[i]
                val hex = if (c == '%' && i + 2 < segment.length)
                    segment.substring(i + 1, i + 3).toIntOrNull(16) else null
                if (hex != null) {
                    bytes += hex.toByte()
                    i += 3
                } else {
                    c.toString().encodeToByteArray().forEach { bytes += it }
                    i++
                }
            }
            return bytes.toByteArray().decodeToString()
        }
    }
}

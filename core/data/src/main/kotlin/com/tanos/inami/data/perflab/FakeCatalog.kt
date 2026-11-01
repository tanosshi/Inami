package com.tanos.inami.data.perflab

import java.io.File

/**
 * Ids of the catalog rows a generation created (pre-existing artists, albums and genres are never listed), so removal
 * only deletes those, and only once nothing real points at them. Playlists keep their name too: a deleted fake
 * playlist's id can be reused by one the user creates later. Blocking file IO; call from the IO dispatcher.
 */
internal class FakeCatalog(private val file: File) {
    enum class Kind(val key: String) { ARTISTS("artists"), ALBUMS("albums"), GENRES("genres") }

    private val lock = Any()
    private var ids: MutableMap<Kind, MutableSet<Long>>? = null
    private val playlists = LinkedHashMap<Long, String>()

    fun ids(kind: Kind): List<Long> = synchronized(lock) { loaded()[kind].orEmpty().toList() }

    fun playlists(): Map<Long, String> = synchronized(lock) {
        loaded()
        LinkedHashMap(playlists)
    }

    fun add(kind: Kind, created: Collection<Long>) {
        if (created.isEmpty()) return
        synchronized(lock) {
            loaded().getOrPut(kind, ::LinkedHashSet).addAll(created)
            persist()
        }
    }

    fun addPlaylist(id: Long, name: String) = synchronized(lock) {
        loaded()
        playlists[id] = name
        persist()
    }

    fun removePlaylists(removed: Collection<Long>) = synchronized(lock) {
        loaded()
        if (playlists.keys.removeAll(removed.toSet())) persist()
    }

    fun clear() = synchronized(lock) {
        ids = mutableMapOf()
        playlists.clear()
        file.delete()
    }

    private fun loaded(): MutableMap<Kind, MutableSet<Long>> {
        ids?.let { return it }
        val map = mutableMapOf<Kind, MutableSet<Long>>()
        if (file.isFile) {
            file.forEachLine { line ->
                val parts = line.split('\t')
                if (parts.size >= 3 && parts[0] == PLAYLIST) {
                    parts[1].toLongOrNull()?.let { playlists[it] = parts.subList(2, parts.size).joinToString("\t") }
                    return@forEachLine
                }
                val kind = Kind.entries.firstOrNull { it.key == parts.getOrNull(0) } ?: return@forEachLine
                parts.getOrNull(1)?.split(',')?.mapNotNullTo(map.getOrPut(kind, ::LinkedHashSet)) { it.toLongOrNull() }
            }
        }
        ids = map
        return map
    }

    private fun persist() {
        val map = ids ?: return
        file.parentFile?.mkdirs()
        val text = buildString {
            map.forEach { (kind, values) -> if (values.isNotEmpty()) append(kind.key).append('\t').append(values.joinToString(",")).append('\n') }
            playlists.forEach { (id, name) -> append(PLAYLIST).append('\t').append(id).append('\t').append(name).append('\n') }
        }
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(text)
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
    }

    private companion object {
        const val PLAYLIST = "playlist"
    }
}

package com.tanos.inami.data.internal

import com.tanos.inami.data.BackupSongRef
import com.tanos.inami.database.SongEntity
import kotlin.math.abs

/**
 * Finds the library song a backup path points to. A file name alone is only trusted when it is unique and
 * not a bare MediaStore id: `content://…/media/1234` ids differ between devices, and many albums share
 * names like `01 - Intro.flac`. Backups that carry [BackupSongRef]s match by name or tags plus duration.
 */
internal class BackupSongMatcher(library: List<SongEntity>, refs: Collection<BackupSongRef> = emptyList()) {
    private val byUri = library.associateBy { it.mediaUri }
    private val byName = library.groupBy { it.displayName.lowercase() }
    private val byTags = library.groupBy { tagKey(it.title, it.artist) }
    private val refsByPath = refs.associateBy { it.path }
    private val resolved = HashMap<String, Long?>()

    fun resolve(path: String): Long? = resolved.getOrPut(path) { find(path)?.id }

    private fun find(path: String): SongEntity? {
        val ref = refsByPath[path]
        byUri[path]?.takeIf { ref == null || !path.startsWith(PHONE_FILES) || it.isLike(ref) }?.let { return it }
        if (ref == null) return legacyMatch(path)
        ref.displayName?.let { name -> byName[name.lowercase()]?.closest(ref)?.let { return it } }
        if (!ref.title.isNullOrBlank()) byTags[tagKey(ref.title, ref.artist.orEmpty())]?.closest(ref)?.let { return it }
        return null
    }

    /** Another phone can have given the same `content://media` address to another song. */
    private fun SongEntity.isLike(ref: BackupSongRef): Boolean {
        val duration = ref.durationMs?.takeIf { it > 0 }
        if (duration != null && durationMs > 0 && abs(durationMs - duration) > DURATION_TOLERANCE_MS) return false
        return displayName.equals(ref.displayName, ignoreCase = true) ||
            !ref.title.isNullOrBlank() && tagKey(title, artist) == tagKey(ref.title, ref.artist.orEmpty())
    }

    private fun legacyMatch(path: String): SongEntity? {
        val tail = path.fileTail()
        if (tail.isEmpty() || tail.all(Char::isDigit)) return null
        return byName[tail]?.singleOrNull()
    }

    private fun List<SongEntity>.closest(ref: BackupSongRef): SongEntity? {
        val duration = ref.durationMs?.takeIf { it > 0 } ?: return singleOrNull()
        return filter { abs(it.durationMs - duration) <= DURATION_TOLERANCE_MS }
            .minByOrNull { abs(it.durationMs - duration) }
    }

    companion object {
        private const val PHONE_FILES = "content://media/"
        private const val DURATION_TOLERANCE_MS = 2_000L

        fun refOf(song: SongEntity) = BackupSongRef(
            path = song.mediaUri,
            displayName = song.displayName,
            title = song.title,
            artist = song.artist,
            durationMs = song.durationMs,
        )

        private fun tagKey(title: String, artist: String) = "${title.trim().lowercase()}\u0000${artist.trim().lowercase()}"

        private fun String.fileTail(): String = substringAfterLast('/').substringBefore('?').lowercase()
    }
}

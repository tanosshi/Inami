package com.tanos.inami.data.internal

import com.tanos.inami.database.SongSignalRow

internal object SoundPlaylistPicker {
    class Song(
        val signals: SongSignalRow,
        val energy: Double,
        val artistKey: String?,
        val genres: List<String> = emptyList(),
        val year: Int? = null,
    ) {
        /** Null when no steady beat was heard. */
        val tempo: Double? get() = signals.bpm.takeIf { signals.confidence >= TEMPO_TRUST && it >= MIN_BPM }
    }

    class Pick(val key: String, val name: String, val songIds: List<Long>)

    /**
     * Up to [limit] playlists. The [existing] ones come first, so new styles never push out a playlist the user
     * already has, and [blocked] ones, which the user deleted, take no place.
     */
    fun pick(songs: List<Song>, limit: Int, existing: Set<String> = emptySet(), blocked: Set<String> = emptySet()): List<Pick> {
        if (songs.size < MIN_SONGS || limit <= 0) return emptyList()
        val uses = HashMap<Long, Int>()
        val picks = ArrayList<Pick>(limit)
        val styles = SoundPlaylistStyles.forLibrary(songs).filter { it.key !in blocked }.sortedBy { it.key !in existing }
        for (style in styles) {
            if (picks.size == limit) break
            val ranked = style.candidates().filter { (uses[it.signals.songId] ?: 0) < MAX_LISTS_PER_SONG }
            val chosen = spreadByArtist(ranked, Song::artistKey, MAX_PER_ARTIST, MAX_SONGS).map { it.signals.songId }
            if (chosen.size < MIN_SONGS) continue
            if (style.key !in existing && picks.any { it.isMuchLike(chosen) }) continue
            chosen.forEach { uses.merge(it, 1, Int::plus) }
            picks += Pick(style.key, style.name, chosen)
        }
        return picks
    }

    private fun Pick.isMuchLike(other: List<Long>): Boolean {
        val mine = songIds.toHashSet()
        return other.count { it in mine } > minOf(songIds.size, other.size) * MAX_SHARED
    }

    const val MIN_SONGS = 15
    const val MAX_SONGS = 50
    private const val MAX_PER_ARTIST = 3
    private const val MAX_LISTS_PER_SONG = 3
    private const val MAX_SHARED = 0.5
    private const val TEMPO_TRUST = 0.3
    private const val MIN_BPM = 50.0
}

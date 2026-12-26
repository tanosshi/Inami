package com.tanos.inami.data.servers

import com.tanos.inami.data.scan.duplicateArtistKey
import com.tanos.inami.data.scan.duplicateTitleKey
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.DuplicateRules
import kotlin.math.abs

/** Finds a song among [songs] by title, artist and length, the way duplicates are recognised. */
internal class SongMatcher(songs: Iterable<SongEntity>) {
    private val byKey: Map<String, List<SongEntity>> = songs.groupBy { key(it.title, it.artist) }

    /** Servers split artists differently: "M|O|O|N" comes back as "M, O, O, N". */
    private val byLetters: Map<String, List<SongEntity>> = songs.groupBy { lettersKey(it.title, it.artist) }

    fun find(title: String, artist: String, durationMs: Long): SongEntity? =
        byKey[key(title, artist)]?.firstOfLength(durationMs) ?: byLetters[lettersKey(title, artist)]?.firstOfLength(durationMs)

    private fun List<SongEntity>.firstOfLength(durationMs: Long) = firstOrNull { song ->
        durationMs <= 0L || song.durationMs <= 0L || abs(song.durationMs - durationMs) <= TOLERANCE_MS
    }

    private fun lettersKey(title: String, artist: String) =
        "${duplicateTitleKey(title, similar = true)}|${artist.filter(Char::isLetterOrDigit).lowercase()}"

    private fun key(title: String, artist: String) = "${duplicateTitleKey(title, similar = true)}|${duplicateArtistKey(artist)}"

    private companion object {
        val TOLERANCE_MS = DuplicateRules().durationToleranceMs.toLong()
    }
}

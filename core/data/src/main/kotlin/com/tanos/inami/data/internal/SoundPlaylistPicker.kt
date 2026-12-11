package com.tanos.inami.data.internal

import com.tanos.inami.database.SongSignalRow

internal enum class SoundPlaylistKind(val playlistName: String) {
    FULL_ENERGY("Full energy"),
    CALM("Calm"),
    UPBEAT("Upbeat"),
    LATE_NIGHT("Late night"),
    SLOW_TEMPO("Slow tempo"),
    BRIGHT("Bright and airy"),
}

internal object SoundPlaylistPicker {
    class Song(val signals: SongSignalRow, val energy: Double, val artistKey: String?)

    class Pick(val kind: SoundPlaylistKind, val songIds: List<Long>)

    fun pick(songs: List<Song>, limit: Int): List<Pick> {
        if (songs.size < MIN_SONGS || limit <= 0) return emptyList()
        val brightnessRank = percentileRanks(songs) { it.signals.brightness }
        val uses = HashMap<Long, Int>()
        val picks = ArrayList<Pick>(limit)
        for (kind in SoundPlaylistKind.entries) {
            if (picks.size == limit) break
            val ranked = candidates(kind, songs, brightnessRank).filter { (uses[it.signals.songId] ?: 0) < MAX_LISTS_PER_SONG }
            val chosen = spreadByArtist(ranked, Song::artistKey, MAX_PER_ARTIST, MAX_SONGS)
            if (chosen.size < MIN_SONGS) continue
            chosen.forEach { uses.merge(it.signals.songId, 1, Int::plus) }
            picks += Pick(kind, chosen.map { it.signals.songId })
        }
        return picks
    }

    private fun candidates(kind: SoundPlaylistKind, songs: List<Song>, brightness: Map<Long, Double>): List<Song> {
        fun Song.bright() = brightness[signals.songId]
        fun Song.tempo() = signals.bpm.takeIf { signals.confidence >= TEMPO_TRUST && it >= MIN_BPM }
        return when (kind) {
            SoundPlaylistKind.FULL_ENERGY -> songs.filter { it.energy >= HIGH_ENERGY }.sortedByDescending { it.energy }
            SoundPlaylistKind.CALM -> songs.filter { it.energy <= LOW_ENERGY }.sortedBy { it.energy }
            SoundPlaylistKind.UPBEAT -> songs
                .filter { song -> song.energy >= MID_ENERGY && song.tempo()?.let { it in UPBEAT_BPM } == true }
                .sortedByDescending { it.energy }
            SoundPlaylistKind.LATE_NIGHT -> songs
                .filter { song -> song.energy in LATE_NIGHT_ENERGY && (song.bright() ?: 1.0) <= DARK_RANK }
                .sortedBy { it.bright() }
            SoundPlaylistKind.SLOW_TEMPO -> songs
                .filter { song -> song.tempo()?.let { it <= SLOW_BPM } == true && song.energy <= MID_ENERGY + 10 }
                .sortedBy { it.tempo() }
            SoundPlaylistKind.BRIGHT -> songs
                .filter { song -> song.energy in BRIGHT_ENERGY && (song.bright() ?: 0.0) >= BRIGHT_RANK }
                .sortedByDescending { it.bright() }
        }
    }

    private fun percentileRanks(songs: List<Song>, select: (Song) -> Double?): Map<Long, Double> {
        val measured = songs.mapNotNull { song -> select(song)?.let { song.signals.songId to it } }.sortedBy { it.second }
        if (measured.size < 2) return emptyMap()
        val last = (measured.size - 1).toDouble()
        return measured.withIndex().associate { (index, entry) -> entry.first to index / last }
    }

    private const val MIN_SONGS = 15
    private const val MAX_SONGS = 50
    private const val MAX_PER_ARTIST = 3
    private const val MAX_LISTS_PER_SONG = 2
    private const val TEMPO_TRUST = 0.3
    private const val MIN_BPM = 50.0
    private const val HIGH_ENERGY = 75.0
    private const val LOW_ENERGY = 25.0
    private const val MID_ENERGY = 45.0
    private const val SLOW_BPM = 92.0
    private val UPBEAT_BPM = 115.0..175.0
    private val LATE_NIGHT_ENERGY = 10.0..55.0
    private val BRIGHT_ENERGY = 30.0..80.0
    private const val DARK_RANK = 0.35
    private const val BRIGHT_RANK = 0.7
}

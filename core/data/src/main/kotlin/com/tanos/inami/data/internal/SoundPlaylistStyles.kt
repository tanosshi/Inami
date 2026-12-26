package com.tanos.inami.data.internal

import com.tanos.inami.data.internal.SoundPlaylistPicker.Song
import com.tanos.inami.model.GenreRules

/** One playlist that can be cut from the library. [key] is stored, so it must never change for a style. */
internal class SoundPlaylistStyle(val key: String, val name: String, val candidates: () -> List<Song>)

/** Where each song stands among the library's own songs, 0 to 1, for the measures that have no absolute scale. */
private class SoundRanks(songs: List<Song>) {
    private val brightness = percentiles(songs) { it.signals.brightness }
    private val impact = percentiles(songs) { it.signals.impact }
    private val density = percentiles(songs) { it.signals.density }

    fun bright(song: Song) = brightness[song.signals.songId]
    fun impact(song: Song) = impact[song.signals.songId]
    fun dense(song: Song) = density[song.signals.songId]

    private fun percentiles(songs: List<Song>, select: (Song) -> Double?): Map<Long, Double> {
        val measured = songs.mapNotNull { song -> select(song)?.let { song.signals.songId to it } }.sortedBy { it.second }
        if (measured.size < 2) return emptyMap()
        val last = (measured.size - 1).toDouble()
        return measured.withIndex().associate { (index, entry) -> entry.first to index / last }
    }
}

internal object SoundPlaylistStyles {
    /** Every style this library could fill, sound, genre and decade taking turns so a short limit is still varied. */
    fun forLibrary(songs: List<Song>): List<SoundPlaylistStyle> {
        val families = listOf(soundStyles(songs), genreStyles(songs), decadeStyles(songs))
        return (0 until families.maxOf { it.size }).flatMap { turn -> families.mapNotNull { it.getOrNull(turn) } }
    }

    private fun soundStyles(songs: List<Song>): List<SoundPlaylistStyle> {
        val ranks = SoundRanks(songs)
        fun style(key: String, name: String, candidates: () -> List<Song>) = SoundPlaylistStyle(key, name, candidates)
        fun bright(song: Song, range: ClosedRange<Double>) = ranks.bright(song)?.let { it in range } == true
        fun impact(song: Song, range: ClosedRange<Double>) = ranks.impact(song)?.let { it in range } == true
        fun dense(song: Song, range: ClosedRange<Double>) = ranks.dense(song)?.let { it in range } == true
        fun tempo(song: Song, range: ClosedRange<Double>) = song.tempo?.let { it in range } == true
        return listOf(
            style("FULL_ENERGY", "Full energy") { songs.filter { it.energy >= 75 }.sortedByDescending { it.energy } },
            style("CALM", "Calm") { songs.filter { it.energy <= 25 }.sortedBy { it.energy } },
            style("UPBEAT", "Upbeat") {
                songs.filter { it.energy >= 45 && tempo(it, 115.0..175.0) }.sortedByDescending { it.energy }
            },
            style("LATE_NIGHT", "Late night") {
                songs.filter { it.energy in 10.0..55.0 && bright(it, 0.0..0.35) }.sortedBy(ranks::bright)
            },
            style("SLOW_TEMPO", "Slow tempo") {
                songs.filter { it.energy <= 55 && tempo(it, 0.0..92.0) }.sortedBy { it.tempo }
            },
            style("BRIGHT", "Bright and airy") {
                songs.filter { it.energy in 30.0..80.0 && bright(it, 0.7..1.0) }.sortedByDescending(ranks::bright)
            },
            style("DARK_DRIVE", "Dark and driving") {
                songs.filter { it.energy >= 60 && bright(it, 0.0..0.35) }.sortedBy(ranks::bright)
            },
            style("EASY_FOCUS", "Easy focus") {
                songs.filter { it.energy in 20.0..55.0 && impact(it, 0.0..0.45) }.sortedBy(ranks::impact)
            },
            style("DANCE_FLOOR", "Dance floor") {
                songs.filter { it.energy >= 60 && tempo(it, 118.0..132.0) && impact(it, 0.5..1.0) }
                    .sortedByDescending { it.signals.confidence }
            },
            style("STRIPPED_BACK", "Stripped back") {
                songs.filter { dense(it, 0.0..0.2) }.sortedBy(ranks::dense)
            },
            style("HARD_HITTING", "Hard hitting") {
                songs.filter { it.energy >= 55 && impact(it, 0.8..1.0) }.sortedByDescending(ranks::impact)
            },
            style("STEADY_GROOVE", "Steady groove") {
                songs.filter { it.energy in 35.0..75.0 && tempo(it, 84.0..104.0) }.sortedByDescending { it.signals.confidence }
            },
            style("WALL_OF_SOUND", "Wall of sound") {
                songs.filter { dense(it, 0.85..1.0) }.sortedByDescending(ranks::dense)
            },
            style("WALKING_PACE", "Walking pace") {
                songs.filter { it.energy in 30.0..65.0 && tempo(it, 104.0..118.0) }.sortedByDescending { it.signals.confidence }
            },
            style("FAST_LANE", "Fast lane") {
                songs.filter { it.energy >= 50 && tempo(it, 145.0..Double.MAX_VALUE) }.sortedByDescending { it.tempo }
            },
            style("QUIET_PULSE", "Quiet pulse") {
                songs.filter { it.energy <= 40 && tempo(it, 110.0..Double.MAX_VALUE) }.sortedBy { it.energy }
            },
            style("MIDDLE_GROUND", "Middle ground") {
                songs.filter { it.energy in 40.0..60.0 }.sortedBy { kotlin.math.abs(it.energy - 50) }
            },
        )
    }

    private fun genreStyles(songs: List<Song>): List<SoundPlaylistStyle> {
        val names = HashMap<String, HashMap<String, Int>>()
        val byGenre = HashMap<String, MutableList<Song>>()
        songs.forEach { song ->
            song.genres.distinctBy(GenreRules::key).forEach { genre ->
                val key = GenreRules.key(genre)
                byGenre.getOrPut(key) { ArrayList() } += song
                names.getOrPut(key) { HashMap() }.merge(genre, 1, Int::plus)
            }
        }
        val groups = byGenre.entries
            .filter { it.value.size >= SoundPlaylistPicker.MIN_SONGS }
            .sortedWith(compareByDescending<Map.Entry<String, List<Song>>> { it.value.size }.thenBy { it.key })
            .take(MAX_GENRES)
            .map { (key, members) -> Triple(key, names.getValue(key).maxBy { it.value }.key, members) }
        return moodsOf("GENRE", groups)
    }

    private fun decadeStyles(songs: List<Song>): List<SoundPlaylistStyle> {
        val groups = songs.filter { it.year in YEARS }
            .groupBy { checkNotNull(it.year) / 10 * 10 }
            .filterValues { it.size >= SoundPlaylistPicker.MIN_SONGS }
            .entries.sortedByDescending { it.value.size }
            .map { (decade, members) ->
                Triple("$decade", if (decade in 1900..1999) "${decade % 100}s" else "${decade}s", members)
            }
        return moodsOf("DECADE", groups)
    }

    /** One mood across every group before the next mood, flipping per group so neighbours differ. */
    private fun moodsOf(family: String, groups: List<Triple<String, String, List<Song>>>): List<SoundPlaylistStyle> =
        Mood.entries.indices.flatMap { round ->
            groups.mapIndexed { index, (key, name, members) ->
                val mood = Mood.entries[(round + index) % Mood.entries.size]
                SoundPlaylistStyle("${family}_${mood.name}_$key", "${mood.label} $name") { mood.pick(members) }
            }
        }

    private enum class Mood(val label: String, val pick: (List<Song>) -> List<Song>) {
        LIVELY("High-energy", { songs -> songs.filter { it.energy >= 60 }.sortedByDescending { it.energy } }),
        CALM("Calm", { songs -> songs.filter { it.energy <= 40 }.sortedBy { it.energy } }),
        SLOW("Slow", { songs -> songs.filter { song -> song.tempo?.let { it <= 92 } == true }.sortedBy { it.tempo } }),
    }

    private const val MAX_GENRES = 12
    private val YEARS = 1900..2099
}

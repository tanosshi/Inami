package com.tanos.inami.data

import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

/** What Home's optional sections show about this phone's library and its listening history. */
interface HomeHighlightsRepository {
    /** Emits whenever a play is recorded. */
    fun observeHistoryChanges(): Flow<Long>

    /** The seven days that end with [today]. */
    suspend fun week(today: LocalDate, zone: ZoneId): ListeningWeek

    /** Songs that were never played, the newest [preview] of them by id. */
    fun observeUnheard(preview: Int): Flow<UnheardSongs>

    suspend fun unheardSongIds(limit: Int): List<Long>

    /** Every library song with a steady, measured beat. */
    fun observePaceLibrary(): Flow<PaceLibrary>

    /** Songs about to reach a round number of plays, the most impressive one first. */
    suspend fun nearMilestones(limit: Int): List<SongMilestone>

    /**
     * One lyric line for the whole day, from a song that is on heavy rotation right now. Songs that were already loved
     * earlier in the year don't count. Null when nothing qualifies or none of those songs has lyrics.
     */
    suspend fun lineFor(today: LocalDate, zone: ZoneId): TodayLine?
}

data class ListeningWeek(val days: List<ListeningDay>, val previousMs: Long) {
    val listenedMs: Long get() = days.sumOf(ListeningDay::listenedMs)
}

/** [songIds] in the order they were first heard; streamed songs count towards the time but have no id here. */
data class ListeningDay(val date: LocalDate, val listenedMs: Long, val songIds: List<Long>)

data class UnheardSongs(val count: Int, val newestIds: List<Long>)

data class SongMilestone(val songId: Long, val plays: Int, val target: Int) {
    val remaining: Int get() = target - plays
}

/** [startMs] is null when the lyrics have no times, so the song can only play from its start. */
data class TodayLine(val songId: Long, val text: String, val startMs: Long?)

/** Songs by tempo, sorted once so counting them while a dial moves costs nothing. */
class PaceLibrary(tempos: List<Pair<Long, Double>>) {
    private val sorted = tempos.sortedBy { it.second }
    private val bpms = DoubleArray(sorted.size) { sorted[it].second }

    val size: Int get() = bpms.size

    fun count(bpm: Int): Int = ranges(bpm).sumOf { it.last - it.first + 1 }

    /** Songs that can be walked or run to at [bpm]: the same beat, or one step on every other or every half beat. */
    fun songIds(bpm: Int): List<Long> = ranges(bpm).flatMap { range -> range.map { sorted[it].first } }

    private fun ranges(bpm: Int): List<IntRange> = STEPS.map { step ->
        val beat = bpm * step
        firstAtLeast(beat * (1 - TOLERANCE)) until firstAtLeast(beat * (1 + TOLERANCE))
    }.filterNot(IntRange::isEmpty)

    private fun firstAtLeast(value: Double): Int = bpms.binarySearch(value).let { found ->
        if (found < 0) return@let -found - 1
        var first = found
        while (first > 0 && bpms[first - 1] == value) first--
        first
    }

    private companion object {
        val STEPS = doubleArrayOf(1.0, 0.5, 2.0).toList()
        const val TOLERANCE = 0.03
    }
}

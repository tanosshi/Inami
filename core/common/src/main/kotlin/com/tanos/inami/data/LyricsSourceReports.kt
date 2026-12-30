package com.tanos.inami.data

import com.tanos.inami.model.LyricsSourceReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Reports of the last few songs, so preloading the next song leaves the one of the playing song alone. */
class LyricsSourceReports {
    private val reports = MutableStateFlow<Map<Long, LyricsSourceReport>>(emptyMap())

    fun observe(songId: Long): Flow<LyricsSourceReport?> = reports.map { it[songId] }.distinctUntilChanged()

    /** What an earlier search found stays readable until this one has something new. */
    fun started(songId: Long) = put(songId) { it?.copy(searching = true) ?: LyricsSourceReport(emptyList(), chosen = null, searching = true) }

    fun publish(songId: Long, report: LyricsSourceReport) = put(songId) { report }

    /** Ends a search that stopped before it could publish a result. */
    fun finished(songId: Long) = put(songId) { (it ?: LyricsSourceReport(emptyList(), chosen = null)).copy(searching = false) }

    private fun put(songId: Long, change: (LyricsSourceReport?) -> LyricsSourceReport) = reports.update { current ->
        val changed = change(current[songId])
        ((current - songId) + (songId to changed)).entries.toList().takeLast(KEPT).associate { it.key to it.value }
    }

    private companion object {
        const val KEPT = 12
    }
}

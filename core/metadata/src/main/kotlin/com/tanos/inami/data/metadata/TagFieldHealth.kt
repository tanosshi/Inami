package com.tanos.inami.data.metadata

import com.tanos.inami.data.SourceHealthGate
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.SourceOutcome

/**
 * Source health for tag lookups, kept per field instead of per provider. One provider often feeds several fields
 * (iTunes identifies the song and also carries a genre and a date), so a provider that keeps failing at one field is
 * only left out of that field. Slowed sources still run, because tag lookups are sequential and there is nothing to
 * start them behind; only an "off" field skips the source.
 */
internal class TagFieldHealth(private val gate: SourceHealthGate) {

    data class Run(val ran: Boolean, val useful: Boolean, val conclusive: Boolean = true)

    fun runs(area: String, source: String): Boolean = gate.status(area, source) != SourceHealthStatus.OFF

    fun report(area: String, vararg runs: Pair<String, Run>) {
        val outcomes = outcomesOf(runs.toList())
        if (outcomes.isNotEmpty()) gate.reportRace(area, outcomes)
    }

    companion object {
        const val IDENTITY = "tags.identity"
        const val GENRES = "tags.genres"
        const val DATES = "tags.dates"

        const val ITUNES = "iTunes"
        const val MUSICBRAINZ = "MusicBrainz"
        const val LAST_FM = "Last.fm"
        const val DISCOGS = "Discogs"

        /** A source that didn't run says nothing; a miss on a dropped or timed-out call counts as a failure. */
        fun outcomesOf(runs: List<Pair<String, Run>>): Map<String, SourceOutcome> = runs
            .filter { (_, run) -> run.ran }
            .associate { (source, run) ->
                source to when {
                    run.useful -> SourceOutcome.USEFUL
                    !run.conclusive -> SourceOutcome.FAILED
                    else -> SourceOutcome.EMPTY
                }
            }
    }
}

package com.tanos.inami.data

import com.tanos.inami.model.AdaptiveState
import com.tanos.inami.model.AdaptiveSuggestionKind
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.WeeklyHabit
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.SourceOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Online sources that race each other report here, and ask whether they should run, wait or sit out. */
interface SourceHealthGate {
    /** Hot path: an in-memory lookup. */
    fun status(area: String, source: String): SourceHealthStatus

    /**
     * Outcomes of one lookup across every source that ran. Empty answers only count against a source when
     * another one in the same lookup was useful, so a song nobody knows never punishes anyone.
     */
    fun reportRace(area: String, outcomes: Map<String, SourceOutcome>)

    object None : SourceHealthGate {
        override fun status(area: String, source: String) = SourceHealthStatus.HEALTHY
        override fun reportRace(area: String, outcomes: Map<String, SourceOutcome>) = Unit
    }
}

/**
 * Tunes Inami around how this user uses it, from local telemetry and source health. Silent, low-risk
 * changes apply on their own and are logged with an undo; changes to how the app behaves are offered first.
 */
interface AdaptiveRepository : SourceHealthGate {
    val state: StateFlow<AdaptiveState>

    /** Re-reads behaviour when the last look is stale; cheap to call often. */
    fun refreshSoon()

    suspend fun setEnabled(enabled: Boolean)

    suspend fun revert(changeId: String)

    /** Puts an off or slowed source back in the race; [keepOn] stops Inami from slowing it again. */
    suspend fun restoreSource(key: String, keepOn: Boolean)

    suspend fun applySuggestion(kind: AdaptiveSuggestionKind)

    suspend fun declineSuggestion(kind: AdaptiveSuggestionKind)

    fun markSeen()

    /** The weekly habit for this weekday and part of the day, unless already opened, snoozed or stopped. */
    suspend fun habitDueNow(): WeeklyHabit?

    /** Hides [habit] for the rest of today. */
    suspend fun snoozeHabit(habit: WeeklyHabit)

    /** Stops suggesting [habit] for 90 days. */
    suspend fun stopHabit(habit: WeeklyHabit)
}

/** Saves online songs to the stream cache ahead of time; empty in builds without online music. */
interface StreamCacheWarmer {
    /** Resolves and caches [tracks] in order until [budgetBytes] is used; returns songs and bytes now cached. */
    suspend fun warm(tracks: List<RemoteTrack>, budgetBytes: Long): Pair<Int, Long>
}

/** Adapts nothing; the default where adaptation is optional (previews, tests). */
object NoAdaptation : AdaptiveRepository {
    private val empty = MutableStateFlow(AdaptiveState(enabled = false)).asStateFlow()
    override val state: StateFlow<AdaptiveState> = empty
    override fun status(area: String, source: String) = SourceHealthStatus.HEALTHY
    override fun reportRace(area: String, outcomes: Map<String, SourceOutcome>) = Unit
    override fun refreshSoon() = Unit
    override suspend fun setEnabled(enabled: Boolean) = Unit
    override suspend fun revert(changeId: String) = Unit
    override suspend fun restoreSource(key: String, keepOn: Boolean) = Unit
    override suspend fun applySuggestion(kind: AdaptiveSuggestionKind) = Unit
    override suspend fun declineSuggestion(kind: AdaptiveSuggestionKind) = Unit
    override fun markSeen() = Unit
    override suspend fun habitDueNow(): WeeklyHabit? = null
    override suspend fun snoozeHabit(habit: WeeklyHabit) = Unit
    override suspend fun stopHabit(habit: WeeklyHabit) = Unit
}

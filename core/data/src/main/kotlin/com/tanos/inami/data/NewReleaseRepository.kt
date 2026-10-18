package com.tanos.inami.data

import com.tanos.inami.model.NewRelease
import com.tanos.inami.model.NewReleaseTrack
import kotlinx.coroutines.flow.Flow

interface NewReleaseRepository {
    /**
     * The newest release of each artist from the last [windowDays], leaving out the ones the user already listened
     * to here, on Last.fm, or by streaming.
     */
    suspend fun latestReleases(artists: List<String>, windowDays: Int, force: Boolean = false): List<NewRelease>

    suspend fun tracks(release: NewRelease): List<NewReleaseTrack>

    /** Catalog IDs of releases the user marked as seen. The first emission is the stored set. */
    fun observeDismissed(): Flow<Set<Long>>

    /** Marks releases as seen and returns the IDs that were not marked yet, for undo. */
    suspend fun dismiss(catalogIds: Collection<Long>): Set<Long>

    suspend fun restore(catalogIds: Collection<Long>)
}

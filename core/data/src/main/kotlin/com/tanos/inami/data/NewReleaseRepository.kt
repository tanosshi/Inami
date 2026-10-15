package com.tanos.inami.data

import com.tanos.inami.model.NewRelease
import com.tanos.inami.model.NewReleaseTrack

interface NewReleaseRepository {
    suspend fun latestReleases(artists: List<String>, windowDays: Int, force: Boolean = false): List<NewRelease>

    suspend fun tracks(release: NewRelease): List<NewReleaseTrack>
}

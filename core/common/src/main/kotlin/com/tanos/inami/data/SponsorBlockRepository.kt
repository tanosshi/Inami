package com.tanos.inami.data

import com.tanos.inami.model.SponsorCategory
import com.tanos.inami.model.SponsorTimeline
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface SponsorBlockRepository {
    val timeline: StateFlow<SponsorTimeline>

    val alignsLyrics: StateFlow<Boolean>

    val skips: Flow<SponsorCategory>

    fun lyricsPosition(positionMs: Long): Long =
        if (alignsLyrics.value) timeline.value.songTimeAt(positionMs) else positionMs
}

object NoSponsorBlock : SponsorBlockRepository {
    override val timeline: StateFlow<SponsorTimeline> = kotlinx.coroutines.flow.MutableStateFlow(SponsorTimeline.Empty)
    override val alignsLyrics: StateFlow<Boolean> = kotlinx.coroutines.flow.MutableStateFlow(false)
    override val skips: Flow<SponsorCategory> = kotlinx.coroutines.flow.emptyFlow()
}

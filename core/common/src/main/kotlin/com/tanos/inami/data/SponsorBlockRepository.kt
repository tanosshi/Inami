package com.tanos.inami.data

import com.tanos.inami.model.SponsorTimeline
import kotlinx.coroutines.flow.StateFlow

interface SponsorBlockRepository {
    val timeline: StateFlow<SponsorTimeline>

    val alignsLyrics: StateFlow<Boolean>

    fun lyricsPosition(positionMs: Long): Long =
        if (alignsLyrics.value) timeline.value.songTimeAt(positionMs) else positionMs

    fun playbackPosition(lyricsMs: Long): Long =
        if (alignsLyrics.value) timeline.value.videoTimeAt(lyricsMs) else lyricsMs
}

object NoSponsorBlock : SponsorBlockRepository {
    override val timeline: StateFlow<SponsorTimeline> = kotlinx.coroutines.flow.MutableStateFlow(SponsorTimeline.Empty)
    override val alignsLyrics: StateFlow<Boolean> = kotlinx.coroutines.flow.MutableStateFlow(false)
}

package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class SponsorCategory(val apiName: String, val label: String, val description: String) {
    MUSIC_OFFTOPIC("music_offtopic", "Non-music", "Talking, skits and other parts of a music video that aren't the song"),
    INTRO("intro", "Intros", "Openings and title cards before the music starts"),
    OUTRO("outro", "Outros", "End cards and credits after the music"),
    SPONSOR("sponsor", "Sponsors", "Paid promotions"),
    SELF_PROMO("selfpromo", "Self-promotion", "Merch, shout-outs and plugs for the channel"),
    INTERACTION("interaction", "Reminders", "Asks to like, subscribe or follow"),
    PREVIEW("preview", "Previews", "Recaps and previews of other content"),
    ;

    companion object {
        fun fromApi(name: String): SponsorCategory? = entries.firstOrNull { it.apiName == name }
    }
}

@Serializable
data class SponsorBlockSettings(
    val enabled: Boolean = true,
    val categories: Set<SponsorCategory> = SponsorCategory.entries.toSet(),
    val alignLyrics: Boolean = true,
)

data class SponsorSegment(val startMs: Long, val endMs: Long, val category: SponsorCategory)

/**
 * The skippable parts of one video. Synced lyrics are timed to the song itself, so a video position maps to song time
 * by removing every non-song part that came before it.
 */
data class SponsorTimeline(val videoId: String? = null, val segments: List<SponsorSegment> = emptyList()) {
    fun songTimeAt(videoPositionMs: Long): Long {
        var removed = 0L
        for (segment in segments) {
            if (segment.startMs >= videoPositionMs) break
            removed += minOf(segment.endMs, videoPositionMs) - segment.startMs
        }
        return (videoPositionMs - removed).coerceAtLeast(0L)
    }

    /** The video position where [songTimeMs] is heard: the inverse of [songTimeAt], past any part removed right there. */
    fun videoTimeAt(songTimeMs: Long): Long {
        var removed = 0L
        for (segment in segments) {
            if (segment.startMs - removed > songTimeMs) break
            removed += segment.endMs - segment.startMs
        }
        return songTimeMs + removed
    }

    fun skippedFractions(durationMs: Long): List<ClosedFloatingPointRange<Float>> {
        if (durationMs <= 0L || segments.isEmpty()) return emptyList()
        val duration = durationMs.toFloat()
        return segments.mapNotNull { segment ->
            val start = (segment.startMs / duration).coerceIn(0f, 1f)
            val end = (segment.endMs / duration).coerceIn(0f, 1f)
            if (end > start) start..end else null
        }
    }

    companion object {
        val Empty = SponsorTimeline()
    }
}

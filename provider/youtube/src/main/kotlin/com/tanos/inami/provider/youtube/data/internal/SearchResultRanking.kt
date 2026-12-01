package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import kotlin.math.abs

/**
 * Orders mixed search results by how well they answer the query instead of by provider turn.
 * The same song found on YouTube Music and SoundCloud collapses into one row that plays from SoundCloud
 * (which already falls back to YouTube); Soulseek files stay separate because each one is a distinct download.
 */
internal object SearchResultRanking {

    fun rank(query: String, results: Map<StreamSource, List<RemoteTrack>>): List<RemoteTrack> {
        val normalizedQuery = normalize(query)
        val queryTokens = normalizedQuery.split(' ').filter(String::isNotEmpty).distinct()
        // Providers repeat a hit now and then (SoundCloud reuploads share one slug); a row must appear once.
        val streaming = STREAMING_SOURCES.flatMap { source ->
            results[source].orEmpty().distinctBy { it.sourceUrl }.mapIndexed { position, track -> Entry(track, position) }
        }
        val soulseek = results[StreamSource.SOULSEEK].orEmpty().distinctBy { it.sourceUrl }.mapIndexed { position, track ->
            Entry(track, position)
        }
        val scored = (mergeStreaming(streaming) + soulseek.map(::Merged)).map { merged ->
            Scored(merged, score(merged, normalizedQuery, queryTokens))
        }
        // Repeats of one song (many Soulseek peers, or a cover next to the original) sink a little each time,
        // so the head of the list shows different songs rather than ten copies of the best match.
        val seen = HashMap<String, Int>()
        return scored
            .sortedByDescending { it.score }
            .map { item ->
                val repeat = seen.merge(item.merged.lead.songKey, 1, Int::plus)!! - 1
                item to item.score - repeat * REPEAT_PENALTY
            }
            .sortedByDescending { (_, adjusted) -> adjusted }
            .map { (item, _) -> item.merged.toTrack() }
    }

    internal fun mergeStreaming(entries: List<Entry>): List<Merged> {
        val groups = ArrayList<MutableList<Entry>>()
        entries.forEach { entry ->
            val group = groups.firstOrNull { members -> members.any { sameSong(it, entry) } }
            if (group != null) group += entry else groups += mutableListOf(entry)
        }
        return groups.map { members ->
            val lead = members.filter { it.track.backend == StreamSource.SOUNDCLOUD }.minByOrNull { it.position }
                ?: members.minBy { it.position }
            Merged(lead, members)
        }
    }

    private fun sameSong(a: Entry, b: Entry): Boolean {
        if (a.titleKey.isEmpty() || a.titleKey != b.titleKey) return false
        if (a.artistKeys.isEmpty() || b.artistKeys.isEmpty()) return false
        val artistsOverlap = a.artistKeys.first() in b.artistKeys || b.artistKeys.first() in a.artistKeys
        val durationsAgree = a.track.durationMs <= 0L || b.track.durationMs <= 0L ||
            abs(a.track.durationMs - b.track.durationMs) <= DURATION_TOLERANCE_MS
        return artistsOverlap && durationsAgree
    }

    private fun score(merged: Merged, query: String, queryTokens: List<String>): Double {
        val track = merged.lead.track
        val title = normalize(track.title)
        val artist = normalize(merged.artist)
        val primary = merged.lead.artistKeys.firstOrNull().orEmpty()
        val words = "$title $artist".split(' ').filter(String::isNotEmpty).toSet()
        var score = 0.0
        if (queryTokens.isNotEmpty()) {
            val matched = queryTokens.count { token -> token in words || words.any { it.startsWith(token) } }
            score += MATCH_WEIGHT * matched / queryTokens.size
        }
        if (primary == query || artist == query) score += ARTIST_EXACT_BONUS
        if (merged.lead.titleKey == query) score += TITLE_EXACT_BONUS
        if ("$primary $title" == query || "$title $primary" == query) score += FULL_EXACT_BONUS
        if (query.isNotEmpty() && title.contains(query)) score += TITLE_CONTAINS_BONUS
        NOISE.forEach { (pattern, penalty) ->
            if (pattern.containsMatchIn(title) && !pattern.containsMatchIn(query)) score -= penalty
        }
        val duration = merged.durationMs
        if (duration > LONG_TRACK_MS && !LONG_FORM_QUERY.containsMatchIn(query)) score -= LONG_TRACK_PENALTY
        if (duration in 1 until PREVIEW_MS) score -= PREVIEW_PENALTY
        score -= merged.position * POSITION_WEIGHT
        score += (merged.sourceCount - 1) * CORROBORATION_BONUS
        track.soulseekItem?.let { item ->
            if (item.fileName.endsWith(".flac", ignoreCase = true)) score += LOSSLESS_BONUS
            if (item.freeUploadSlot) score += FREE_SLOT_BONUS
        }
        return score
    }

    internal fun normalize(text: String): String =
        NON_WORD.replace(text.lowercase(), " ").trim().replace(MULTISPACE, " ")

    private fun titleKey(title: String): String {
        val stripped = title.lowercase()
            .let { FEATURE_BRACKET.replace(it, " ") }
            .let { NOISE_BRACKET.replace(it, " ") }
            .let { FEATURE_TAIL.replace(it, " ") }
        return normalize(stripped)
    }

    internal class Entry(val track: RemoteTrack, val position: Int) {
        val titleKey = titleKey(track.title)
        val artistKeys = ArtistCredit.split(track.artist.orEmpty()).map(::normalize).filter(String::isNotEmpty)
        val songKey = "$titleKey|${artistKeys.firstOrNull().orEmpty()}"
    }

    internal class Merged(val lead: Entry, members: List<Entry> = listOf(lead)) {
        /** The fullest credit any copy carries, so a download still tags every artist. */
        val artist: String = run {
            val leadCredit = lead.track.artist.orEmpty()
            val richest = members.map { it.track.artist.orEmpty() }.maxBy { ArtistCredit.split(it).size }
            if (ArtistCredit.split(richest).size > ArtistCredit.split(leadCredit).size) richest else leadCredit
        }
        val durationMs = lead.track.durationMs.takeIf { it > 0L }
            ?: members.firstNotNullOfOrNull { it.track.durationMs.takeIf { duration -> duration > 0L } } ?: 0L
        val position = members.minOf { it.position }
        val sourceCount = members.mapTo(HashSet()) { it.track.backend }.size
        private val album = lead.track.album ?: members.firstNotNullOfOrNull { it.track.album }
        private val thumbnail = lead.track.thumbnailUrl ?: members.firstNotNullOfOrNull { it.track.thumbnailUrl }

        fun toTrack(): RemoteTrack {
            val track = lead.track
            if (
                artist == track.artist.orEmpty() && durationMs == track.durationMs &&
                album == track.album && thumbnail == track.thumbnailUrl
            ) {
                return track
            }
            return track.copy(
                artist = artist.ifBlank { null },
                durationMs = durationMs,
                album = album,
                thumbnailUrl = thumbnail,
            )
        }
    }

    private class Scored(val merged: Merged, val score: Double)

    private val STREAMING_SOURCES = listOf(StreamSource.SOUNDCLOUD, StreamSource.NEWPIPE, StreamSource.YT_DLP)
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val MULTISPACE = Regex("\\s+")
    private val FEATURE_BRACKET = Regex("""[(\[]\s*(?:feat\.?|ft\.?|featuring|with)\s[^)\]]*[)\]]""")
    private val FEATURE_TAIL = Regex("""\s(?:feat\.?|ft\.?|featuring)\s.*$""")
    private val NOISE_BRACKET = Regex(
        """[(\[][^)\]]*(?:official|video|audio|lyric|visuali[sz]er|\bhd\b|\b4k\b|\bm/?v\b|explicit|clean)[^)\]]*[)\]]""",
    )
    private val LONG_FORM_QUERY = Regex("""\b(?:mix|set|live|concert|album|hour)\b""")
    private val NOISE = listOf(
        Regex("""\b(?:full set|dj set|live set|livestream|live stream|full album|full concert|full show)\b""") to 30.0,
        Regex("""\b(?:reaction|reacts|review|tutorial|lesson|karaoke)\b""") to 30.0,
        Regex("""\b(?:\d+ hours?|hour loop|loop)\b""") to 25.0,
        Regex("""\b(?:8d|slowed|sped up|nightcore|reverb|bass boosted)\b""") to 18.0,
        Regex("""\bmix\b""") to 15.0,
        Regex("""\bcover\b""") to 12.0,
        Regex("""\blive\b""") to 8.0,
        Regex("""\b(?:remix|edit|bootleg|flip|vip)\b""") to 6.0,
    )

    private const val MATCH_WEIGHT = 60.0
    private const val ARTIST_EXACT_BONUS = 20.0
    private const val TITLE_EXACT_BONUS = 25.0
    private const val FULL_EXACT_BONUS = 25.0
    private const val TITLE_CONTAINS_BONUS = 8.0
    private const val POSITION_WEIGHT = 1.5
    private const val CORROBORATION_BONUS = 4.0
    private const val LOSSLESS_BONUS = 3.0
    private const val FREE_SLOT_BONUS = 2.0
    private const val REPEAT_PENALTY = 12.0
    private const val LONG_TRACK_MS = 15 * 60_000L
    private const val LONG_TRACK_PENALTY = 30.0
    private const val PREVIEW_MS = 45_000L
    private const val PREVIEW_PENALTY = 15.0
    private const val DURATION_TOLERANCE_MS = 6_000L
}

package com.tanos.inami.data

import com.tanos.inami.database.SongEntity
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import kotlin.math.max

internal object DesktopM3uPlaylistImporter {
    data class Match(val sourceEntry: String, val song: SongEntity?, val score: Double?)
    private data class Entry(val source: String, val stem: String, val artist: String?, val title: String?, val externalId: String?)
    private data class Scored(val song: SongEntity, val score: Double, val exactTitle: Boolean)

    fun match(content: String, library: List<SongEntity>): List<Match> = parse(content).map { entry ->
        val ranked = library.mapNotNull { score(entry, it) }.sortedByDescending(Scored::score)
        val best = ranked.firstOrNull()
        val second = ranked.getOrNull(1)
        val ambiguous = best?.exactTitle == true && second?.exactTitle == true && entry.artist == null && entry.externalId == null
        val confident = best != null && !ambiguous && (best.score >= .82 || best.score >= .74 && (second == null || best.score - second.score >= .08))
        Match(entry.source, best?.song?.takeIf { confident }, best?.score?.takeIf { confident })
    }

    private fun parse(content: String): List<Entry> {
        var hint: String? = null
        return buildList {
            content.lineSequence().forEach { raw ->
                val line = raw.trim().trimStart('\uFEFF')
                when {
                    line.startsWith("#EXTINF:", true) -> hint = line.substringAfter(',', "").trim()
                    line.isEmpty() || line.startsWith('#') -> Unit
                    else -> {
                        val decoded = decode(line.substringAfterLast('/').substringAfterLast('\\'))
                        val withId = decoded.replace(Regex("(?i)\\.(mp3|m4a|aac|flac|ogg|opus|wav|wma|alac)$"), "")
                        val id = Regex("\\[([A-Za-z0-9_-]{11})]\\s*$").find(withId)?.groupValues?.get(1)
                        val stem = withId.replace(Regex("\\s*\\[[A-Za-z0-9_-]{11}]\\s*$"), "").trim()
                        val parts = splitArtistTitle(hint?.takeIf(String::isNotBlank) ?: stem)
                        add(Entry(line, stem, parts?.first, parts?.second, id))
                        hint = null
                    }
                }
            }
        }
    }

    private fun score(entry: Entry, song: SongEntity): Scored? {
        if (entry.externalId != null && listOf(song.mediaUri, song.displayName, song.title).any { it.contains(entry.externalId, true) }) {
            return Scored(song, 1.0, true)
        }
        val songTitle = canonical(song.title)
        val fileTitle = canonical(entry.title ?: entry.stem)
        val whole = canonical(entry.stem)
        val display = canonical(song.displayName.substringBeforeLast('.'))
        if (songTitle.isEmpty() || whole.isEmpty()) return null
        val exact = fileTitle == songTitle || whole == songTitle || whole == display
        val titleScore = max(similarity(fileTitle, songTitle), max(similarity(whole, songTitle), similarity(whole, display)))
        val artistScore = entry.artist?.let(::canonical)?.takeIf(String::isNotEmpty)?.let { similarity(it, canonical(song.artist)) }
        val combined = max(similarity(whole, canonical("${song.artist} ${song.title}")), similarity(whole, canonical("${song.title} ${song.artist}")))
        var result = max(titleScore, combined * .96)
        if (artistScore != null) {
            result = titleScore * .72 + artistScore * .28
            if (titleScore > .96 && artistScore > .86) result = max(result, .97)
            if (artistScore < .35) result -= .12
        } else if (exact) result = .96
        return Scored(song, result.coerceIn(0.0, 1.0), exact)
    }

    private fun splitArtistTitle(value: String): Pair<String, String>? {
        val delimiter = listOf(" - ", " – ", " — ").firstOrNull(value::contains) ?: return null
        return (value.substringBefore(delimiter).trim() to value.substringAfter(delimiter).trim()).takeIf { it.first.isNotEmpty() && it.second.isNotEmpty() }
    }

    private fun canonical(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKD).lowercase()
        .replace(Regex("\\p{M}+"), "").replace("&", " and ")
        .replace(Regex("(?i)\\b(feat|ft|featuring)\\.?\\s+"), " ").replace(Regex("[^a-z0-9]+"), " ").trim()
        .replace(Regex("\\s+"), " ")

    private fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val edit = 1.0 - levenshtein(a, b).toDouble() / max(a.length, b.length)
        val at = a.split(' ').filter { it.length > 1 }.toSet()
        val bt = b.split(' ').filter { it.length > 1 }.toSet()
        val union = (at union bt).size
        val token = if (union == 0) 0.0 else (at intersect bt).size.toDouble() / union
        val containment = when { a.length >= 4 && b.contains(a) -> a.length.toDouble() / b.length; b.length >= 4 && a.contains(b) -> b.length.toDouble() / a.length; else -> 0.0 }
        return max(containment * .9, edit * .62 + token * .38)
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1); current[0] = i + 1
            for (j in b.indices) current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1, previous[j] + if (a[i] == b[j]) 0 else 1)
            previous = current
        }
        return previous[b.length]
    }

    private fun decode(value: String): String = runCatching { URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8) }.getOrDefault(value)
}

package com.tanos.inami.data.impl

import com.tanos.inami.database.SongEntity
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import kotlin.math.max

internal object M3uPlaylistImporter {
    data class Match(
        val sourceEntry: String,
        val song: SongEntity?,
        val score: Double?,
    )

    private data class Entry(
        val source: String,
        val fileStem: String,
        val hintedArtist: String?,
        val hintedTitle: String?,
        val externalId: String?,
    )

    private data class Scored(val song: SongEntity, val score: Double, val exactTitle: Boolean)

    /** Provider-search hints derived from a raw M3U entry (used by "Resolve not found"). */
    data class ResolveQuery(val artist: String?, val title: String, val videoId: String?)

    fun parseResolveQuery(sourceEntry: String): ResolveQuery {
        val decoded = decode(sourceEntry.substringAfterLast('/').substringAfterLast('\\'))
        val stemWithId = decoded.replace(Regex("(?i)\\.(mp3|m4a|aac|flac|ogg|opus|wav|wma|alac)$"), "")
        val videoId = Regex("\\[([A-Za-z0-9_-]{11})]\\s*$").find(stemWithId)?.groupValues?.get(1)
        val stem = stemWithId.replace(Regex("\\s*\\[[A-Za-z0-9_-]{11}]\\s*$"), "").trim()
        val parts = splitArtistTitle(stem)
        return ResolveQuery(
            artist = parts?.first,
            title = parts?.second ?: stem.ifBlank { sourceEntry },
            videoId = videoId,
        )
    }

    fun match(content: String, library: List<SongEntity>): List<Match> =
        parse(content).map { entry ->
            val ranked = library.mapNotNull { song -> score(entry, song) }
                .sortedByDescending { it.score }
            val best = ranked.firstOrNull()
            val runnerUp = ranked.getOrNull(1)
            val ambiguousExact = best?.exactTitle == true && runnerUp?.exactTitle == true &&
                entry.hintedArtist == null && entry.externalId == null
            val confident = best != null && !ambiguousExact && (
                best.score >= 0.82 ||
                    (best.score >= 0.74 && (runnerUp == null || best.score - runnerUp.score >= 0.08))
                )
            Match(entry.source, best?.song?.takeIf { confident }, best?.score?.takeIf { confident })
        }

    private fun parse(content: String): List<Entry> {
        var extInf: String? = null
        return buildList {
            content.lineSequence().forEach { rawLine ->
                val line = rawLine.trim().trimStart('\uFEFF')
                when {
                    line.startsWith("#EXTINF:", ignoreCase = true) -> extInf = line.substringAfter(',', "").trim()
                    line.isEmpty() || line.startsWith('#') -> Unit
                    else -> {
                        val decoded = decode(line.substringAfterLast('/').substringAfterLast('\\'))
                        val stemWithId = decoded.replace(Regex("(?i)\\.(mp3|m4a|aac|flac|ogg|opus|wav|wma|alac)$"), "")
                        val id = Regex("\\[([A-Za-z0-9_-]{11})]\\s*$").find(stemWithId)?.groupValues?.get(1)
                        val stem = stemWithId.replace(Regex("\\s*\\[[A-Za-z0-9_-]{11}]\\s*$"), "").trim()
                        val hint = extInf?.takeIf { it.isNotBlank() }
                        val hintParts = splitArtistTitle(hint ?: stem)
                        add(Entry(line, stem, hintParts?.first, hintParts?.second, id))
                        extInf = null
                    }
                }
            }
        }
    }

    private fun score(entry: Entry, song: SongEntity): Scored? {
        if (entry.externalId != null && listOf(song.mediaUri, song.displayName, song.title)
                .any { it.contains(entry.externalId, ignoreCase = true) }
        ) return Scored(song, 1.0, exactTitle = true)

        val songTitle = canonical(song.title)
        val songArtist = canonical(song.artist)
        val fileTitle = canonical(entry.hintedTitle ?: entry.fileStem)
        val fileWhole = canonical(entry.fileStem)
        val displayStem = canonical(song.displayName.substringBeforeLast('.'))
        if (songTitle.isEmpty() || fileWhole.isEmpty()) return null

        val exactTitle = fileTitle == songTitle || fileWhole == songTitle || fileWhole == displayStem
        val titleScore = max(
            similarity(fileTitle, songTitle),
            max(similarity(fileWhole, songTitle), similarity(fileWhole, displayStem)),
        )
        val hintedArtist = entry.hintedArtist?.let(::canonical)?.takeIf { it.isNotEmpty() }
        val artistScore = hintedArtist?.let { similarity(it, songArtist) }
        val combinedScore = max(
            similarity(fileWhole, canonical("${song.artist} ${song.title}")),
            similarity(fileWhole, canonical("${song.title} ${song.artist}")),
        )

        var result = max(titleScore, combinedScore * 0.96)
        if (artistScore != null) {
            result = titleScore * 0.72 + artistScore * 0.28
            if (titleScore > 0.96 && artistScore > 0.86) result = max(result, 0.97)
            if (artistScore < 0.35) result -= 0.12
        } else if (exactTitle) {
            result = 0.96
        }
        return Scored(song, result.coerceIn(0.0, 1.0), exactTitle)
    }

    private fun splitArtistTitle(value: String): Pair<String, String>? {
        val delimiters = listOf(" - ", " – ", " — ")
        val delimiter = delimiters.firstOrNull(value::contains) ?: return null
        val artist = value.substringBefore(delimiter).trim()
        val title = value.substringAfter(delimiter).trim()
        return (artist to title).takeIf { artist.isNotEmpty() && title.isNotEmpty() }
    }

    private fun canonical(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKD)
        .lowercase()
        .replace(Regex("\\p{M}+"), "")
        .replace("&", " and ")
        .replace(Regex("(?i)\\b(feat|ft|featuring)\\.?\\s+"), " ")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

    private fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val edit = 1.0 - levenshtein(a, b).toDouble() / max(a.length, b.length)
        val aTokens = a.split(' ').filter { it.length > 1 }.toSet()
        val bTokens = b.split(' ').filter { it.length > 1 }.toSet()
        val union = (aTokens union bTokens).size
        val token = if (union == 0) 0.0 else (aTokens intersect bTokens).size.toDouble() / union
        val containment = when {
            a.length >= 4 && b.contains(a) -> a.length.toDouble() / b.length
            b.length >= 4 && a.contains(b) -> b.length.toDouble() / a.length
            else -> 0.0
        }
        return max(containment * 0.9, edit * 0.62 + token * 0.38)
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) {
                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + if (a[i] == b[j]) 0 else 1,
                )
            }
            previous = current
        }
        return previous[b.length]
    }

    private fun decode(value: String): String = runCatching {
        URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())
    }.getOrDefault(value)
}

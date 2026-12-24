package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.searchFold
import com.tanos.inami.model.searchPhrasesMatch

/**
 * Fixes credits one upload got wrong by what the rest of the same search agrees on.
 *
 * "Jealousy - 3rd Coast" is title-first, but a dash alone cannot say which side is the artist. When most rows
 * credit "3rd Coast", a row reading artist "Jealousy" / title "3rd Coast" is swapped back, and a title such as
 * "3rd Coast-My jealousy" from an uploader called "3" is split on the artist the others name.
 */
internal object SearchCreditConsensus {

    fun apply(results: Map<StreamSource, List<RemoteTrack>>): Map<StreamSource, List<RemoteTrack>> {
        val streamed = results.filterKeys { it != StreamSource.SOULSEEK }.values.flatten()
        if (streamed.size < MIN_ROWS) return results
        val spellings = HashMap<String, MutableMap<String, Int>>()
        val asTitle = HashMap<String, Int>()
        val titleArtists = HashMap<String, MutableMap<String, Int>>()
        streamed.forEach { track ->
            val lead = track.artist?.let(ArtistCredit::primary)?.trim().orEmpty()
            val segments = segmentsOf(track.artist.orEmpty())
            (if (segments.size > 1) segments else listOf(lead)).forEach { credit ->
                val key = key(credit)
                if (key.isNotEmpty()) spellings.getOrPut(key) { HashMap() }.merge(credit, 1, Int::plus)
            }
            val title = titleKey(track.title)
            if (title.isNotEmpty()) {
                asTitle.merge(title, 1, Int::plus)
                val raw = track.artist.orEmpty().trim()
                if (raw.isNotEmpty()) titleArtists.getOrPut(title) { HashMap() }.merge(raw, 1, Int::plus)
            }
        }
        val pairs = streamed.groupingBy { key(ArtistCredit.primary(it.artist.orEmpty())) to titleKey(it.title) }.eachCount()
        // "3rd Coast - Jealousy" and "Jealousy - 3rd Coast" in one list: the side other rows only ever use as a title is the song.
        fun wins(act: String, credited: Int) = credited * 4 >= (asTitle[act] ?: 0) * 3 && pairs.any { (pair, count) ->
            val (credit, song) = pair
            credit == act && song != act && (pairs[song to act] ?: 0) in 1..count &&
                (spellings[song]?.values?.sum() ?: 0) - (asTitle[song] ?: 0) < credited - (asTitle[act] ?: 0)
        }
        val artists = spellings.filter { (key, spelled) ->
            val credited = spelled.values.sum()
            credited >= MIN_AGREEMENT && (credited > (asTitle[key] ?: 0) || wins(key, credited))
        }
        val tied = spellings.filter { (key, spelled) ->
            val credited = spelled.values.sum()
            credited >= MIN_AGREEMENT && credited == (asTitle[key] ?: 0)
        }.keys
        val respelled = respellings(spellings)
        if (artists.isEmpty() && tied.isEmpty() && respelled.isEmpty()) return results
        val known = artists.keys.sortedByDescending { it.length }
            .map { it to artists.getValue(it).maxBy { (_, count) -> count }.key }
        return results.mapValues { (source, tracks) ->
            if (source == StreamSource.SOULSEEK) tracks
            else tracks.map { respell(fix(respell(it, respelled), artists, tied, known, titleArtists, asTitle), respelled) }
        }
    }

    private fun fix(
        track: RemoteTrack,
        artists: Map<String, Map<String, Int>>,
        tied: Set<String>,
        known: List<Pair<String, String>>,
        titleArtists: Map<String, Map<String, Int>>,
        asTitle: Map<String, Int>,
    ): RemoteTrack {
        if (track.namedByCatalog) return track
        val artist = track.artist.orEmpty()
        val segments = segmentsOf(artist)
        if (segments.size > 1) {
            val named = segments.filterNot { LABEL_WORDS.containsMatchIn(it) }.ifEmpty { segments }
            named.filter { key(it) in artists }
                .maxWithOrNull(compareBy<String> { artists.getValue(key(it)).values.sum() }.thenBy { named.indexOf(it) })
                ?.let { return track.copy(artist = it) }
        }
        artists[key(ArtistCredit.primary(artist))]?.let { lead ->
            val leadName = ArtistCredit.primary(artist).trim()
            val leadCount = lead.values.sum()
            val common = spelled(leadName, artists)
            val respelled = if (common != leadName) track.copy(artist = artist.replaceFirst(leadName, common)) else track
            val (credit, extras) = creditInTitle(track.title, artists.keys) ?: return respelled
            val creditCount = (artists[key(credit)] ?: artists[key(ArtistCredit.primary(credit))])?.values?.sum() ?: 0
            val sentenceLead = artist.split(' ').count(String::isNotBlank) > NAME_MAX_WORDS
            val nameCredit = credit.split(' ').count(String::isNotBlank) <= NAME_MAX_WORDS
            if (creditCount < leadCount || (creditCount == leadCount && !(sentenceLead && nameCredit))) return respelled
            return track.copy(artist = spelled(credit, artists), title = listOf(artist, extras).filter(String::isNotBlank).joinToString(" "))
        }
        if (artist.isNotBlank()) {
            if (key(ArtistCredit.primary(artist)) !in artists) {
                artistFromContextCredit(track, artists, titleArtists, asTitle)?.let { return it }
                agreedInsideArtist(track, artists)?.let { return it }
                agreedAroundTitle(track, artists, asTitle)?.let { return it }
            }
            val sentenceLong = artist.split(' ').count(String::isNotBlank) > NAME_MAX_WORDS
            val agreed = if (sentenceLong) artists.keys + tied else artists.keys
            creditInTitle(track.title, agreed)?.let { (credit, extras) ->
                return track.copy(artist = spelled(credit, artists), title = listOf(artist, extras).filter(String::isNotBlank).joinToString(" "))
            }
        }
        for ((_, spelling) in known) {
            val plain = java.text.Normalizer.normalize(track.title.trim(), java.text.Normalizer.Form.NFKC)
            val trailing = Regex("^(.+?)\\s*[-–—|•]+\\s*${Regex.escape(spelling)}(.*)$", RegexOption.IGNORE_CASE).find(plain)
            if (trailing != null) {
                val song = trailing.groupValues[1].trim()
                val tail = trailing.groupValues[2].trim()
                val tailIsVersion = tail.isEmpty() || VERSION_TAIL.matches(" $tail")
                // "Mu" may itself be credited by a few rows; it stays the song while the artist is credited more.
                val songCount = artists[key(song)]?.values?.sum() ?: 0
                val artistCount = artists[key(spelling)]?.values?.sum() ?: 0
                if (song.isNotEmpty() && tailIsVersion && songCount < artistCount) {
                    val version = tail.split('|', '•').map(String::trim).filter(String::isNotEmpty).joinToString(", ")
                    return track.copy(artist = spelling, title = if (version.isEmpty()) song else "$song ($version)")
                }
            }
            val match = Regex("^${Regex.escape(spelling)}(?:\\s*[-–—|]+\\s*|\\u3000+)(.+)$", RegexOption.IGNORE_CASE).find(track.title.trim())
                ?: continue
            val rest = match.groupValues[1].trim()
            if (rest.isNotEmpty()) return track.copy(artist = spelling, title = rest)
        }
        return track
    }

    private fun artistFromContextCredit(
        track: RemoteTrack,
        artists: Map<String, Map<String, Int>>,
        titleArtists: Map<String, Map<String, Int>>,
        asTitle: Map<String, Int>,
    ): RemoteTrack? {
        val title = titleKey(track.title)
        if (title.isEmpty() || title in artists || (asTitle[title] ?: 0) < MIN_AGREEMENT) return null
        val own = key(track.artist.orEmpty())
        val ownWords = own.split(' ').filter(String::isNotEmpty)
        if (title.split(' ').none { it.isNotEmpty() && it in ownWords }) return null
        val agreed = titleArtists[title].orEmpty()
            .filter { (text, count) ->
                count >= MIN_AGREEMENT && key(text) != own &&
                    (key(ArtistCredit.primary(text)) in artists || key(text) in artists)
            }
            .maxByOrNull { (_, count) -> count } ?: return null
        return track.copy(artist = agreed.key)
    }

    private fun agreedInsideArtist(track: RemoteTrack, artists: Map<String, Map<String, Int>>): RemoteTrack? {
        val words = key(track.artist.orEmpty()).split(' ').filter(String::isNotEmpty)
        if (words.size < MIN_AGREEMENT + CONTEXT_MIN_WORDS) return null
        val agreed = artists.keys.sortedByDescending { it.length }.firstOrNull { key ->
            val parts = key.split(' ')
            val extras = words.filterNot { it in parts }
            words.containsAll(parts) && extras.size >= CONTEXT_MIN_WORDS && extras.none { word -> word.any(Char::isDigit) }
        } ?: return null
        return track.copy(artist = spelled(agreed, artists))
    }

    private fun agreedAroundTitle(
        track: RemoteTrack,
        artists: Map<String, Map<String, Int>>,
        asTitle: Map<String, Int>,
    ): RemoteTrack? {
        val words = titleKey(track.title).split(' ').filter(String::isNotEmpty)
        if (words.isEmpty()) return null
        val matched = artists.keys.sortedByDescending { it.split(' ').size }.firstNotNullOfOrNull { agreed ->
            val parts = agreed.split(' ')
            if (parts.size >= words.size) return@firstNotNullOfOrNull null
            val rest = words.toMutableList()
            var missing = false
            for (part in parts) if (!rest.remove(part)) { missing = true; break }
            if (missing) return@firstNotNullOfOrNull null
            val song = rest.filterNot { it in CONNECTORS }
            if (song.isEmpty() || song.size == rest.size) return@firstNotNullOfOrNull null
            if ((asTitle[song.joinToString(" ")] ?: 0) < MIN_AGREEMENT) return@firstNotNullOfOrNull null
            agreed
        } ?: return null
        val parts = matched.split(' ')
        val title = tokens(track.title).filterNot { token -> val word = key(token); word in parts || word in CONNECTORS }
        return track.copy(artist = spelled(matched, artists), title = title.joinToString(" ").trim().ifEmpty { track.title })
    }

    private fun tokens(title: String): List<String> = WORD.findAll(title).map { it.value }.toList()

    private fun creditInTitle(title: String, artists: Set<String>): Pair<String, String>? {
        val tags = BRACKETED.findAll(title).joinToString(" ") { it.value.trim() }
        val bare = MULTISPACE.replace(title.replace(BRACKETED, " "), " ").trim()
        if (bare.isEmpty()) return null
        if (key(bare) in artists || (key(ArtistCredit.primary(bare)) in artists && '~' !in bare)) return bare to tags
        val versionTail = VERSION_TAIL.find(bare) ?: return null
        val credit = bare.substring(0, versionTail.range.first).trim()
        if (credit.isEmpty() || key(credit) !in artists) return null
        val version = versionTail.value.trim().trimStart('|', '•', ' ')
        return credit to listOf(tags, "($version)").filter(String::isNotBlank).joinToString(" ")
    }

    /**
     * A credit one letter off a name the rows credit at least as often ("Arianna Grande" beside "Ariana Grande")
     * takes that spelling.
     */
    private fun respellings(spellings: Map<String, Map<String, Int>>): Map<String, String> {
        val counted = spellings.mapValues { (_, spelled) -> spelled.values.sum() }
        val out = HashMap<String, String>()
        counted.forEach { (minor, minorCount) ->
            val minorWords = minor.split(' ')
            counted.filter { (major, majorCount) ->
                major != minor && majorCount >= minorCount && searchPhrasesMatch(minorWords, major.split(' '))
            }.maxWithOrNull(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { -it.key.length })?.let { (major, majorCount) ->
                // On a tie only the shorter spelling wins, so two spellings never swap with each other.
                if (majorCount > minorCount || major.length < minor.length) {
                    out[minor] = spellings.getValue(major).maxBy { (_, count) -> count }.key
                }
            }
        }
        return out
    }

    private fun respell(track: RemoteTrack, respelled: Map<String, String>): RemoteTrack {
        if (respelled.isEmpty() || track.namedByCatalog) return track
        val lead = track.artist?.let(ArtistCredit::primary)?.trim().orEmpty()
        val spelling = respelled[key(lead)] ?: return track
        return track.copy(artist = track.artist.orEmpty().replaceFirst(lead, spelling))
    }

    private fun spelled(credit: String, artists: Map<String, Map<String, Int>>): String =
        artists[key(credit)]?.maxByOrNull { (_, count) -> count }?.key ?: credit

    private fun segmentsOf(credit: String): List<String> = credit.split(SEGMENT).map(String::trim).filter(String::isNotEmpty)

    private fun titleKey(title: String): String = key(title.replace(BRACKETED, " "))

    private fun key(text: String): String = searchFold(text.lowercase().replace('\'', ' ').replace('’', ' ')).replace(NON_WORD, " ").trim()

    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val WORD = Regex("[\\p{L}\\p{N}']+")
    private val CONNECTORS = setOf("by", "from", "with", "x", "ft", "feat", "vs", "and", "the", "a")
    private val MULTISPACE = Regex("\\s+")
    private val BRACKETED = Regex("[(\\[{][^)\\]}]*[)\\]}]")
    private val SEGMENT = Regex("\\s+[|/]\\s+")
    private val LABEL_WORDS = Regex("\\b(soundtrack|ost|records|recordings|music|official|extended|topic|label)\\b", RegexOption.IGNORE_CASE)
    private const val NAME_MAX_WORDS = 4
    private val VERSION_TAIL = Regex(
        "((\\s*[|•]\\s*|\\s+)(sped\\s*up|speed\\s*up|slowed|reverb|nightcore|daycore|remix|bootleg|edit|extended|loop(?:ed)?|\\+|&))+$",
        RegexOption.IGNORE_CASE,
    )
    private const val MIN_ROWS = 4
    private const val MIN_AGREEMENT = 2
    private const val CONTEXT_MIN_WORDS = 2
}

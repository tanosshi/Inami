package com.tanos.inami.common

object LyricsFileMatching {

    fun bestMatch(
        candidates: List<String>,
        title: String,
        artist: String?,
        audioFileName: String?,
    ): String? = candidates
        .mapNotNull { name -> score(name, title, artist, audioFileName)?.let { name to it } }
        .maxByOrNull { it.second }
        ?.takeIf { it.second >= MinimumScore }
        ?.first

    fun score(candidateFileName: String, title: String, artist: String?, audioFileName: String?): Float? {
        val candidateName = baseName(candidateFileName)
        val candidateForms = forms(candidateName)
        val targetForms = listOfNotNull(title, audioFileName?.let(::baseName)).flatMap(::forms)
        if (candidateForms.isEmpty() || targetForms.isEmpty()) return null
        val artistTokens = tokens(artist?.let(TrackMatching::normalize).orEmpty()).filter { it.length > 1 }.toSet()
        var best: Float? = null
        for (candidate in candidateForms) {
            for (target in targetForms) {
                val score = titleScore(candidate.text, target.text, artistTokens) ?: continue
                // A stripped leading number is only a guess at a track number, so an intact name wins ties.
                val adjusted = score - if (candidate.numberStripped || target.numberStripped) StrippedNumberPenalty else 0f
                if (best == null || adjusted > best) best = adjusted
            }
        }
        val mentionsArtist = artistTokens.isNotEmpty() &&
            tokens(TrackMatching.normalize(candidateName)).any { it in artistTokens }
        return best?.plus(if (mentionsArtist) ArtistBonus else 0f)
    }

    private fun titleScore(candidate: String, target: String, artistTokens: Set<String>): Float? {
        if (TrackMatching.variantsIn(target) != TrackMatching.variantsIn(candidate)) return null
        val candidateCore = TrackMatching.coreTitle(candidate, artistTokens)
        val targetCore = TrackMatching.coreTitle(target, artistTokens)
        if (candidateCore.isBlank() || targetCore.isBlank()) return null
        return when {
            targetCore == candidateCore -> 1f
            compact(targetCore) == compact(candidateCore) -> 0.95f
            else -> overlap(targetCore, candidateCore).takeIf { it >= MinimumOverlap }?.times(0.8f)
        }
    }

    private class Form(val text: String, val numberStripped: Boolean)

    private fun forms(name: String): List<Form> {
        val intact = TrackMatching.normalize(clean(name))
        val stripped = TrackMatching.normalize(clean(name.replace(TrackNumberPrefix, "")))
        return buildList {
            if (intact.isNotBlank()) add(Form(intact, numberStripped = false))
            if (stripped.isNotBlank() && stripped != intact) add(Form(stripped, numberStripped = true))
        }
    }

    private fun baseName(fileName: String): String = fileName.substringAfterLast('/').substringBeforeLast('.')

    private fun clean(name: String): String = name
        .replace('_', ' ')
        .replace(LyricWords, " ")
        .replace(EmptyBrackets, " ")
        .replace(Whitespace, " ")
        .trim()

    private fun tokens(value: String): List<String> = value.split(NonWord).filter(String::isNotBlank)

    private fun compact(value: String): String = value.filter(Char::isLetterOrDigit)

    private fun overlap(a: String, b: String): Float {
        val left = tokens(a).toSet()
        val right = tokens(b).toSet()
        if (left.isEmpty() || right.isEmpty()) return 0f
        return left.intersect(right).size.toFloat() / maxOf(left.size, right.size)
    }

    private val TrackNumberPrefix = Regex("^\\s*(?:(?:cd|disc)\\s*\\d+\\s*[-._]\\s*)?\\d{1,3}\\s*(?:[-._)]\\s*|\\s+)")
    private val LyricWords = Regex(
        "[\\(\\[\\{]?\\b(?:synced\\s+)?(?:lyrics?|lrc|subtitles?)\\b[\\)\\]\\}]?",
        RegexOption.IGNORE_CASE,
    )
    private val EmptyBrackets = Regex("[\\(\\[\\{]\\s*[\\)\\]\\}]")
    private val Whitespace = Regex("\\s+")
    private val NonWord = Regex("[^\\p{L}\\p{N}']+")

    private const val MinimumScore = 0.75f
    private const val MinimumOverlap = 0.75f
    private const val StrippedNumberPenalty = 0.02f
    private const val ArtistBonus = 0.05f
}

package com.tanos.inami.feature.shell.settings


private val suggestedSettings = listOf(
    SettingsCategory.PERSONALIZATION to SettingsCategory.PERSONALIZATION.title,
    SettingsCategory.PLAYBACK to "Sleep timer",
    SettingsCategory.LIBRARY to "Music folders",
    SettingsCategory.LYRICS to SettingsCategory.LYRICS.title,
)

private class SearchableSetting(val entry: SettingsSearchEntry, val order: Int) {
    val title = normalizeSearchText(entry.title)
    val description = normalizeSearchText(entry.description)
    val section = normalizeSearchText(entry.category.title)
    private val namedAliases = (settingsSearchAliases[entry.id].orEmpty() + entry.aliases).map(::normalizeSearchText)
    val aliases = namedAliases.joinToString(" ")
    val titleTokens = title.split(' ')
    val tokens = "$title $description $section $aliases".split(' ').filter { it.isNotBlank() }.distinct()

    fun isCalled(query: String) = query in namedAliases
}

private val searchableSettings by lazy(LazyThreadSafetyMode.PUBLICATION) {
    settingsSearchEntries.mapIndexed { index, entry -> SearchableSetting(entry, index) }
}

private class SettingsMatch(val setting: SearchableSetting, val titleRank: Int, val score: Int)

/** [isAvailable] runs before the list is cut to [maxResults], so hidden settings never push visible ones out. */
internal fun searchSettings(
    query: String,
    maxResults: Int = 10,
    isAvailable: (SettingsSearchEntry) -> Boolean = { true },
): List<SettingsSearchEntry> {
    if (query.isBlank()) {
        return suggestedSettings.mapNotNull { (category, title) ->
            settingsSearchEntries.firstOrNull { it.category == category && it.title == title }
        }.filter(isAvailable)
    }

    val normalizedQuery = normalizeSearchText(query)
    val queryTokens = normalizedQuery.split(' ').filter { it.isNotBlank() }
    if (queryTokens.isEmpty()) return emptyList()
    val candidates = searchableSettings.filter { isAvailable(it.entry) }
    // Typos are only guessed when nothing contains the words as they were typed.
    val direct = candidates.matching(normalizedQuery, queryTokens, ::literalTokenScore)
        .ifEmpty { candidates.matching(normalizedQuery, queryTokens, ::fuzzyTokenScore) }
    if (direct.isEmpty()) return emptyList()

    val relatedPages = direct.take(MAX_RELATED_PAGES).mapTo(mutableSetOf()) { it.category }
    val related = candidates.map { it.entry }.filter { it.category in relatedPages }
    return (direct + related).distinctBy { it.key }.take(maxResults)
}

private fun List<SearchableSetting>.matching(
    query: String,
    queryTokens: List<String>,
    tokenScore: (String, String) -> Int,
): List<SettingsSearchEntry> = mapNotNull { setting ->
    val scores = queryTokens.map { token -> setting.tokens.maxOf { tokenScore(token, it) } }
    if (scores.any { it < MINIMUM_TOKEN_SCORE }) return@mapNotNull null
    val phraseBoost = when {
        setting.title.contains(query) -> 80
        setting.description.contains(query) -> 40
        setting.aliases.contains(query) -> 30
        setting.section.contains(query) -> 20
        else -> 0
    }
    SettingsMatch(setting, setting.titleRank(query, queryTokens, tokenScore), scores.sum() + phraseBoost)
}.sortedWith(
    compareByDescending<SettingsMatch> { it.titleRank }.thenByDescending { it.score }.thenBy { it.setting.order },
).map { it.setting.entry }

private fun SearchableSetting.titleRank(
    query: String,
    queryTokens: List<String>,
    tokenScore: (String, String) -> Int,
): Int = when {
    title == query -> 4
    title.startsWith(query) || isCalled(query) -> 3
    " $title".contains(" $query") -> 2
    queryTokens.any { token -> titleTokens.none { tokenScore(token, it) >= MINIMUM_TOKEN_SCORE } } -> 0
    // The whole title is one typo away.
    titleTokens.size == queryTokens.size -> 2
    else -> 1
}

internal fun normalizeSearchText(value: String): String = buildString(value.length) {
    var previousWasSpace = true
    value.lowercase().forEach { character ->
        when {
            character.isLetterOrDigit() -> {
                append(character)
                previousWasSpace = false
            }
            !previousWasSpace -> {
                append(' ')
                previousWasSpace = true
            }
        }
    }
}.trim()

private fun literalTokenScore(query: String, candidate: String): Int = when {
    query == candidate -> 100
    candidate.startsWith(query) -> 90
    candidate.length >= 4 && query.startsWith(candidate) && query.length - candidate.length <= 2 -> 85
    query.length >= 3 && candidate.contains(query) -> 80
    else -> 0
}

private fun fuzzyTokenScore(query: String, candidate: String): Int {
    val literal = literalTokenScore(query, candidate)
    if (literal > 0) return literal
    val distance = levenshteinDistance(query, candidate)
    val allowedDistance = when {
        query.length <= 4 -> 1
        query.length <= 8 -> 2
        else -> 3
    }
    return if (distance <= allowedDistance) 75 - (distance * 8) else 0
}

private fun levenshteinDistance(left: String, right: String): Int {
    if (left == right) return 0
    if (left.isEmpty()) return right.length
    if (right.isEmpty()) return left.length
    var previous = IntArray(right.length + 1) { it }
    var current = IntArray(right.length + 1)
    left.forEachIndexed { leftIndex, leftCharacter ->
        current[0] = leftIndex + 1
        right.forEachIndexed { rightIndex, rightCharacter ->
            current[rightIndex + 1] = minOf(
                current[rightIndex] + 1,
                previous[rightIndex + 1] + 1,
                previous[rightIndex] + if (leftCharacter == rightCharacter) 0 else 1,
            )
        }
        val swap = previous
        previous = current
        current = swap
    }
    return previous[right.length]
}

private const val MINIMUM_TOKEN_SCORE = 67
private const val MAX_RELATED_PAGES = 2

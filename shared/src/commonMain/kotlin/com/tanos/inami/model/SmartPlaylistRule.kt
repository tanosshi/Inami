package com.tanos.inami.model

enum class RuleField {
    GENRE,
    PLAY_COUNT,
    DATE_ADDED,
    RATING,
    ARTIST,
    YEAR,
    LAST_PLAYED,
}

enum class RuleOp {
    EQ,
    NEQ,
    CONTAINS,
    GT,
    LT,
    BETWEEN,
    IN_LAST_DAYS,
}

enum class RuleCombine {
    ALL,
    ANY,
}

data class SmartPlaylistRule(
    val field: RuleField,
    val op: RuleOp,
    val values: List<String>,
)

data class SmartPlaylistRuleSet(
    val combine: RuleCombine,
    val rules: List<SmartPlaylistRule>,
    val limit: Int? = null,
    val sortOrder: SortOrder = SortOrder.TITLE_ASC,
)

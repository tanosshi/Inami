package com.tanos.inami.model

enum class RuleField {
    GENRE,
    PLAY_COUNT,
    DATE_ADDED,

    /** Kept so saved rules still decode. Songs carry no rating, so the rule matches nothing and isn't offered. */
    RATING,
    ARTIST,
    YEAR,
    LAST_PLAYED,
    ;

    val supportedOps: List<RuleOp>
        get() = when (this) {
            GENRE, ARTIST -> TEXT_OPS
            PLAY_COUNT, YEAR -> NUMBER_OPS
            DATE_ADDED, LAST_PLAYED -> AGE_OPS
            RATING -> emptyList()
        }

    val isSupported: Boolean
        get() = supportedOps.isNotEmpty()

    /** Values are a day count: IN_LAST_DAYS (and legacy LT) means within N days, GT means more than N days ago. */
    val isAge: Boolean
        get() = this == DATE_ADDED || this == LAST_PLAYED
}

private val TEXT_OPS = listOf(RuleOp.CONTAINS, RuleOp.EQ, RuleOp.NEQ)
private val NUMBER_OPS = listOf(RuleOp.EQ, RuleOp.NEQ, RuleOp.GT, RuleOp.LT, RuleOp.BETWEEN)
private val AGE_OPS = listOf(RuleOp.IN_LAST_DAYS, RuleOp.GT)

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

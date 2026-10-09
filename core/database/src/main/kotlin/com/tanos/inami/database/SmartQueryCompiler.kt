package com.tanos.inami.database

import androidx.room.RoomRawQuery
import com.tanos.inami.model.RuleCombine
import com.tanos.inami.model.RuleField
import com.tanos.inami.model.RuleOp
import com.tanos.inami.model.SmartPlaylistRule
import com.tanos.inami.model.SmartPlaylistRuleSet
import com.tanos.inami.model.SortOrder

object SmartQueryCompiler {

    fun compile(ruleSet: SmartPlaylistRuleSet): RoomRawQuery {
        val args = mutableListOf<Any?>()
        val predicates = ruleSet.rules.mapNotNull { compileRule(it, args) }

        val where = buildString {
            append("songs.isDeleted = 0")
            if (predicates.isNotEmpty()) {
                val joiner = if (ruleSet.combine == RuleCombine.ALL) " AND " else " OR "
                append(" AND (")
                append(predicates.joinToString(joiner))
                append(")")
            }
        }

        val sql = buildString {
            append("SELECT songs.* FROM songs WHERE ")
            append(where)
            append(" ORDER BY ")
            append(orderByClause(ruleSet.sortOrder))
            ruleSet.limit?.let { limit ->
                append(" LIMIT ")
                append(limit.coerceAtLeast(0))
            }
        }

        return roomRawQuery(sql, args)
    }

    private fun compileRule(rule: SmartPlaylistRule, args: MutableList<Any?>): String? {
        if (rule.values.isEmpty() && rule.op != RuleOp.IN_LAST_DAYS) return null

        return when (rule.field) {
            RuleField.GENRE -> genrePredicate(rule, args)
            RuleField.ARTIST -> textPredicate("songs.artist", rule, args)
            RuleField.YEAR -> numericPredicate("songs.year", rule, args) { it.toIntOrNull() }
            RuleField.DATE_ADDED -> numericPredicate("songs.dateAddedSec", rule, args) { it.toLongOrNull() }
            RuleField.PLAY_COUNT -> aggregatePredicate(PLAY_COUNT_SUBQUERY, rule, args) { it.toIntOrNull() }
            RuleField.LAST_PLAYED -> lastPlayedPredicate(rule, args)
            RuleField.RATING -> null // No rating column in the canonical schema yet; skip gracefully.
        }
    }

    private fun genrePredicate(rule: SmartPlaylistRule, args: MutableList<Any?>): String {
        val exists =
            "EXISTS (SELECT 1 FROM song_genres sg JOIN genres g ON g.id = sg.genreId " +
                "WHERE sg.songId = songs.id AND %s)"
        return when (rule.op) {
            RuleOp.EQ -> {
                args += rule.values.first()
                exists.format("g.name = ?")
            }
            RuleOp.NEQ -> {
                args += rule.values.first()
                "NOT " + exists.format("g.name = ?")
            }
            RuleOp.CONTAINS -> {
                args += "%${rule.values.first()}%"
                exists.format("g.name LIKE ?")
            }
            else -> {
                args += rule.values.first()
                exists.format("g.name = ?")
            }
        }
    }

    private fun textPredicate(column: String, rule: SmartPlaylistRule, args: MutableList<Any?>): String =
        when (rule.op) {
            RuleOp.EQ -> {
                args += rule.values.first()
                "$column = ?"
            }
            RuleOp.NEQ -> {
                args += rule.values.first()
                "$column <> ?"
            }
            else -> { // CONTAINS and any text-ish fallback
                args += "%${rule.values.first()}%"
                "$column LIKE ?"
            }
        }

    private fun numericPredicate(
        column: String,
        rule: SmartPlaylistRule,
        args: MutableList<Any?>,
        parse: (String) -> Number?,
    ): String? {
        return when (rule.op) {
            RuleOp.EQ -> simpleNumeric(column, "=", rule.values.first(), args, parse)
            RuleOp.NEQ -> simpleNumeric(column, "<>", rule.values.first(), args, parse)
            RuleOp.GT -> simpleNumeric(column, ">", rule.values.first(), args, parse)
            RuleOp.LT -> simpleNumeric(column, "<", rule.values.first(), args, parse)
            RuleOp.BETWEEN -> {
                if (rule.values.size < 2) return null
                val lo = parse(rule.values[0]) ?: return null
                val hi = parse(rule.values[1]) ?: return null
                args += lo
                args += hi
                "$column BETWEEN ? AND ?"
            }
            RuleOp.IN_LAST_DAYS -> {
                val days = rule.values.firstOrNull()?.toLongOrNull() ?: return null
                args += days * SECONDS_PER_DAY
                "$column >= (strftime('%s','now') - ?)"
            }
            RuleOp.CONTAINS -> null // not meaningful for numeric columns
        }
    }

    private fun simpleNumeric(
        column: String,
        sqlOp: String,
        raw: String,
        args: MutableList<Any?>,
        parse: (String) -> Number?,
    ): String? {
        val value = parse(raw) ?: return null
        args += value
        return "$column $sqlOp ?"
    }

    private fun aggregatePredicate(
        subquery: String,
        rule: SmartPlaylistRule,
        args: MutableList<Any?>,
        parse: (String) -> Number?,
    ): String? {
        return when (rule.op) {
            RuleOp.EQ -> simpleNumeric("($subquery)", "=", rule.values.first(), args, parse)
            RuleOp.NEQ -> simpleNumeric("($subquery)", "<>", rule.values.first(), args, parse)
            RuleOp.GT -> simpleNumeric("($subquery)", ">", rule.values.first(), args, parse)
            RuleOp.LT -> simpleNumeric("($subquery)", "<", rule.values.first(), args, parse)
            RuleOp.BETWEEN -> {
                if (rule.values.size < 2) return null
                val lo = parse(rule.values[0]) ?: return null
                val hi = parse(rule.values[1]) ?: return null
                args += lo
                args += hi
                "($subquery) BETWEEN ? AND ?"
            }
            else -> null
        }
    }

    private fun lastPlayedPredicate(rule: SmartPlaylistRule, args: MutableList<Any?>): String? {
        return when (rule.op) {
            RuleOp.IN_LAST_DAYS -> {
                val days = rule.values.firstOrNull()?.toLongOrNull() ?: return null
                args += days * SECONDS_PER_DAY
                "($LAST_PLAYED_SUBQUERY) >= (strftime('%s','now') - ?)"
            }
            RuleOp.GT, RuleOp.LT, RuleOp.EQ, RuleOp.NEQ ->
                aggregatePredicate(LAST_PLAYED_SUBQUERY, rule, args) { it.toLongOrNull() }
            else -> null
        }
    }

    private fun orderByClause(sortOrder: SortOrder): String = when (sortOrder) {
        SortOrder.TITLE_ASC -> "songs.title COLLATE NOCASE ASC"
        SortOrder.TITLE_DESC -> "songs.title COLLATE NOCASE DESC"
        SortOrder.ARTIST_ASC -> "songs.artist COLLATE NOCASE ASC"
        SortOrder.ARTIST_DESC -> "songs.artist COLLATE NOCASE DESC"
        SortOrder.ALBUM_ASC -> "songs.album COLLATE NOCASE ASC"
        SortOrder.ALBUM_DESC -> "songs.album COLLATE NOCASE DESC"
        SortOrder.DATE_ADDED_DESC -> "songs.dateAddedSec DESC"
        SortOrder.DATE_ADDED_ASC -> "songs.dateAddedSec ASC"
        SortOrder.YEAR_DESC -> "songs.year DESC"
        SortOrder.YEAR_ASC -> "songs.year ASC"
        SortOrder.DURATION_ASC -> "songs.durationMs ASC"
        SortOrder.DURATION_DESC -> "songs.durationMs DESC"
        SortOrder.TRACK_NUMBER_ASC -> "songs.trackNumber ASC"
        SortOrder.TRACK_NUMBER_DESC -> "songs.trackNumber DESC"
        SortOrder.FILE_SIZE_ASC -> "songs.sizeBytes ASC"
        SortOrder.FILE_SIZE_DESC -> "songs.sizeBytes DESC"
        SortOrder.PLAY_COUNT_ASC -> "($PLAY_COUNT_SUBQUERY) ASC"
        SortOrder.PLAY_COUNT_DESC -> "($PLAY_COUNT_SUBQUERY) DESC"
        SortOrder.LAST_PLAYED_ASC -> "($LAST_PLAYED_SUBQUERY) ASC"
        SortOrder.LAST_PLAYED_DESC -> "($LAST_PLAYED_SUBQUERY) DESC"
        SortOrder.SHUFFLED -> "RANDOM()"
        SortOrder.USUALLY_PLAYED_NOW ->
            "${ListeningHabitsSql.timeAffinity("songs.id", ListeningHabitsSql.Moment.live, skipAware = false)} DESC"
        SortOrder.SKIP_RATE_ASC -> ListeningHabitsSql.orderBySkipRate("songs.id", ascending = true)
        SortOrder.SKIP_RATE_DESC -> ListeningHabitsSql.orderBySkipRate("songs.id", ascending = false)
    }

    private const val SECONDS_PER_DAY = 86_400L
    private const val PLAY_COUNT_SUBQUERY =
        "SELECT COUNT(*) FROM play_events pe WHERE pe.songId = songs.id AND pe.completed = 1"
    private const val LAST_PLAYED_SUBQUERY =
        "SELECT COALESCE(MAX(pe.playedAtSec), 0) FROM play_events pe WHERE pe.songId = songs.id"
}

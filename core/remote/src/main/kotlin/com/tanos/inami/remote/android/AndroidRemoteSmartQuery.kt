package com.tanos.inami.remote.android

import androidx.room.RoomRawQuery
import com.tanos.inami.database.ListeningHabitsSql
import com.tanos.inami.database.roomRawQuery
import com.tanos.inami.model.RuleCombine
import com.tanos.inami.model.RuleField
import com.tanos.inami.model.RuleOp
import com.tanos.inami.model.SmartPlaylistRule
import com.tanos.inami.model.SmartPlaylistRuleSet
import com.tanos.inami.model.SortOrder

internal object AndroidRemoteSmartQuery {

    private const val PLAY_COUNT_SUBQUERY =
        "(SELECT COUNT(*) FROM play_events pe WHERE pe.songId = songs.id AND pe.completed = 1)"
    private const val LAST_PLAYED_SUBQUERY =
        "(SELECT COALESCE(MAX(pe.playedAtSec), 0) FROM play_events pe WHERE pe.songId = songs.id)"
    private const val MATCH_NOTHING = "0"
    private const val SECONDS_PER_DAY = 86_400L
    private const val MAX_DAYS = 36_500L

    fun compile(ruleSet: SmartPlaylistRuleSet): RoomRawQuery {
        val args = mutableListOf<Any?>()
        val predicates = ruleSet.rules.mapNotNull { compileRule(it, args) }

        val where = when {
            predicates.isEmpty() -> "1 = 1"
            ruleSet.combine == RuleCombine.ALL -> predicates.joinToString(" AND ") { "($it)" }
            else -> predicates.joinToString(" OR ") { "($it)" }
        }

        val sql = buildString {
            append("SELECT songs.* FROM songs WHERE songs.isDeleted=0 AND (")
            append(where)
            append(") ORDER BY ")
            append(orderBy(ruleSet.sortOrder))
            ruleSet.limit?.let {
                append(" LIMIT ?")
                args += it
            }
        }
        return roomRawQuery(sql, args)
    }

    private fun compileRule(rule: SmartPlaylistRule, args: MutableList<Any?>): String? {
        val first = rule.values.getOrNull(0)
        val second = rule.values.getOrNull(1)
        return when (rule.field) {
            RuleField.GENRE -> {
                val value = first ?: return null
                when (rule.op) {
                    RuleOp.EQ, RuleOp.CONTAINS -> {
                        args += "%$value%"
                        "EXISTS (SELECT 1 FROM metadata_cache mc WHERE mc.songId = songs.id AND mc.genres LIKE ?)"
                    }
                    RuleOp.NEQ -> {
                        args += "%$value%"
                        "NOT EXISTS (SELECT 1 FROM metadata_cache mc WHERE mc.songId = songs.id AND mc.genres LIKE ?)"
                    }
                    else -> null
                }
            }

            RuleField.ARTIST -> textPredicate("songs.artist", rule.op, first, args)
            RuleField.YEAR -> numericPredicate("songs.year", rule.op, first, second, args)
            RuleField.PLAY_COUNT -> numericPredicate(PLAY_COUNT_SUBQUERY, rule.op, first, second, args)
            RuleField.DATE_ADDED -> agePredicate("songs.dateAddedSec", rule.op, first, args)
            RuleField.LAST_PLAYED -> agePredicate(LAST_PLAYED_SUBQUERY, rule.op, first, args)
            RuleField.RATING -> MATCH_NOTHING
        }
    }

    private fun textPredicate(
        column: String,
        op: RuleOp,
        value: String?,
        args: MutableList<Any?>,
    ): String? {
        value ?: return null
        return when (op) {
            RuleOp.EQ -> { args += value; "$column = ? COLLATE NOCASE" }
            RuleOp.NEQ -> { args += value; "$column <> ? COLLATE NOCASE" }
            RuleOp.CONTAINS -> { args += "%$value%"; "$column LIKE ? COLLATE NOCASE" }
            else -> null
        }
    }

    private fun numericPredicate(
        expr: String,
        op: RuleOp,
        first: String?,
        second: String?,
        args: MutableList<Any?>,
    ): String? {
        val a = first?.toLongOrNull()
        return when (op) {
            RuleOp.EQ -> { a ?: return null; args += a; "$expr = ?" }
            RuleOp.NEQ -> { a ?: return null; args += a; "$expr <> ?" }
            RuleOp.GT -> { a ?: return null; args += a; "$expr > ?" }
            RuleOp.LT -> { a ?: return null; args += a; "$expr < ?" }
            RuleOp.BETWEEN -> {
                val b = second?.toLongOrNull()
                if (a == null || b == null) return null
                args += a; args += b
                "$expr BETWEEN ? AND ?"
            }
            else -> null
        }
    }

    private fun agePredicate(expr: String, op: RuleOp, value: String?, args: MutableList<Any?>): String? {
        val comparison = when (op) {
            RuleOp.IN_LAST_DAYS, RuleOp.LT -> ">="
            RuleOp.GT -> "<"
            else -> return null
        }
        val days = value?.toLongOrNull()?.takeIf { it >= 0 }?.coerceAtMost(MAX_DAYS) ?: return null
        args += System.currentTimeMillis() / 1000L - days * SECONDS_PER_DAY
        return "$expr $comparison ?"
    }

    private fun orderBy(sortOrder: SortOrder): String = when (sortOrder) {
        SortOrder.TITLE_ASC -> "songs.title COLLATE NOCASE ASC"
        SortOrder.TITLE_DESC -> "songs.title COLLATE NOCASE DESC"
        SortOrder.ARTIST_ASC -> "songs.artist COLLATE NOCASE ASC"
        SortOrder.ARTIST_DESC -> "songs.artist COLLATE NOCASE DESC"
        SortOrder.ALBUM_ASC -> "songs.album COLLATE NOCASE ASC"
        SortOrder.ALBUM_DESC -> "songs.album COLLATE NOCASE DESC"
        SortOrder.YEAR_ASC -> "songs.year ASC"
        SortOrder.YEAR_DESC -> "songs.year DESC"
        SortOrder.DURATION_ASC -> "songs.durationMs ASC"
        SortOrder.DURATION_DESC -> "songs.durationMs DESC"
        SortOrder.TRACK_NUMBER_ASC -> "songs.trackNumber ASC"
        SortOrder.TRACK_NUMBER_DESC -> "songs.trackNumber DESC"
        SortOrder.FILE_SIZE_ASC -> "songs.sizeBytes ASC"
        SortOrder.FILE_SIZE_DESC -> "songs.sizeBytes DESC"
        SortOrder.PLAY_COUNT_ASC -> "$PLAY_COUNT_SUBQUERY ASC"
        SortOrder.PLAY_COUNT_DESC -> "$PLAY_COUNT_SUBQUERY DESC"
        SortOrder.LAST_PLAYED_ASC -> "$LAST_PLAYED_SUBQUERY ASC"
        SortOrder.LAST_PLAYED_DESC -> "$LAST_PLAYED_SUBQUERY DESC"
        SortOrder.DATE_ADDED_DESC -> "songs.dateAddedSec DESC"
        SortOrder.DATE_ADDED_ASC -> "songs.dateAddedSec ASC"
        SortOrder.SHUFFLED -> "RANDOM()"
        SortOrder.USUALLY_PLAYED_NOW ->
            "${ListeningHabitsSql.timeAffinity("songs.id", ListeningHabitsSql.Moment.live, skipAware = false)} DESC"
        SortOrder.SKIP_RATE_ASC -> ListeningHabitsSql.orderBySkipRate("songs.id", ascending = true)
        SortOrder.SKIP_RATE_DESC -> ListeningHabitsSql.orderBySkipRate("songs.id", ascending = false)
    }
}

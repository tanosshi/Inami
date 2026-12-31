package com.tanos.inami.data.servers

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Plays of songs from the person's own servers that couldn't be reported yet. The next report that works takes them along. */
@Singleton
internal class UnsentServerPlays @Inject constructor(@ApplicationContext context: Context) {
    data class Play(val songUri: String, val playedAtSec: Long)

    private val preferences by lazy { context.getSharedPreferences("server_plays_unsent", Context.MODE_PRIVATE) }

    fun all(): List<Play> = saved().mapNotNull { entry ->
        entry.substringBefore(SEPARATOR).toLongOrNull()?.let { Play(entry.substringAfter(SEPARATOR), it) }
    }.sortedBy(Play::playedAtSec)

    @Synchronized
    fun add(play: Play) {
        val kept = (all() + play).takeLast(MAX_PLAYS)
        write(kept.mapTo(HashSet()) { it.encoded() })
    }

    @Synchronized
    fun remove(play: Play) = write(saved() - play.encoded())

    private fun saved(): Set<String> = preferences.getStringSet(KEY, emptySet()).orEmpty()

    private fun write(entries: Set<String>) = preferences.edit().putStringSet(KEY, entries).apply()

    private fun Play.encoded() = "$playedAtSec$SEPARATOR$songUri"

    private companion object {
        const val KEY = "plays"
        const val SEPARATOR = ' '
        const val MAX_PLAYS = 1_000
    }
}

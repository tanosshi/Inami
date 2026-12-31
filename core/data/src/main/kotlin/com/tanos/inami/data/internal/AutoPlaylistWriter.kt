package com.tanos.inami.data.internal

import android.content.SharedPreferences
import androidx.core.content.edit
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.PlaylistEntity
import kotlinx.coroutines.flow.firstOrNull

/** Creates, updates and drops the playlists Inami fills by itself, without losing what the user changed in them. */
internal class AutoPlaylistWriter(
    private val prefs: SharedPreferences,
    private val playlistDao: PlaylistDao,
) {
    /** What an earlier version stored about a playlist, for lists written before edits were tracked. */
    class Stored(val songCount: Int, val updatedAtMs: Long?)

    class Result(val playlistId: Long?, val songIds: List<Long>, val offered: Int, val edited: Boolean)

    /** Songs Inami put in the playlist, so the caller can look up what it needs to judge them. */
    fun writtenSongs(key: String): List<Long> = decode(prefs.getString(keyWritten(key), null))

    /** [rank] gets the songs the user took out, so others can take their places. */
    suspend fun sync(
        key: String,
        playlistId: Long?,
        name: String,
        limit: Int,
        stored: Stored,
        isLeftOut: (Long) -> Boolean = { false },
        rank: (removed: Set<Long>) -> List<Long>,
    ): Result {
        repeat(MAX_ATTEMPTS) {
            val existing = playlistId?.let { playlistDao.observePlaylist(it).firstOrNull() }
            val current = existing?.let { playlistDao.playlistSongIds(it.id) }.orEmpty()
            val track = existing?.let { trackOf(key, it.id, current, stored) } ?: AutoPlaylistTrack()
            val ranked = rank(track.removed)
            when (val plan = planAutoPlaylist(current, track, ranked, limit, isLeftOut)) {
                AutoPlaylistPlan.Drop -> if (existing == null || playlistDao.deletePlaylistIfUnchanged(existing, current)) {
                    forget(key)
                    return Result(null, emptyList(), ranked.size, edited = false)
                }
                is AutoPlaylistPlan.Write -> {
                    val id = existing?.id ?: playlistDao.insertPlaylist(
                        PlaylistEntity(name = name, createdAtSec = System.currentTimeMillis() / 1_000L),
                    )
                    if (playlistDao.replaceMembersIfUnchanged(id, current, plan.songIds)) {
                        prefs.edit {
                            putString(keyWritten(key), plan.track.written.joinToString(SEPARATOR))
                            putString(keyRemoved(key), plan.track.removed.joinToString(SEPARATOR))
                            putBoolean(keyEdited(key), plan.track.edited)
                        }
                        return Result(id, plan.songIds, ranked.size, plan.track.edited)
                    }
                }
            }
        }
        error("The playlist kept changing while it was updated")
    }

    fun forget(key: String) = prefs.edit {
        remove(keyWritten(key))
        remove(keyRemoved(key))
        remove(keyEdited(key))
    }

    private suspend fun trackOf(key: String, playlistId: Long, current: List<Long>, stored: Stored): AutoPlaylistTrack {
        val online = playlistDao.onlineItems(playlistId)
        val linked = playlistDao.youtubeMusicLink(playlistId) != null
        val written = prefs.getString(keyWritten(key), null)
        if (written == null) {
            // Written before edits were tracked: only songs added since that refresh, or a shorter list, show an edit.
            fun isNewer(addedAtSec: Long) = stored.updatedAtMs != null && addedAtSec * 1_000L > stored.updatedAtMs
            val (newer, older) = playlistDao.playlistMembers(playlistId).partition { isNewer(it.addedAtSec) }
            return AutoPlaylistTrack(
                written = older.map { it.songId },
                edited = linked || newer.isNotEmpty() || older.size < stored.songCount || online.any { isNewer(it.addedAtSec) },
            )
        }
        val before = AutoPlaylistTrack(
            written = decode(written),
            removed = decode(prefs.getString(keyRemoved(key), null)).toSet(),
            edited = prefs.getBoolean(keyEdited(key), false),
        )
        val missing = before.written - current.toSet()
        val inLibrary = if (missing.isEmpty()) emptySet() else missing.chunked(MAX_BINDS).flatMapTo(HashSet()) { playlistDao.songIdsInLibrary(it) }
        return before.afterEdits(current, inLibrary, hasOnlineSongs = linked || online.isNotEmpty())
    }

    private fun decode(ids: String?): List<Long> = ids?.split(SEPARATOR)?.mapNotNull(String::toLongOrNull).orEmpty()

    private fun keyWritten(key: String) = "${key}_written"
    private fun keyRemoved(key: String) = "${key}_removed"
    private fun keyEdited(key: String) = "${key}_edited"

    private companion object {
        const val SEPARATOR = ","
        const val MAX_ATTEMPTS = 5
        const val MAX_BINDS = 900
    }
}

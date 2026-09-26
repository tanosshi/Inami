package com.tanos.inami.remote.host

import com.tanos.inami.database.SongDao
import com.tanos.inami.data.PlayerController
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Recycling and restoring host songs for a paired device (G08). Songs go to the same recycle bin the host's own
 * screens use, so the host's user can restore or empty it as usual. Unknown songs, and songs already in (or not
 * in) the bin, are skipped; the result lists only the songs that changed.
 */
open class RoomRemoteFileActions(
    private val songs: SongDao,
    private val player: PlayerController,
    private val playerDispatcher: CoroutineDispatcher,
    private val nowSec: () -> Long = { System.currentTimeMillis() / 1000 },
) : RemoteHostFileActions {
    override suspend fun recycle(songIds: List<String>): List<String> {
        val live = songs.liveIds(songIds.map(::remoteId).distinct())
        if (live.isEmpty()) return emptyList()
        songs.recycle(live, nowSec())
        withContext(playerDispatcher) { player.removeRecycledSongs(live.toSet()) }
        return live.map(Long::toString)
    }

    override suspend fun restore(songIds: List<String>): List<String> {
        val recycled = songs.recycledIds(songIds.map(::remoteId).distinct())
        if (recycled.isNotEmpty()) songs.restore(recycled)
        return recycled.map(Long::toString)
    }
}

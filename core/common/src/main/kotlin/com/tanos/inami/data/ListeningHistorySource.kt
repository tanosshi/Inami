package com.tanos.inami.data

import com.tanos.inami.model.HistorySongPlayCount
import com.tanos.inami.model.RecentPlay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The listening history of the library on screen: this phone's own, or another device's while its library is
 * shown (D12). Song IDs are that library's, so they open and play through the same switching repositories.
 */
interface ListeningHistorySource {
    fun observeRecentPlays(startSec: Long?, endSec: Long?, limit: Int): Flow<List<RecentPlay>>

    fun observeTopSongsInRange(startSec: Long?, endSec: Long?, limit: Int): Flow<List<HistorySongPlayCount>>

    /** True while this history belongs to another device, so this phone's own accounts must not mix into it. */
    val isOtherDevice: Flow<Boolean> get() = flowOf(false)
}

/** This phone's own history. */
class LocalListeningHistory(private val stats: PlayStatsRepository) : ListeningHistorySource {
    override fun observeRecentPlays(startSec: Long?, endSec: Long?, limit: Int) = stats.observeRecentPlays(startSec, endSec, limit)

    override fun observeTopSongsInRange(startSec: Long?, endSec: Long?, limit: Int) =
        stats.observeTopSongsInRange(startSec, endSec, limit)
}

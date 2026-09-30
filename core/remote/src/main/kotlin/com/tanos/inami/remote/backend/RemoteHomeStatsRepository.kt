package com.tanos.inami.remote.backend

import com.tanos.inami.data.HomeStats
import com.tanos.inami.data.HomeStatsRepository
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteStatsDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

/**
 * Home statistics are the host's own aggregates (FOCUS §46-47), shown only while the host shares
 * listening history; otherwise, or when the host denied statistics, the stats are empty.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RemoteHomeStatsRepository(private val context: RemoteBackendContext) : HomeStatsRepository {
    private val deviceId get() = context.deviceId
    private val dao get() = context.dao
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val state: StateFlow<HomeStats> =
        combine(context.capabilities.map { it.history }.distinctUntilChanged(), dao.stats(deviceId)) { history, row ->
            if (history) row?.payload?.let { RemoteDomainMapper.decode(RemoteStatsDto.serializer(), it) } else null
        }
            .mapLatest { stats -> stats?.let { toHomeStats(it) } ?: HomeStats() }
            .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HomeStats())

    override fun close() {
        scope.cancel()
    }

    suspend fun awaitClosed() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.join()
    }

    private suspend fun toHomeStats(stats: RemoteStatsDto): HomeStats {
        val artistIds = stats.artistPlayCounts.keys.toList().chunked(RemoteBackendContext.MAX_SQL_IDS)
            .flatMap { dao.artistIds(deviceId, it) }
            .associate { it.remoteId to it.cacheId }
        val genreNames: Map<String, String> = if (stats.genrePlayCounts.isEmpty()) {
            emptyMap()
        } else {
            val mapper = RemoteDomainMapper(deviceId)
            context.cache.observeCollection(deviceId, RemoteEntityType.GENRE).first()
                .mapNotNull { row -> mapper.genreDto(row)?.let { dto -> dto.name?.let { row.remoteId to it } } }
                .toMap()
        }
        return HomeStats(
            recentSongIds = context.songCacheIds(stats.recentSongIds),
            topSongIds = context.songCacheIds(stats.topSongIds),
            artistPlayCounts = stats.artistPlayCounts.mapNotNull { (id, count) -> artistIds[id]?.let { it to count.toIntCount() } }.toMap(),
            genrePlayCounts = stats.genrePlayCounts.mapNotNull { (id, count) -> genreNames[id]?.let { it to count.toIntCount() } }.toMap(),
        )
    }

    private fun Long.toIntCount(): Int = coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

package com.tanos.inami.remote.backend

import com.tanos.inami.data.ListeningHistorySource
import com.tanos.inami.model.HistorySongPlayCount
import com.tanos.inami.model.RecentPlay
import com.tanos.inami.model.Song
import com.tanos.inami.model.SortOrder
import com.tanos.inami.remote.cache.RemoteHistoryCacheEntity
import com.tanos.inami.remote.cache.RemoteSongCacheEntity
import com.tanos.inami.remote.cache.RemoteSongQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

/**
 * Another device's listening history, read from its cache mirror. Shown only while that device shares both
 * its history and its library; the songs carry this cache's IDs so they open and play like any browsed song.
 * All-time counts come from the host's own per-song counts; a picked day is counted from the mirrored plays.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RemoteListeningHistory(private val context: RemoteBackendContext) : ListeningHistorySource {
    private val deviceId get() = context.deviceId
    private val dao get() = context.dao
    private val mapper = RemoteDomainMapper(context.deviceId)

    override val isOtherDevice: Flow<Boolean> = flowOf(true)

    private fun shared(): Flow<Boolean> =
        combine(context.capabilities, context.transport.connectionState) { _, _ ->
            context.canShowShared { it.history && it.libraryBrowsing }
        }.distinctUntilChanged()

    private fun plays(startSec: Long?, endSec: Long?): Flow<List<RemoteHistoryCacheEntity>> =
        shared().flatMapLatest { allowed -> if (allowed) dao.history(deviceId, MAX_PLAYS) else flowOf(emptyList()) }
            .map { rows -> rows.filter { it.inRange(startSec, endSec) } }

    override fun observeRecentPlays(startSec: Long?, endSec: Long?, limit: Int): Flow<List<RecentPlay>> =
        plays(startSec, endSec).mapLatest { rows ->
            val recent = rows.take(limit.coerceAtLeast(0))
            val songs = songsByRemoteId(recent.map { it.songId })
            recent.mapNotNull { row ->
                val song = songs[row.songId] ?: return@mapNotNull null
                RecentPlay(
                    eventId = row.remoteId.toLongOrNull() ?: row.remoteId.hashCode().toLong(),
                    songId = song.id,
                    title = song.title,
                    artist = song.artist,
                    album = song.album,
                    artworkUri = song.artworkUri,
                    playedAtSec = row.playedAtMs / 1_000,
                )
            }
        }.flowOn(Dispatchers.Default)

    override fun observeTopSongsInRange(startSec: Long?, endSec: Long?, limit: Int): Flow<List<HistorySongPlayCount>> {
        if (startSec == null && endSec == null) return allTimeTop(limit)
        return plays(startSec, endSec).mapLatest { rows ->
            val counts = rows.groupBy { it.songId }
                .map { (songId, plays) -> Triple(songId, plays.size, plays.maxOf { it.playedAtMs }) }
                .sortedWith(compareByDescending<Triple<String, Int, Long>> { it.second }.thenByDescending { it.third })
                .take(limit.coerceAtLeast(0))
            val songs = songsByRemoteId(counts.map { it.first })
            counts.mapNotNull { (songId, count, lastMs) -> songs[songId]?.let { it.toPlayCount(count, lastMs) } }
        }.flowOn(Dispatchers.Default)
    }

    private fun allTimeTop(limit: Int): Flow<List<HistorySongPlayCount>> =
        shared().flatMapLatest { allowed ->
            if (!allowed) {
                flowOf(emptyList())
            } else {
                context.cache.observeSongs(deviceId, RemoteSongQuery(sort = SortOrder.PLAY_COUNT_DESC), limit.coerceIn(1, MAX_PLAYS))
                    .map { rows -> rows.filter { (it.playCount ?: 0) > 0 }.mapNotNull(::allTimeCount) }
            }
        }.flowOn(Dispatchers.Default)

    private fun allTimeCount(row: RemoteSongCacheEntity): HistorySongPlayCount? =
        mapper.song(row)?.toPlayCount(
            count = (row.playCount ?: 0).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            lastPlayedMs = row.lastPlayedMs ?: 0,
        )

    private suspend fun songsByRemoteId(ids: List<String>): Map<String, Song> =
        ids.distinct().chunked(RemoteBackendContext.MAX_SQL_IDS)
            .flatMap { dao.songsByRemoteIds(deviceId, it) }
            .mapNotNull { row -> mapper.song(row)?.let { row.remoteId to it } }
            .toMap()

    private fun Song.toPlayCount(count: Int, lastPlayedMs: Long) = HistorySongPlayCount(
        songId = id,
        title = title,
        artist = artist,
        album = album,
        artworkUri = artworkUri,
        playCount = count,
        lastPlayedSec = lastPlayedMs / 1_000,
    )

    private fun RemoteHistoryCacheEntity.inRange(startSec: Long?, endSec: Long?): Boolean {
        val sec = playedAtMs / 1_000
        return (startSec == null || sec >= startSec) && (endSec == null || sec < endSec)
    }

    private companion object {
        /** Above the mirror's own bound, so every mirrored play is counted. */
        const val MAX_PLAYS = 2_000
    }
}

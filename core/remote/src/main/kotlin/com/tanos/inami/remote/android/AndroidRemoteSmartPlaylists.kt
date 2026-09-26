package com.tanos.inami.remote.android

import androidx.room.RoomRawQuery
import com.tanos.inami.data.SmartPlaylistRepository
import com.tanos.inami.database.*
import com.tanos.inami.remote.host.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.RemoteServerException
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/** Read-only export of existing smart playlists. SQL pages never materialize every matching song. */
@Singleton
class AndroidRemoteSmartPlaylists @Inject constructor(
    private val dao: PlaylistDao,
    private val repository: SmartPlaylistRepository,
) : RemoteHostSmartPlaylists {
    private val versions = mutableMapOf<Long, Pair<String, Long>>()
    private val clock = AtomicLong(System.currentTimeMillis())

    override suspend fun page(after: Long, limit: Int, contentRevision: Long): List<RemotePlaylistDto> =
        dao.remoteSmartPage(after, pageLimit(limit)).map { dto(it, contentRevision) }

    override suspend fun byIds(ids: List<String>, contentRevision: Long): List<RemotePlaylistDto> =
        dao.remoteSmartByIds(ids.map(::id)).map { dto(it, contentRevision) }

    override suspend fun exists(value: String): Boolean = dao.remoteSmartByIds(listOf(id(value))).isNotEmpty()

    override suspend fun items(value: String, cursor: String?, limit: Int): RemoteHostPage<RemotePlaylistItemDto> {
        pageLimit(limit)
        val offset = cursor?.toIntOrNull()?.takeIf { it >= 0 }
            ?: if (cursor == null) 0 else throw RemoteServerException(RemoteErrorCode.INVALID_REQUEST)
        val query = query(id(value))
        val rows = dao.remoteSmartSongs(wrap(query, "SELECT * FROM (${query.sql}) LIMIT $limit OFFSET $offset"))
        return RemoteHostPage(rows.mapIndexed { index, song ->
            RemotePlaylistItemDto("$value-${song.id}", song.id.toString(), offset + index)
        }, (offset.toLong() + rows.size).takeIf { rows.size == limit && it <= Int.MAX_VALUE }?.toString())
    }

    suspend fun artwork(value: String): String? {
        val query = query(id(value))
        return dao.remoteSmartSongs(wrap(query, "SELECT * FROM (${query.sql}) LIMIT 1")).firstOrNull()?.artworkUri
    }

    override suspend fun contains(entity: RemoteEntityType, target: Long): Boolean {
        val column = when (entity) {
            RemoteEntityType.SONG -> "id"
            RemoteEntityType.ALBUM -> "albumId"
            RemoteEntityType.ARTIST -> "artistId"
            else -> return false
        }
        var after = 0L
        while (true) {
            val rows = dao.remoteSmartPage(after, 100)
            for (row in rows) {
                val query = query(row.id)
                if (dao.remoteSmartExists(wrap(query, "SELECT EXISTS(SELECT 1 FROM (${query.sql}) WHERE $column=$target)"))) return true
            }
            if (rows.size < 100) return false
            after = rows.last().id
        }
    }

    private suspend fun dto(row: SmartPlaylistEntity, contentRevision: Long): RemotePlaylistDto {
        val query = query(row.id)
        val summary = dao.remoteSmartSummary(wrap(query,
            "SELECT COUNT(*) AS trackCount,COALESCE(SUM(durationMs),0) AS durationMs FROM (${query.sql})"))
        val fingerprint = logicalHash(row.name, row.ruleSetJson, contentRevision.toString())
        val version = synchronized(versions) {
            val old = versions[row.id]
            if (old?.first == fingerprint) old.second else clock.incrementAndGet().also {
                versions[row.id] = fingerprint to it
            }
        }
        val key = "smart:${row.id}"
        return RemotePlaylistDto(key, name = row.name, songCount = summary.trackCount,
            durationMs = summary.durationMs.coerceAtLeast(0), source = "SMART", smart = true, revision = version,
            artwork = artwork(key)?.let { RemoteArtworkRef("playlist", key, logicalHash(it, version.toString())) })
    }

    private suspend fun query(id: Long): RoomRawQuery {
        val rules = repository.getRuleSet(id) ?: throw RemoteServerException(RemoteErrorCode.NOT_FOUND)
        // Matches Android's existing rule semantics; deterministic ties keep paged rows stable.
        val query = AndroidRemoteSmartQuery.compile(rules)
        var sql = query.sql.replace("ORDER BY RANDOM()", "ORDER BY ((songs.id * 1103515245) % 2147483647)")
        val limitAt = sql.lastIndexOf(" LIMIT ")
        sql = if (limitAt >= 0) sql.substring(0, limitAt) + ", songs.id ASC" + sql.substring(limitAt)
            else "$sql, songs.id ASC"
        return wrap(query, sql)
    }

    private fun wrap(query: RoomRawQuery, sql: String) = RoomRawQuery(sql, query.getBindingFunction())

    companion object {
        fun isSmart(value: String) = value.startsWith("smart:")
        fun id(value: String): Long = value.removePrefix("smart:").toLongOrNull()?.takeIf { it > 0 }
            ?: throw RemoteServerException(RemoteErrorCode.INVALID_REQUEST)
        fun rejectMutation(value: String) {
            if (isSmart(value)) throw RemoteServerException(RemoteErrorCode.PERMISSION_DENIED)
        }
    }
}

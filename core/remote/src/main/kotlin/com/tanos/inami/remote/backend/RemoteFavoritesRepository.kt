package com.tanos.inami.remote.backend

import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.remote.cache.RemoteIdPair
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.transport.RemoteFavoriteEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

/**
 * Favourites belong to the host (FOCUS §45): toggles go to the host and the cache is updated from its
 * response; reads come from the synced favourites mirror.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RemoteFavoritesRepository(private val context: RemoteBackendContext) : FavoritesRepository {
    private val deviceId get() = context.deviceId
    private val dao get() = context.dao

    override fun observeFavorites(): Flow<Set<Long>> = favorites(RemoteFavoriteEntity.SONG)

    override suspend fun setFavorite(songId: Long, favorite: Boolean) =
        update(RemoteFavoriteEntity.SONG, RemoteEntityType.SONG, songId, favorite)

    override suspend fun isFavorite(songId: Long): Boolean = songId in observeFavorites().first()

    override fun observeFavoriteAlbums(): Flow<Set<Long>> = favorites(RemoteFavoriteEntity.ALBUM)

    override suspend fun setAlbumFavorite(albumId: Long, favorite: Boolean) =
        update(RemoteFavoriteEntity.ALBUM, RemoteEntityType.ALBUM, albumId, favorite)

    override fun observeFavoritePlaylists(): Flow<Set<Long>> = favorites(RemoteFavoriteEntity.PLAYLIST)

    override suspend fun setPlaylistFavorite(playlistId: Long, favorite: Boolean) =
        update(RemoteFavoriteEntity.PLAYLIST, RemoteEntityType.PLAYLIST, playlistId, favorite)

    private suspend fun update(entity: RemoteFavoriteEntity, type: RemoteEntityType, cacheId: Long, favorite: Boolean) {
        context.requireWritable { it.favoritesEditing }
        val remoteId = context.remoteId(type, cacheId) ?: throw RemoteBackendException(RemoteErrorCode.NOT_FOUND)
        val result = context.transport.setFavorite(entity, remoteId, favorite).orThrow()
        context.cache.putFavorites(deviceId, listOf(result))
    }

    private fun favorites(entity: RemoteFavoriteEntity): Flow<Set<Long>> =
        dao.favorites(deviceId)
            .map { rows -> rows.filter { it.entity == entity.wireName }.map { it.remoteId } }
            .distinctUntilChanged()
            .mapLatest { remoteIds -> cacheIds(entity, remoteIds) }

    private suspend fun cacheIds(entity: RemoteFavoriteEntity, remoteIds: List<String>): Set<Long> {
        val pairs = remoteIds.chunked(RemoteBackendContext.MAX_SQL_IDS).flatMap { ids ->
            when (entity) {
                RemoteFavoriteEntity.SONG -> dao.songIds(deviceId, ids)
                RemoteFavoriteEntity.ALBUM -> dao.albumIds(deviceId, ids)
                RemoteFavoriteEntity.PLAYLIST -> dao.playlistIds(deviceId, ids)
            }
        }
        return pairs.mapTo(mutableSetOf(), RemoteIdPair::cacheId)
    }
}

package com.tanos.inami.remote.android

import com.tanos.inami.common.LocalBackend
import android.content.Context
import android.graphics.Bitmap
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.tanos.inami.database.*
import com.tanos.inami.remote.host.*
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Resolve host-owned IDs to local artwork, then serve a bounded resized image. No caller paths. */
@Singleton
class AndroidRemoteArtworkSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val loader: ImageLoader,
    private val songs: SongDao,
    private val albums: AlbumDao,
    private val artists: ArtistDao,
    private val playlists: PlaylistDao,
    @param:LocalBackend private val player: com.tanos.inami.data.PlayerController,
    private val smart: AndroidRemoteSmartPlaylists,
) : RemoteHostArtworkSource {
    override suspend fun load(entity: RemoteArtworkEntity, id: String, size: RemoteArtworkSize): RemoteHostArtwork? =
        withContext(Dispatchers.IO) {
            val intelligent = entity == RemoteArtworkEntity.PLAYLIST && AndroidRemoteSmartPlaylists.isSmart(id)
            val localId = if (intelligent) 0 else remoteId(id)
            val uri = if (intelligent) smart.artwork(id) else when (entity) {
                RemoteArtworkEntity.SONG -> songs.getById(localId)?.takeUnless { it.isDeleted }?.artworkUri ?: player.state.value.queue.firstOrNull { it.id == localId }?.artworkUri
                RemoteArtworkEntity.ALBUM -> albums.remoteByIds(listOf(localId)).firstOrNull()?.artworkUri
                RemoteArtworkEntity.ARTIST -> artists.remoteByIds(listOf(localId)).firstOrNull()?.imageUri
                RemoteArtworkEntity.PLAYLIST -> playlists.remoteByIds(listOf(localId)).firstOrNull()?.playlist?.customArtworkUri
                    ?: playlists.remoteItems(localId, -1, 0, 1).firstOrNull()?.let { songs.getById(it.songId)?.artworkUri }
            }
            if (uri == null) return@withContext null
            val result = loader.execute(ImageRequest.Builder(context).data(uri)
                .size(size.maxDimensionPx).allowHardware(false).build()) as? SuccessResult ?: return@withContext null
            val original = result.image.toBitmap()
            val largest = maxOf(original.width, original.height)
            val bitmap = if (largest > size.maxDimensionPx) {
                val scale = size.maxDimensionPx.toDouble() / largest
                Bitmap.createScaledBitmap(original, (original.width * scale).toInt().coerceAtLeast(1),
                    (original.height * scale).toInt().coerceAtLeast(1), true)
            } else original
            val bytes = try {
                ByteArrayOutputStream().use { output ->
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)) return@withContext null
                    output.toByteArray()
                }
            } finally {
                // Coil may share the original bitmap with the local UI.
                if (bitmap !== original) bitmap.recycle()
            }
            if (bytes.size > 8 * 1024 * 1024) return@withContext null
            RemoteHostArtwork(bytes, "image/jpeg", logicalHash(uri, size.wireName))
        }
}

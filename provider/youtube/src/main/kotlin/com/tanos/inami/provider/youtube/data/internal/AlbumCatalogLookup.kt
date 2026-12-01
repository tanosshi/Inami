package com.tanos.inami.provider.youtube.data.internal

import android.util.Log
import com.tanos.inami.data.metadata.albumsAgree
import com.tanos.inami.data.metadata.creditsShareAct
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.network.deezer.DeezerReleaseService
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

/**
 * Deezer goes first: it carries far more independent releases than iTunes and its rate limit is
 * generous, while every iTunes call can wait seconds behind the shared 15-per-minute budget.
 */
@Singleton
class AlbumCatalogLookup @Inject constructor(
    private val deezer: DeezerReleaseService,
    private val itunes: ItunesLookup,
) {
    suspend fun albumTracks(artist: String, album: String): List<CatalogTrack> {
        val cleanArtist = artist.trim()
        val cleanAlbum = album.trim()
        if (cleanAlbum.isBlank()) return emptyList()
        return deezerTracks(cleanArtist, cleanAlbum).ifEmpty { itunes.albumTracks(cleanArtist, cleanAlbum) }
    }

    private suspend fun deezerTracks(artist: String, album: String): List<CatalogTrack> = try {
        val query = listOf(artist, album).filter(String::isNotBlank).joinToString(" ")
        val match = deezer.searchAlbums(query).firstOrNull { candidate ->
            albumsAgree(album, candidate.title) && (artist.isBlank() || creditsShareAct(artist, candidate.artist))
        }
        match?.let { found ->
            deezer.tracks(found.id)
                .filter { it.title.isNotBlank() }
                .map { track ->
                    CatalogTrack(
                        title = track.title.trim(),
                        artist = track.artist.trim().ifBlank { found.artist.ifBlank { artist } },
                        trackNumber = track.position,
                        durationMs = track.durationMs,
                    )
                }
                .sortedBy { it.trackNumber }
        }.orEmpty()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w(TAG, "Deezer album lookup failed for \"$artist - $album\"", error)
        emptyList()
    }

    private companion object {
        const val TAG = "AlbumCatalogLookup"
    }
}

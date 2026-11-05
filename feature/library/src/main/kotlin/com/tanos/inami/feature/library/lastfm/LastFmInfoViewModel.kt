package com.tanos.inami.feature.library.lastfm

import androidx.lifecycle.ViewModel
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.LastFmAlbumInfo
import com.tanos.inami.model.LastFmArtistInfo
import com.tanos.inami.model.LastFmSimilarArtist
import com.tanos.inami.model.LastFmTrackInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@HiltViewModel
class LastFmInfoViewModel @Inject constructor(
    private val lastFmRepository: LastFmRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {
    val profile = lastFmRepository.observeProfile()

    /** Re-emits on every connectivity or setting change so cards hide and refetch live. */
    val allowed: Flow<Boolean> = settingsRepository.observeSettings()
        .map { it.networking.lastFmTrackingEnabled && !it.networking.isOffline }
        .distinctUntilChanged()

    suspend fun artist(name: String): LastFmArtistInfo? =
        if (name.isBlank()) null else lastFmRepository.artistInfo(name)

    fun similarWithPhotos(artists: List<LastFmSimilarArtist>): Flow<List<LastFmSimilarArtist>> =
        lastFmRepository.withArtistPhotos(artists)

    suspend fun album(artist: String, album: String): LastFmAlbumInfo? =
        if (artist.isBlank() || album.isBlank()) null else lastFmRepository.albumInfo(artist, album)

    suspend fun track(artist: String, title: String): LastFmTrackInfo? =
        if (artist.isBlank() || title.isBlank()) null else lastFmRepository.trackInfo(artist, title)
}

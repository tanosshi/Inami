package com.tanos.inami.feature.library.lastfm

import androidx.lifecycle.ViewModel
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.LastFmAlbumInfo
import com.tanos.inami.model.LastFmArtistInfo
import com.tanos.inami.model.LastFmSimilarArtist
import kotlinx.coroutines.flow.Flow
import com.tanos.inami.model.LastFmTrackInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.first

@HiltViewModel
class LastFmInfoViewModel @Inject constructor(
    private val lastFmRepository: LastFmRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    val profile = lastFmRepository.observeProfile()

    private suspend fun allowed(): Boolean {
        val settings = settingsRepository.observeSettings().first()
        return settings.networking.lastFmTrackingEnabled && !settings.networking.offlineMode
    }

    suspend fun artist(name: String): LastFmArtistInfo? =
        if (name.isBlank() || !allowed()) null else lastFmRepository.artistInfo(name)

    fun similarWithPhotos(artists: List<LastFmSimilarArtist>): Flow<List<LastFmSimilarArtist>> =
        lastFmRepository.withArtistPhotos(artists)

    suspend fun album(artist: String, album: String): LastFmAlbumInfo? =
        if (artist.isBlank() || album.isBlank() || !allowed()) null else lastFmRepository.albumInfo(artist, album)

    suspend fun track(artist: String, title: String): LastFmTrackInfo? =
        if (artist.isBlank() || title.isBlank() || !allowed()) null else lastFmRepository.trackInfo(artist, title)
}

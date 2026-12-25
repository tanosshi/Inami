package com.tanos.inami.feature.library.lastfm

import androidx.lifecycle.ViewModel
import com.tanos.inami.data.LastFmAccessRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.LastFmAlbumInfo
import com.tanos.inami.model.LastFmArtistInfo
import com.tanos.inami.model.LastFmSimilarArtist
import com.tanos.inami.model.LastFmTrackInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@HiltViewModel
class LastFmInfoViewModel @Inject constructor(
    private val lastFmRepository: LastFmRepository,
    settingsRepository: SettingsRepository,
    accessRepository: LastFmAccessRepository,
) : ViewModel() {
    val profile = lastFmRepository.observeProfile()

    /** Nothing goes to Last.fm before the person signs in there or installs it as a source. */
    val allowed: Flow<Boolean> = combine(
        settingsRepository.observeSettings()
            .map { (it.networking.lastFmTrackingEnabled && !it.networking.isOffline) to it.lastFmSourceInstalled }
            .distinctUntilChanged(),
        profile.map { it.isLoggedIn }.distinctUntilChanged(),
        accessRepository.changes,
    ) { (enabled, installed), signedIn, access ->
        enabled && (signedIn || installed) && !access.scrobblesOnly && !access.isPaused(System.currentTimeMillis())
    }.distinctUntilChanged()

    suspend fun artist(name: String): LastFmArtistInfo? =
        if (name.isBlank()) null else lastFmRepository.artistInfo(name)

    fun similarWithPhotos(artists: List<LastFmSimilarArtist>): Flow<List<LastFmSimilarArtist>> =
        lastFmRepository.withArtistPhotos(artists)

    suspend fun album(artist: String, album: String): LastFmAlbumInfo? =
        if (artist.isBlank() || album.isBlank()) null else lastFmRepository.albumInfo(artist, album)

    suspend fun track(artist: String, title: String): LastFmTrackInfo? =
        if (artist.isBlank() || title.isBlank()) null else lastFmRepository.trackInfo(artist, title)
}

package com.tanos.inami.feature.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.ArtistLogoRepository
import com.tanos.inami.data.metadata.ArtworkColorRepository
import com.tanos.inami.model.ArtistPageStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class ArtistLook(
    val style: ArtistPageStyle,
    val pageColor: Long? = null,
    val accentColor: Long? = null,
    val logoUrl: String? = null,
    /** A press photo of the artist; the page uses it over album art when one is found. */
    val photoUrl: String? = null,
)

/**
 * The artist page's style, and for the Apple Music style the colours of the photo, the artist's logo and a press
 * photo. Colours from the page's own backdrop come first since they are local; the logo and photo follow when the
 * network (or the saved lookup) answers, recolouring the page from the photo.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ArtistLookViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
    private val artworkColors: ArtworkColorRepository,
    private val logos: ArtistLogoRepository,
) : ViewModel() {
    private val subject = MutableStateFlow<Pair<String?, String?>>(null to null)

    /** Null until the saved style is read, so the page never flashes the other style first. */
    val look: StateFlow<ArtistLook?> = combine(
        settingsRepository.observeSettings().map { it.libraryDisplay }.distinctUntilChanged(),
        subject,
    ) { display, target -> Triple(display.artistPageStyle, display.artistLogos, target) }
        .distinctUntilChanged()
        .flatMapLatest { (style, wantLogo, target) ->
            val (name, backdrop) = target
            flow {
                if (style != ArtistPageStyle.APPLE) {
                    emit(ArtistLook(style))
                    return@flow
                }
                val colored = colorsFrom(style, backdrop)
                emit(colored)
                if (name.isNullOrBlank()) return@flow
                val branding = logos.brandingFor(name, wantLogo)
                val photo = branding.photoUrl
                val final = if (photo != null) colorsFrom(style, photo).copy(photoUrl = photo) else colored
                emit(final.copy(logoUrl = branding.logoUri))
            }
        }
        .catch { emit(ArtistLook(ArtistPageStyle.MATERIAL)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private suspend fun colorsFrom(style: ArtistPageStyle, image: String?): ArtistLook {
        val palette = artworkColors.paletteFor(image)
        return ArtistLook(
            style = style,
            pageColor = palette?.edgeColors?.getOrNull(palette.edgeColors.size / 2) ?: palette?.deepColor,
            accentColor = palette?.accentColor,
        )
    }

    fun show(artistName: String?, backdropUri: String?) {
        subject.value = artistName to backdropUri
    }
}

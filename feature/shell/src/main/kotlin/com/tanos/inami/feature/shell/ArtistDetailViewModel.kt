package com.tanos.inami.feature.shell

import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.RemoteTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ArtistDetailViewModel @Inject constructor(
    streamingRepository: StreamingRepository,
    settingsRepository: SettingsRepository,
    playerController: PlayerController,
    soulseekController: Optional<SoulseekDownloadController>,
) : ArtistDetailStateModel(
    streamingRepository, settingsRepository, playerController,
    playSoulseek = artistPageSoulseekPlayer(soulseekController),
)

/** Streams a Soulseek row of an artist page, with the other Soulseek rows as fallbacks. */
internal fun artistPageSoulseekPlayer(
    controller: Optional<SoulseekDownloadController>,
): suspend (RemoteTrack, List<RemoteTrack>) -> Unit = { track, pool ->
    controller.getOrNull()?.streamItem(
        requireNotNull(track.soulseekItem),
        track.title,
        track.artist,
        pool.mapNotNull { it.soulseekItem },
        album = track.album,
        artworkUri = track.thumbnailUrl,
    )
}

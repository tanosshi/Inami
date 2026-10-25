package com.tanos.inami.feature.shell

import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.StreamingRepository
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
    playSoulseek = { track, pool ->
        soulseekController.getOrNull()?.streamItem(
            requireNotNull(track.soulseekItem),
            track.title,
            track.artist,
            pool.mapNotNull { it.soulseekItem },
            album = track.album,
            artworkUri = track.thumbnailUrl,
        )
    },
)
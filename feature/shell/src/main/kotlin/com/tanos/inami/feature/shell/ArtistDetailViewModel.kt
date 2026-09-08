package com.tanos.inami.feature.shell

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
    soulseekController: SoulseekDownloadController,
) : SharedArtistDetailViewModel(
    streamingRepository, settingsRepository, playerController,
    playSoulseek = { track ->
        soulseekController.streamItem(requireNotNull(track.soulseekItem), track.title, track.artist)
    },
)
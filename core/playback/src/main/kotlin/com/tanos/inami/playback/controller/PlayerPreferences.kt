package com.tanos.inami.playback.controller

import androidx.media3.common.Player
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.EnrichmentContext
import com.tanos.inami.model.OnlineMixSettings
import com.tanos.inami.model.QueueEnd
import com.tanos.inami.model.effectiveQueueEnd

/** The settings the player acts on, kept ready so playback never waits for the settings store. */
internal class PlayerPreferences {
    @Volatile var minimalQuickFilterEnabled = false
        private set
    @Volatile var autoEnrichMetadataEnabled = false
        private set
    @Volatile var smartShuffleEnabled = false
        private set
    @Volatile var onlineSongPreloadingEnabled = true
        private set
    @Volatile var offlineMode = false
        private set
    @Volatile var prefersStreamedCopy = false
        private set
    @Volatile var soulseekStreaming = false
        private set
    @Volatile var skipUnplayableStreams = true
        private set
    @Volatile var queueEnd = QueueEnd.STOP
        private set
    @Volatile var freshMixSuggestions = true
        private set
    @Volatile var onlineMixSettings = OnlineMixSettings()
        private set
    var artworkSettings = AppSettings()
        private set

    /** Set by the adaptive policy, not by a setting. */
    @Volatile var earlyStreamPreload = false

    fun update(settings: AppSettings) {
        artworkSettings = settings
        minimalQuickFilterEnabled = settings.minimalQuickFilterEnabled
        autoEnrichMetadataEnabled = settings.looksUp(EnrichmentContext.STREAMING)
        smartShuffleEnabled = settings.smartShuffleEnabled
        onlineSongPreloadingEnabled = settings.networking.preloadsOnlineSongs
        offlineMode = settings.networking.isOffline
        prefersStreamedCopy = settings.networking.playsSmallStreams
        soulseekStreaming = settings.streamsFromPeers
        skipUnplayableStreams = settings.streamingFallbacks.skipUnplayable
        queueEnd = settings.effectiveQueueEnd
        freshMixSuggestions = settings.freshMixSuggestions
        onlineMixSettings = settings.listeningHabits.onlineMix
    }

    fun isSmartShuffling(player: Player): Boolean =
        smartShuffleEnabled &&
            player.shuffleModeEnabled &&
            player.repeatMode != Player.REPEAT_MODE_ONE
}

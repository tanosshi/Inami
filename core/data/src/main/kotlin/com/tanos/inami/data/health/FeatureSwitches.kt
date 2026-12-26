package com.tanos.inami.data.health

import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.LikeAction
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.QueueEnd
import kotlinx.coroutines.flow.first
import com.tanos.inami.data.SoulseekStandingSource
import dagger.Lazy
import java.util.Optional
import javax.inject.Inject

/** The setting behind every feature, for callers that only know its [FeatureId]. */
class FeatureSwitches @Inject constructor(
    private val settings: SettingsRepository,
    private val soulseek: Optional<Lazy<SoulseekStandingSource>>,
) {
    suspend fun switchOn(id: FeatureId) {
        when (id) {
            FeatureId.COMMENTS -> settings.setPlayerCommentButtonEnabled(true)
            FeatureId.ONLINE_LYRICS -> settings.setLyricsSource(LyricsSource.PREFER_LOCAL)
            FeatureId.AUTO_SONG_INFO -> settings.setAutoEnrichEnabled(true)
            FeatureId.AUTO_TRANSLATE -> settings.setAutoTranslateLyrics(true)
            FeatureId.AUTO_TRANSLATE_COMMENTS -> settings.setAutoTranslateComments(true)
            FeatureId.SAVE_TRANSLATIONS -> settings.setAutoSaveTranslations(true)
            FeatureId.YOUTUBE -> settings.setStreamingEnabled(true)
            FeatureId.LIKE_DOWNLOADS -> addLikeAction(LikeAction.DOWNLOAD)
            FeatureId.LAST_FM_LOVE -> addLikeAction(LikeAction.LAST_FM_LOVE)
            FeatureId.RESOLVED_DOWNLOADS -> settings.setResolveImportDownloadsEnabled(true)
            FeatureId.YOUTUBE_PLAYLIST_DOWNLOADS -> settings.setYouTubeMusicAutoDownloadPlaylists(true)
            FeatureId.YOUTUBE_LIKE_DOWNLOADS -> settings.setYouTubeMusicAutoDownloadLiked(true)
            FeatureId.AUTOPLAY -> settings.setQueueEnd(QueueEnd.SIMILAR)
            FeatureId.FRESH_MIX -> settings.setFreshMixSuggestions(true)
            FeatureId.DEEZER_ARTISTS -> settings.setDeezerArtistSearchEnabled(true)
            FeatureId.LAST_FM_RADIO -> settings.setLastFmRecommendationImprovementEnabled(true)
            FeatureId.PROFILE_BUTTON -> settings.setReplaceSettingsWithProfile(true)
            FeatureId.FLOATING_LYRICS -> settings.setFloatingLyricsEnabled(true)
            FeatureId.SOULSEEK_SHARING -> soulseek.ifPresent { it.get().turnSharingOn() }
            // Its rules have to be read first, so only its own switch turns it on.
            FeatureId.SOULSEEK,
            FeatureId.SOULSEEK_DOWNLOADS,
            FeatureId.DOWNLOADS,
            FeatureId.NOTIFICATIONS,
            FeatureId.EQUALIZER,
            FeatureId.VOLUME_LEVELLING,
            FeatureId.SKIP_SILENCE,
            FeatureId.BIT_PERFECT,
            FeatureId.OFFLINE_MODE,
            FeatureId.DATA_SAVER,
            -> Unit
        }
    }

    private suspend fun addLikeAction(action: LikeAction) =
        settings.setLikeAction(action, enabled = true)
}

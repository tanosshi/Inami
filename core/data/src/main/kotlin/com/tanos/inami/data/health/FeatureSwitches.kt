package com.tanos.inami.data.health

import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.LikeAction
import com.tanos.inami.model.LyricsSource
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** The setting behind every feature, for callers that only know its [FeatureId]. */
class FeatureSwitches @Inject constructor(private val settings: SettingsRepository) {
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
            FeatureId.AUTOPLAY -> settings.setAutoplaySimilarSongs(true)
            FeatureId.FRESH_MIX -> settings.setFreshMixSuggestions(true)
            FeatureId.DEEZER_ARTISTS -> settings.setDeezerArtistSearchEnabled(true)
            FeatureId.LAST_FM_RADIO -> settings.setLastFmRecommendationImprovementEnabled(true)
            FeatureId.PROFILE_BUTTON -> settings.setReplaceSettingsWithProfile(true)
            FeatureId.FLOATING_LYRICS -> settings.setFloatingLyricsEnabled(true)
            FeatureId.ONLINE_ACCOUNTS,
            FeatureId.DOWNLOADS,
            FeatureId.NOTIFICATIONS,
            FeatureId.EQUALIZER,
            FeatureId.VOLUME_LEVELLING,
            FeatureId.BIT_PERFECT,
            FeatureId.OFFLINE_MODE,
            -> Unit
        }
    }

    private suspend fun addLikeAction(action: LikeAction) =
        settings.setLikeActions(settings.observeSettings().first().likeActions + action)
}

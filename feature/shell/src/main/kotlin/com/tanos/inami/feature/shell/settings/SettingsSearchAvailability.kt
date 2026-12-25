package com.tanos.inami.feature.shell.settings

import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.ProviderEnvironment

/** Follows the conditions the pages show their rows under. */
internal fun SettingsSearchEntry.isAvailable(providers: ProviderEnvironment): Boolean =
    category.isAvailable(providers) && requires?.invoke(providers) != false && when (id) {
        SettingsSearchId.CHECK_FOR_UPDATES -> providers.channel == DistributionChannel.FULL
        SettingsSearchId.LIKE_DOWNLOADS -> providers.supports(ProviderCapability.DOWNLOAD)
        SettingsSearchId.DEEZER_ARTIST_SEARCH,
        SettingsSearchId.EXTRA_SEARCH_INFORMATION,
        -> providers.supports(ProviderCapability.SEARCH)
        SettingsSearchId.AUTO_ENRICH_ONLINE_ONLY,
        SettingsSearchId.ONLINE_SONG_PRELOADING,
        SettingsSearchId.FIND_MISSING_ALBUM_SONGS,
        SettingsSearchId.REMOTE_ONLINE_MATCHES,
        -> providers.supports(ProviderCapability.STREAM)
        SettingsSearchId.AUTOMATIC_COMMENT_FETCH,
        SettingsSearchId.COMMENT_PROFILE_PICTURES,
        -> providers.supports(ProviderCapability.COMMENTS)
        SettingsSearchId.SOUNDCLOUD -> providers.has(ProviderIds.SOUNDCLOUD)
        SettingsSearchId.SOULSEEK,
        SettingsSearchId.SOULSEEK_SEARCH_RESULTS,
        SettingsSearchId.SOULSEEK_STREAMING,
        -> providers.has(ProviderIds.SOULSEEK)
        SettingsSearchId.YOUTUBE_ENGINE,
        SettingsSearchId.STREAMING_ENGINE,
        SettingsSearchId.STRICT_SEARCH,
        SettingsSearchId.YOUTUBE_DNS,
        SettingsSearchId.ENSURE_MUSIC_RESULTS,
        SettingsSearchId.VISIONOS_FALLBACK,
        SettingsSearchId.YOUTUBE_MUSIC_SEARCH_FALLBACK,
        SettingsSearchId.INVIDIOUS_FALLBACK,
        SettingsSearchId.YOUTUBE_FALLBACK_FOR_SOUNDCLOUD,
        SettingsSearchId.AUTOPLAY_ONLINE_RECOMMENDATIONS,
        SettingsSearchId.FRESH_MIX_SUGGESTIONS,
        SettingsSearchId.AUTO_DOWNLOAD_PLAYLISTS,
        SettingsSearchId.AUTO_DOWNLOAD_LIKED,
        -> providers.has(ProviderIds.YOUTUBE)
        else -> true
    }

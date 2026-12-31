package com.tanos.inami.model

/** Something a person switches on or uses that can depend on something else. */
enum class FeatureId {
    COMMENTS,
    ONLINE_LYRICS,
    AUTO_SONG_INFO,
    AUTO_TRANSLATE,
    AUTO_TRANSLATE_COMMENTS,
    SAVE_TRANSLATIONS,
    YOUTUBE,
    DOWNLOADS,
    LIKE_DOWNLOADS,
    RESOLVED_DOWNLOADS,
    YOUTUBE_PLAYLIST_DOWNLOADS,
    YOUTUBE_LIKE_DOWNLOADS,
    AUTOPLAY,
    FRESH_MIX,
    DEEZER_ARTISTS,
    LAST_FM_LOVE,
    LAST_FM_RADIO,
    PROFILE_BUTTON,
    FLOATING_LYRICS,
    NOTIFICATIONS,
    EQUALIZER,
    VOLUME_LEVELLING,
    SKIP_SILENCE,
    BIT_PERFECT,
    OFFLINE_MODE,
    DATA_SAVER,
    SOULSEEK,
    SOULSEEK_SHARING,
    SOULSEEK_DOWNLOADS,
}

enum class SourceKind(private vararg val prefixes: String) {
    COMMENTS("COMMENTS_"),
    LYRICS("LYRICS_"),
    SONG_INFO("TAGS_", "COVERS_", "ARTIST_IMAGES_"),
    TRANSLATION,
    ;

    fun covers(option: MetadataEnricherOption): Boolean = prefixes.any(option.name::startsWith)

    fun covers(category: CustomProviderCategory): Boolean = when (category) {
        CustomProviderCategory.COMMENTS -> this == COMMENTS
        CustomProviderCategory.LYRICS -> this == LYRICS
        CustomProviderCategory.TAGS, CustomProviderCategory.COVERS, CustomProviderCategory.ARTIST_COVERS -> this == SONG_INFO
    }
}

enum class FolderState { READY, NOT_CHOSEN, NO_ACCESS, MISSING }

enum class AccountService { LAST_FM, YOUTUBE_MUSIC, SOULSEEK }

enum class AppPermission { OVERLAY, NOTIFICATIONS }

sealed interface Need {
    data class DownloadFolder(val state: FolderState) : Need
    data class Source(val kind: SourceKind) : Need
    data class SignIn(val service: AccountService) : Need

    /** Last.fm keeps everything but signing in and scrobbling for API keys whose owner has Last.fm Pro. */
    data object LastFmPro : Need
    data class Permission(val permission: AppPermission) : Need
    data class Feature(val id: FeatureId) : Need
}

sealed interface FeatureStatus {
    data object Off : FeatureStatus
    data object Working : FeatureStatus

    /** On and useful, but something it promises can't happen yet. */
    data class Partly(val needs: List<Need>) : FeatureStatus

    /** On, but nothing happens until [needs] are met. */
    data class Blocked(val needs: List<Need>) : FeatureStatus
    data class Paused(val by: FeatureId) : FeatureStatus
}

val FeatureStatus.needs: List<Need>
    get() = when (this) {
        is FeatureStatus.Partly -> needs
        is FeatureStatus.Blocked -> needs
        FeatureStatus.Off, FeatureStatus.Working, is FeatureStatus.Paused -> emptyList()
    }

/** Everything the rules look at, taken at one moment. */
data class FeatureFacts(
    val settings: AppSettings,
    val folder: FolderState = FolderState.NOT_CHOSEN,
    val accounts: Set<AccountService> = emptySet(),
    val permissions: Set<AppPermission> = emptySet(),
    val bitPerfectActive: Boolean = false,
    val soulseekSharing: Boolean = true,
    val lastFmScrobblesOnly: Boolean = false,
    /** About the key that signs in, which can be another one than the key that reads. */
    val lastFmLovesRefused: Boolean = false,
) {
    fun hasSource(kind: SourceKind): Boolean = when (kind) {
        SourceKind.TRANSLATION -> settings.translationProvidersEnabled.isNotEmpty()
        else -> settings.metadataEnricherOptions.any(kind::covers) ||
            settings.customMetadataProviders.any { it.enabled && kind.covers(it.category) }
    }
}

/** The one place that knows what every feature depends on. */
object FeatureRules {
    fun status(id: FeatureId, facts: FeatureFacts): FeatureStatus {
        if (!isOn(id, facts)) return FeatureStatus.Off
        pausedBy(id, facts)?.let { return FeatureStatus.Paused(it) }
        val needs = missing(id, facts)
        return when {
            needs.isEmpty() -> FeatureStatus.Working
            id in USEFUL_WITHOUT_NEEDS -> FeatureStatus.Partly(needs)
            else -> FeatureStatus.Blocked(needs)
        }
    }

    /** What [id] lacks if it were on, in the order a person should fix it. */
    fun missing(id: FeatureId, facts: FeatureFacts): List<Need> = when (id) {
        FeatureId.COMMENTS -> facts.source(SourceKind.COMMENTS)
        FeatureId.ONLINE_LYRICS -> facts.source(SourceKind.LYRICS)
        FeatureId.AUTO_SONG_INFO ->
            if (facts.hasSource(SourceKind.LYRICS)) emptyList() else facts.source(SourceKind.SONG_INFO)
        FeatureId.AUTO_TRANSLATE, FeatureId.SAVE_TRANSLATIONS -> facts.source(SourceKind.TRANSLATION)
        FeatureId.AUTO_TRANSLATE_COMMENTS ->
            // Musixmatch only has lyrics.
            if (facts.settings.translationProvidersEnabled.any { it != TranslationProvider.MUSIXMATCH }) {
                emptyList()
            } else {
                listOf(Need.Source(SourceKind.TRANSLATION))
            }
        FeatureId.DOWNLOADS, FeatureId.LIKE_DOWNLOADS, FeatureId.RESOLVED_DOWNLOADS -> facts.saving()
        FeatureId.SOULSEEK -> facts.soulseek()
        FeatureId.SOULSEEK_DOWNLOADS -> facts.soulseek() + facts.brokenFolder()
        FeatureId.YOUTUBE_PLAYLIST_DOWNLOADS, FeatureId.YOUTUBE_LIKE_DOWNLOADS ->
            facts.signIn(AccountService.YOUTUBE_MUSIC) + facts.saving()
        FeatureId.AUTOPLAY, FeatureId.FRESH_MIX -> facts.youTube()
        FeatureId.DEEZER_ARTISTS -> if (facts.settings.hasPlayableOnlineSource) emptyList() else facts.youTube()
        FeatureId.LAST_FM_LOVE ->
            facts.signIn(AccountService.LAST_FM) + listOfNotNull(Need.LastFmPro.takeIf { facts.lastFmLovesRefused })
        FeatureId.LAST_FM_RADIO ->
            facts.signIn(AccountService.LAST_FM) + listOfNotNull(Need.LastFmPro.takeIf { facts.lastFmScrobblesOnly })
        FeatureId.PROFILE_BUTTON -> facts.signIn(AccountService.LAST_FM)
        FeatureId.FLOATING_LYRICS -> facts.permission(AppPermission.OVERLAY)
        FeatureId.NOTIFICATIONS -> facts.permission(AppPermission.NOTIFICATIONS)
        FeatureId.YOUTUBE,
        FeatureId.EQUALIZER,
        FeatureId.VOLUME_LEVELLING,
        FeatureId.SKIP_SILENCE,
        FeatureId.BIT_PERFECT,
        FeatureId.OFFLINE_MODE,
        FeatureId.DATA_SAVER,
        FeatureId.SOULSEEK_SHARING,
        -> emptyList()
    }

    /** What to offer right after [id] was switched on: it works, but its results have nowhere to go. */
    fun followUp(id: FeatureId, facts: FeatureFacts): FeatureId? =
        FeatureId.DOWNLOADS.takeIf {
            id == FeatureId.YOUTUBE && facts.folder != FolderState.READY && !facts.savesFromSoulseek
        }

    fun isOn(id: FeatureId, facts: FeatureFacts): Boolean {
        val settings = facts.settings
        return when (id) {
            FeatureId.COMMENTS -> settings.playerCommentButtonEnabled
            FeatureId.ONLINE_LYRICS ->
                settings.lyricsSource == LyricsSource.PREFER_ONLINE || settings.lyricsSource == LyricsSource.PREFER_LOCAL
            FeatureId.AUTO_SONG_INFO -> settings.autoEnrichEnabled
            FeatureId.AUTO_TRANSLATE -> settings.autoTranslateLyrics
            FeatureId.AUTO_TRANSLATE_COMMENTS -> settings.autoTranslateComments
            FeatureId.SAVE_TRANSLATIONS -> settings.autoSaveTranslations
            FeatureId.YOUTUBE -> settings.streamingEnabled
            FeatureId.DOWNLOADS -> settings.hasPlayableOnlineSource
            FeatureId.LIKE_DOWNLOADS -> LikeAction.DOWNLOAD in settings.likeActions && settings.hasPlayableOnlineSource
            FeatureId.RESOLVED_DOWNLOADS -> settings.resolveImportDownloadsEnabled
            FeatureId.YOUTUBE_PLAYLIST_DOWNLOADS -> settings.youtubeMusicAutoDownloadPlaylists
            FeatureId.YOUTUBE_LIKE_DOWNLOADS -> settings.youtubeMusicAutoDownloadLiked
            FeatureId.AUTOPLAY -> settings.queueEnd == QueueEnd.SIMILAR && settings.streamingEnabled
            FeatureId.FRESH_MIX -> settings.freshMixSuggestions && settings.streamingEnabled
            FeatureId.DEEZER_ARTISTS -> settings.deezerArtistSearchActive
            FeatureId.LAST_FM_LOVE -> LikeAction.LAST_FM_LOVE in settings.likeActions
            // Both are on from the start, so without an account they count as off instead of asking for one.
            FeatureId.LAST_FM_RADIO ->
                settings.lastFmRecommendationImprovementEnabled && AccountService.LAST_FM in facts.accounts
            FeatureId.PROFILE_BUTTON -> settings.replaceSettingsWithProfile && AccountService.LAST_FM in facts.accounts
            FeatureId.FLOATING_LYRICS -> settings.floatingLyricsEnabled
            FeatureId.NOTIFICATIONS -> true
            FeatureId.EQUALIZER -> settings.equalizer.enabled
            FeatureId.VOLUME_LEVELLING -> settings.volumeNormalizationEnabled
            FeatureId.SKIP_SILENCE -> settings.skipSilence
            FeatureId.BIT_PERFECT -> facts.bitPerfectActive
            FeatureId.OFFLINE_MODE -> settings.networking.offlineMode
            FeatureId.DATA_SAVER -> settings.networking.dataSaver
            FeatureId.SOULSEEK, FeatureId.SOULSEEK_DOWNLOADS -> settings.soulseekEnabled
            FeatureId.SOULSEEK_SHARING -> facts.soulseekSharing
        }
    }

    /** Features that work now and would have no source left once the settings are [after]. */
    fun losesItsSource(before: AppSettings, after: AppSettings): List<FeatureId> = USES_SOURCES.filter { id ->
        status(id, FeatureFacts(before)) == FeatureStatus.Working && status(id, FeatureFacts(after)).needs.isNotEmpty()
    }

    private fun pausedBy(id: FeatureId, facts: FeatureFacts): FeatureId? = when {
        id in NEEDS_INTERNET && facts.settings.networking.offlineMode -> FeatureId.OFFLINE_MODE
        id in LOOKS_UP_BY_ITSELF && facts.settings.networking.holdsBack(SaverTopic.LOOKUPS) -> FeatureId.DATA_SAVER
        id in CHANGES_THE_SOUND && facts.bitPerfectActive -> FeatureId.BIT_PERFECT
        else -> null
    }

    private fun FeatureFacts.source(kind: SourceKind) = listOfNotNull(Need.Source(kind).takeUnless { hasSource(kind) })

    private fun FeatureFacts.folder() = listOfNotNull(Need.DownloadFolder(folder).takeUnless { folder == FolderState.READY })

    private val FeatureFacts.savesFromSoulseek: Boolean
        get() = settings.effectiveDownloadSource == StreamLikeDownloadSource.SOULSEEK

    private fun FeatureFacts.saving() = if (savesFromSoulseek) soulseek() + brokenFolder() else folder()

    private fun FeatureFacts.soulseek() =
        signIn(AccountService.SOULSEEK) + listOfNotNull(Need.Feature(FeatureId.SOULSEEK_SHARING).takeUnless { soulseekSharing })

    /** Without a folder Soulseek songs stay in Inami's own storage; a chosen folder has to work. */
    private fun FeatureFacts.brokenFolder() =
        listOfNotNull(Need.DownloadFolder(folder).takeIf { folder == FolderState.NO_ACCESS || folder == FolderState.MISSING })

    private fun FeatureFacts.signIn(service: AccountService) = listOfNotNull(Need.SignIn(service).takeUnless { service in accounts })

    private fun FeatureFacts.permission(permission: AppPermission) =
        listOfNotNull(Need.Permission(permission).takeUnless { permission in permissions })

    private fun FeatureFacts.youTube() = listOfNotNull(Need.Feature(FeatureId.YOUTUBE).takeUnless { settings.streamingEnabled })

    /** Songs with lyrics in their own files still show them, and Android never hides the player card itself. */
    private val USEFUL_WITHOUT_NEEDS = setOf(FeatureId.ONLINE_LYRICS, FeatureId.NOTIFICATIONS)

    private val USES_SOURCES =
        setOf(
            FeatureId.COMMENTS,
            FeatureId.ONLINE_LYRICS,
            FeatureId.AUTO_SONG_INFO,
            FeatureId.AUTO_TRANSLATE,
            FeatureId.AUTO_TRANSLATE_COMMENTS,
        )

    private val LOOKS_UP_BY_ITSELF = setOf(FeatureId.AUTO_SONG_INFO, FeatureId.AUTO_TRANSLATE, FeatureId.SAVE_TRANSLATIONS)

    private val CHANGES_THE_SOUND = setOf(FeatureId.EQUALIZER, FeatureId.VOLUME_LEVELLING, FeatureId.SKIP_SILENCE)

    private val NEEDS_INTERNET = setOf(
        FeatureId.COMMENTS,
        FeatureId.ONLINE_LYRICS,
        FeatureId.AUTO_SONG_INFO,
        FeatureId.AUTO_TRANSLATE,
        FeatureId.AUTO_TRANSLATE_COMMENTS,
        FeatureId.SAVE_TRANSLATIONS,
        FeatureId.YOUTUBE,
        FeatureId.DOWNLOADS,
        FeatureId.LIKE_DOWNLOADS,
        FeatureId.RESOLVED_DOWNLOADS,
        FeatureId.YOUTUBE_PLAYLIST_DOWNLOADS,
        FeatureId.YOUTUBE_LIKE_DOWNLOADS,
        FeatureId.AUTOPLAY,
        FeatureId.FRESH_MIX,
        FeatureId.DEEZER_ARTISTS,
        FeatureId.LAST_FM_LOVE,
        FeatureId.LAST_FM_RADIO,
        FeatureId.SOULSEEK,
        FeatureId.SOULSEEK_DOWNLOADS,
    )
}

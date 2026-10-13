package com.tanos.inami.data.impl

import android.content.Context
import android.net.Uri
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.BackupMetadata
import com.tanos.inami.data.BackupMetadataField
import com.tanos.inami.data.BackupPlayStat
import com.tanos.inami.data.BackupTelemetryCounter
import com.tanos.inami.data.BackupPlaylist
import com.tanos.inami.data.BackupCatalog
import com.tanos.inami.data.BackupCatalogItem
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupPreview
import com.tanos.inami.data.BackupResult
import com.tanos.inami.data.BackupSettingsGroup
import com.tanos.inami.data.BackupSmartPlaylist
import com.tanos.inami.data.LibraryBackup
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SyncRepository
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.PlayEventEntity
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.database.PlaylistSongEntity
import com.tanos.inami.database.SmartPlaylistDao
import com.tanos.inami.database.SmartPlaylistEntity
import com.tanos.inami.database.TelemetryCounterEntity
import com.tanos.inami.database.TelemetryDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import com.tanos.inami.model.AppSettings
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SyncRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val songDao: SongDao,
    private val playlistDao: PlaylistDao,
    private val smartPlaylistDao: SmartPlaylistDao,
    private val playStatsDao: PlayStatsDao,
    private val telemetryDao: TelemetryDao,
    private val metadataDao: MetadataCacheDao,
    private val settingsRepository: SettingsRepository,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : SyncRepository {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun exportPlaylistM3u(
        playlistId: Long,
        destDocumentUri: String,
    ): InamiResult<Unit> = io {
        val tracks = playlistDao.observePlaylistTracks(playlistId).first()
        val text = buildString {
            append("#EXTM3U\n")
            for (s in tracks) {
                val secs = (s.durationMs / 1000L).toInt()
                append("#EXTINF:")
                    .append(secs)
                    .append(',')
                    .append(s.artist)
                    .append(" - ")
                    .append(s.title)
                    .append('\n')
                append(s.mediaUri).append('\n')
            }
        }
        writeText(destDocumentUri, text)
        InamiResult.Success(Unit)
    }

    override suspend fun importPlaylistM3u(
        srcDocumentUri: String,
        playlistName: String,
    ): InamiResult<Long> = io {
        val text = readText(srcDocumentUri) ?: return@io InamiResult.Error(IllegalStateException("Cannot read M3U"))
        val paths = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()
        val songIds = resolvePaths(paths)

        val playlistId = playlistDao.insertPlaylist(
            PlaylistEntity(name = playlistName, createdAtSec = nowSec(), isSmart = false),
        )
        if (songIds.isNotEmpty()) {
            playlistDao.insertMembers(
                songIds.mapIndexed { i, id ->
                    PlaylistSongEntity(playlistId = playlistId, songId = id, position = i)
                },
            )
        }
        InamiResult.Success(playlistId)
    }

    override suspend fun backupCatalog(): BackupCatalog = withContext(ioDispatcher) {
        val settings = settingsRepository.observeSettings().first()
        BackupCatalog(
            playlists = playlistDao.observePlaylists().first().map { BackupCatalogItem(it.id, it.name) },
            smartPlaylists = smartPlaylistDao.observeAll().first().map { BackupCatalogItem(it.id, it.name) },
            hasCustomProviders = settings.customMetadataProviders.isNotEmpty(),
        )
    }

    override suspend fun exportBackup(
        destDocumentUri: String,
        selection: BackupExportSelection,
    ): InamiResult<Unit> = io {
        val songById = songDao.observeAll().first().associateBy { it.id }

        val settings = selection.settingsGroups.takeIf { it.isNotEmpty() }?.let { groups ->
            val element = json.encodeToJsonElement(
                AppSettings.serializer(),
                settingsRepository.observeSettings().first(),
            ).jsonObject
            JsonObject(element.filterKeys { key -> groups.any { key in settingKeys(it) } })
        }

        val playlists = selection.playlistIds.takeIf { it.isNotEmpty() }?.let { ids ->
            playlistDao.observePlaylists().first().filter { it.id in ids }.map { pl ->
                val paths = playlistDao.observePlaylistTracks(pl.id).first().map { it.mediaUri }
                BackupPlaylist(name = pl.name, songPaths = paths)
            }
        }

        val smart = selection.smartPlaylistIds.takeIf { it.isNotEmpty() }?.let { ids ->
            smartPlaylistDao.observeAll().first().filter { it.id in ids }.map {
                BackupSmartPlaylist(name = it.name, ruleSetJson = it.ruleSetJson)
            }
        }

        val stats = if (selection.includeStats) {
            playStatsDao.topSongs(Int.MAX_VALUE).first().mapNotNull { row ->
                val path = songById[row.songId]?.mediaUri ?: return@mapNotNull null
                BackupPlayStat(
                    songPath = path,
                    playCount = row.playCount,
                    lastPlayedSec = row.lastPlayedSec,
                )
            }
        } else null

        val telemetry = if (selection.includeStats) {
            telemetryDao.all().map { BackupTelemetryCounter(it.category, it.key, it.value) }
        } else null

        val metadata = selection.metadataFields.takeIf { it.isNotEmpty() }?.let { fields ->
            metadataDao.allForBackup().map { entity ->
                BackupMetadata(
                    mediaUri = entity.mediaUri,
                    title = entity.title.takeIf { BackupMetadataField.TAGS in fields },
                    artist = entity.artist.takeIf { BackupMetadataField.TAGS in fields },
                    album = entity.album.takeIf { BackupMetadataField.TAGS in fields },
                    artworkUrl = entity.artworkUrl.takeIf { BackupMetadataField.ORIGINAL_COVER_URLS in fields },
                    lyrics = entity.lyrics.takeIf { BackupMetadataField.LYRICS in fields },
                    lyricsOrigin = entity.lyricsOrigin.takeIf { BackupMetadataField.LYRICS in fields },
                    releaseDate = entity.releaseDate.takeIf { BackupMetadataField.TAGS in fields },
                    genres = entity.genres.takeIf { BackupMetadataField.TAGS in fields },
                    sources = entity.sources.takeIf { BackupMetadataField.TAGS in fields },
                    artistMbid = entity.artistMbid.takeIf { BackupMetadataField.ARTIST_DETAILS in fields },
                    artistCountry = entity.artistCountry.takeIf { BackupMetadataField.ARTIST_DETAILS in fields },
                    artistImageUrl = entity.artistImageUrl.takeIf { BackupMetadataField.ARTIST_DETAILS in fields },
                    artistImageSource = entity.artistImageSource.takeIf { BackupMetadataField.ARTIST_DETAILS in fields },
                    wikidataId = entity.wikidataId.takeIf { BackupMetadataField.ARTIST_DETAILS in fields },
                    tumblrUrl = entity.tumblrUrl.takeIf { BackupMetadataField.ARTIST_DETAILS in fields },
                    bandcampUrl = entity.bandcampUrl.takeIf { BackupMetadataField.ARTIST_DETAILS in fields },
                    listeners = entity.listeners.takeIf { BackupMetadataField.LISTENERS_AND_POPULARITY in fields },
                    popularity = entity.popularity.takeIf { BackupMetadataField.LISTENERS_AND_POPULARITY in fields },
                    trackSmallInfo = entity.trackSmallInfo.takeIf { BackupMetadataField.TRACK_INFO in fields },
                    trackBigInfo = entity.trackBigInfo.takeIf { BackupMetadataField.TRACK_INFO in fields },
                    notes = entity.notes.takeIf { BackupMetadataField.TRACK_INFO in fields },
                    normalTrackDurationMs = entity.normalTrackDurationMs.takeIf { BackupMetadataField.TRACK_INFO in fields },
                    commentsJson = entity.commentsJson.takeIf { BackupMetadataField.COMMENTS in fields },
                )
            }
        }

        val backup = LibraryBackup(
            exportedAtSec = nowSec(),
            settings = settings,
            settingsGroups = selection.settingsGroups,
            playlists = playlists,
            smartPlaylists = smart,
            playStats = stats,
            telemetryCounters = telemetry,
            metadata = metadata,
            metadataFields = selection.metadataFields,
        )
        writeText(destDocumentUri, json.encodeToString(LibraryBackup.serializer(), backup))
        InamiResult.Success(Unit)
    }

    override suspend fun inspectBackup(srcDocumentUri: String): InamiResult<BackupPreview> = io {
        val backup = readBackup(srcDocumentUri) ?: return@io InamiResult.Error(IllegalStateException("Cannot read backup"))
        InamiResult.Success(
            BackupPreview(
                settingsGroups = availableSettingsGroups(backup),
                playlists = backup.playlists.orEmpty().map { it.name },
                smartPlaylists = backup.smartPlaylists.orEmpty().map { it.name },
                hasStats = backup.playStats != null || backup.telemetryCounters != null,
                metadataFields = availableMetadataFields(backup),
            ),
        )
    }

    override suspend fun importBackup(
        srcDocumentUri: String,
        selection: BackupImportSelection,
    ): InamiResult<BackupResult> = io {
        val backup = readBackup(srcDocumentUri) ?: return@io InamiResult.Error(IllegalStateException("Cannot read backup"))

        var playlistsRestored = 0
        var settingsGroupsRestored = 0
        var statsRestored = 0
        var metadataRestored = 0

        backup.settings?.let { objectValue ->
            val s = json.decodeFromJsonElement(AppSettings.serializer(), objectValue)
            val present = (objectValue as? JsonObject)?.keys.orEmpty()
            selection.settingsGroups.intersect(availableSettingsGroups(backup)).forEach { group ->
                restoreSettingsGroup(group, s, present)
                settingsGroupsRestored++
            }
        }

        backup.playlists.orEmpty().forEachIndexed { index, pl ->
            if (index !in selection.playlistIndexes) return@forEachIndexed
            val songIds = resolvePaths(pl.songPaths)
            val playlistId = playlistDao.insertPlaylist(
                PlaylistEntity(name = pl.name, createdAtSec = nowSec(), isSmart = false),
            )
            if (songIds.isNotEmpty()) playlistDao.insertMembers(songIds.mapIndexed { i, id ->
                PlaylistSongEntity(playlistId = playlistId, songId = id, position = i)
            })
            playlistsRestored++
        }

        backup.smartPlaylists.orEmpty().forEachIndexed { index, sp ->
            if (index in selection.smartPlaylistIndexes) {
                smartPlaylistDao.insert(SmartPlaylistEntity(name = sp.name, ruleSetJson = sp.ruleSetJson))
                playlistsRestored++
            }
        }

        if (selection.includeStats) {
            val songs = songDao.observeAll().first()
            val byUri = songs.associateBy { it.mediaUri }
            val byTail = songs.associateBy { it.mediaUri.fileTail() }
            backup.playStats.orEmpty().forEach { stat ->
                val song = byUri[stat.songPath] ?: byTail[stat.songPath.fileTail()] ?: return@forEach
                repeat(stat.playCount.coerceAtLeast(0)) { offset ->
                    playStatsDao.record(
                        PlayEventEntity(
                            songId = song.id,
                            playedAtSec = stat.lastPlayedSec - offset,
                            msPlayed = song.durationMs,
                            completed = true,
                        ),
                    )
                }
                statsRestored++
            }
        }

        if (selection.includeStats) {
            backup.telemetryCounters.orEmpty().forEach { counter ->
                telemetryDao.upsert(
                    TelemetryCounterEntity(counter.category, counter.key, counter.value),
                )
                statsRestored++
            }
        }

        val selectedMetadata = selection.metadataFields.intersect(availableMetadataFields(backup))
        if (selectedMetadata.isNotEmpty()) {
            val songs = songDao.observeAll().first()
            val byUri = songs.associateBy { it.mediaUri }
            val byTail = songs.associateBy { it.mediaUri.fileTail() }
            backup.metadata.orEmpty().forEach { item ->
                val song = byUri[item.mediaUri] ?: byTail[item.mediaUri.fileTail()] ?: return@forEach
                val old = metadataDao.get(song.id) ?: MetadataCacheEntity(songId = song.id)
                metadataDao.upsert(old.merge(item, selectedMetadata))
                metadataRestored++
            }
        }

        InamiResult.Success(BackupResult(playlistsRestored, settingsGroupsRestored, statsRestored, metadataRestored))
    }

    /** [present] holds the keys the backup really contains, so settings added after it was made keep their values. */
    private suspend fun restoreSettingsGroup(group: BackupSettingsGroup, s: AppSettings, present: Set<String>) {
        when (group) {
            BackupSettingsGroup.APPEARANCE -> {
                settingsRepository.setNavMode(s.navMode)
                settingsRepository.setThemeMode(s.themeMode)
                settingsRepository.setThemePreset(s.themePresetId)
                settingsRepository.setUseDynamicColor(s.useDynamicColor)
                settingsRepository.setAmoledDark(s.amoledDark)
                settingsRepository.setCustomSeedColor(s.customSeedColor)
                settingsRepository.setColorSource(s.colorSource)
                settingsRepository.setLauncherIcon(s.launcherIconId)
                settingsRepository.setAppDisplayNameOverride(s.appDisplayNameOverride)
                settingsRepository.setUiPreset(s.uiPreset)
                settingsRepository.setAppFont(s.appFont)
                settingsRepository.setAnimationSpeed(s.animationSpeed)
                settingsRepository.setVendorAnimationSpeed(s.vendorAnimationSpeed)
                settingsRepository.setReduceMotion(s.reduceMotion)
                settingsRepository.setCornerRadiusDp(s.cornerRadiusDp)
                settingsRepository.setTabIndicatorStyle(s.tabIndicatorStyle)
                settingsRepository.setActivityIndicatorStyle(s.activityIndicatorStyle)
                settingsRepository.setEnabledTabs(s.enabledTabs)
            }
            BackupSettingsGroup.PLAYER -> {
                settingsRepository.setProgressBarStyle(s.progressBarStyle)
                settingsRepository.setProgressBarStateStyles(s.progressBarStateStyles)
                settingsRepository.setDefaultPlayerLayout(s.defaultPlayerLayout)
                settingsRepository.setFluidProgressEnabled(s.fluidProgressEnabled)
                settingsRepository.setNormalizationMode(s.normalizationMode)
                settingsRepository.setPreAmpDb(s.preAmpDb)
                settingsRepository.setSkipSilence(s.skipSilence)
                settingsRepository.setAutomaticSleepTimerEnabled(s.automaticSleepTimerEnabled)
                settingsRepository.setAutomaticSleepTimerSchedule(s.automaticSleepTimerSchedule)
                settingsRepository.setAutomaticSleepTimerBedtimeMinutes(s.automaticSleepTimerBedtimeMinutes)
                settingsRepository.setAutomaticSleepTimerInactivityChecks(s.automaticSleepTimerInactivityChecks)
                settingsRepository.setSmartShuffleEnabled(s.smartShuffleEnabled)
                settingsRepository.setPlayerCommentButtonEnabled(s.playerCommentButtonEnabled)
                settingsRepository.setPlayerTopShowBack(s.playerTopShowBack)
                settingsRepository.setPlayerTopShowSongProperties(s.playerTopShowSongProperties)
                settingsRepository.setPlayerTopShowSleepTimer(s.playerTopShowSleepTimer)
                settingsRepository.setPlayerTopShowLyrics(s.playerTopShowLyrics)
                settingsRepository.setPlayerTopShowQueue(s.playerTopShowQueue)
                settingsRepository.setPlayerShowShuffle(s.playerShowShuffle)
                settingsRepository.setPlayerShowRepeat(s.playerShowRepeat)
                settingsRepository.setPlayerShowLike(s.playerShowLike)
                settingsRepository.setPlayerShowShare(s.playerShowShare)
                settingsRepository.setPlayerShowDownload(s.playerShowDownload)
                settingsRepository.setPlayerShowLyrics(s.playerShowLyrics)
                settingsRepository.setPlayerBottomPrefAutoArtworkFallback(s.playerBottomPrefAutoArtworkFallback)
                settingsRepository.setPlayerTopBarStyle(s.playerTopBarStyle)
                settingsRepository.setPlayerLikePosition(s.playerLikePosition)
                settingsRepository.setPlayerSleepTimerPosition(s.playerSleepTimerPosition)
                settingsRepository.setPlayerLyricsPosition(s.playerLyricsPosition)
                settingsRepository.setPlayerQueuePosition(s.playerQueuePosition)
                settingsRepository.setPlayerShufflePosition(s.playerShufflePosition)
                settingsRepository.setPlayerRepeatPosition(s.playerRepeatPosition)
                settingsRepository.setPlayerCommentsPosition(s.playerCommentsPosition)
                settingsRepository.setPlayerArtworkTapShowsLyrics(s.playerArtworkTapShowsLyrics)
                settingsRepository.setPlayerAlwaysShowLyrics(s.playerAlwaysShowLyrics)
                settingsRepository.setPlayerCenterTrackInfo(s.playerCenterTrackInfo)
                settingsRepository.setPlayerPlayButtonCornerRadiusDp(s.playerPlayButtonCornerRadiusDp)
                settingsRepository.setPlayerShowSectionSeparator(s.playerShowSectionSeparator)
                if ("playerShowDragHandle" in present) settingsRepository.setPlayerShowDragHandle(s.playerShowDragHandle)
                if ("playerStyle" in present) settingsRepository.updatePlayerLook { it.copy(playerStyle = s.playerStyle) }
                settingsRepository.setPlayerActionOrder(s.playerActionOrder)
                settingsRepository.setNotificationPlayerActions(s.notificationPlayerActions)
                settingsRepository.setHeadGestures(s.headGestures)
                settingsRepository.setSamsungShrinkCoverOnPause(s.samsungShrinkCoverOnPause)
            }
            BackupSettingsGroup.METADATA_AND_LYRICS -> {
                settingsRepository.setAutoEnrichEnabled(s.autoEnrichEnabled)
                settingsRepository.setAutoEnrichOnlineOnly(s.autoEnrichOnlineOnly)
                settingsRepository.setMetadataEnricherOptions(s.metadataEnricherOptions)
                settingsRepository.setFloatingLyricsEnabled(s.floatingLyricsEnabled)
                settingsRepository.setLyricsSource(s.lyricsSource)
                if ("lyricsLook" in present) settingsRepository.setLyricsLook(s.lyricsLook)
                if ("lyricsStyle" in present) settingsRepository.updateLyricsStyle { s.lyricsStyle }
                if ("playerLyricsFontScalePercent" in present) {
                    settingsRepository.setPlayerLyricsFontScalePercent(s.playerLyricsFontScalePercent)
                }
                if ("lyricsTimingOffsetMs" in present) settingsRepository.setLyricsTimingOffsetMs(s.lyricsTimingOffsetMs)
                if ("lyricsLooseFileMatching" in present) settingsRepository.setLyricsLooseFileMatching(s.lyricsLooseFileMatching)
                settingsRepository.setTranslationProvidersEnabled(s.translationProvidersEnabled)
                settingsRepository.setTranslationProviderOrder(s.translationProviderOrder)
                settingsRepository.setTranslationTargetLanguage(s.translationTargetLanguage)
                settingsRepository.setAutoTranslateLyrics(s.autoTranslateLyrics)
                settingsRepository.setAutoSaveTranslations(s.autoSaveTranslations)
                settingsRepository.setShowTranslateIconOnLyrics(s.showTranslateIconOnLyrics)
            }
            BackupSettingsGroup.CUSTOM_PROVIDERS ->
                settingsRepository.setCustomMetadataProviders(s.customMetadataProviders)
            BackupSettingsGroup.DOWNLOADS -> {
                settingsRepository.setDownloadTreeUri(s.downloadTreeUri)
                settingsRepository.setDefaultDownloadFormat(s.defaultDownloadFormat)
                settingsRepository.setMaxConcurrentDownloads(s.maxConcurrentDownloads)
                settingsRepository.setStreamLikeDownloadSource(s.streamLikeDownloadSource)
                settingsRepository.setLegalDisclaimerAccepted(s.legalDisclaimerAccepted)
            }
            BackupSettingsGroup.SERVICES -> {
                settingsRepository.setNetworking(s.networking)
                settingsRepository.setStreamingFallbacks(s.streamingFallbacks)
                settingsRepository.setSoulseekSearchEnabled(s.soulseekSearchEnabled)
                settingsRepository.setSoundCloudSearchEnabled(s.soundCloudSearchEnabled)
                settingsRepository.setStreamingEnabled(s.streamingEnabled)
                settingsRepository.setStrictYouTubeSearchEnabled(s.strictYouTubeSearchEnabled)
                settingsRepository.setEnsureYouTubeMusicResults(s.ensureYouTubeMusicResults)
                settingsRepository.setNewPipeResolveAmount(s.newPipeResolveAmount)
                settingsRepository.setShowExtraSearchInformation(s.showExtraSearchInformation)
                settingsRepository.setDeezerArtistSearchEnabled(s.deezerArtistSearchEnabled)
                settingsRepository.setYtDlpEngineInfo(s.ytDlpVersion, s.ytDlpUpdatedAtMs)
                settingsRepository.setSoulseekUsername(s.soulseekUsername)
                settingsRepository.setScrobblingEnabled(s.scrobblingEnabled)
                settingsRepository.setLastFmPreferences(s.lastFm)
                settingsRepository.setHomeLayout(s.homeLayout)
                settingsRepository.setReplaceSettingsWithProfile(s.replaceSettingsWithProfile)
            }
        }
    }

    private fun readBackup(uri: String): LibraryBackup? = readText(uri)?.let { text ->
        runCatching { json.decodeFromString(LibraryBackup.serializer(), text) }.getOrNull()
    }

    private fun availableSettingsGroups(backup: LibraryBackup): Set<BackupSettingsGroup> = when {
        backup.settings == null -> emptySet()
        backup.settingsGroups.isNotEmpty() -> backup.settingsGroups
        else -> BackupSettingsGroup.entries.toSet() // schema v2 backups contained all settings
    }

    private fun availableMetadataFields(backup: LibraryBackup): Set<BackupMetadataField> = when {
        backup.metadata == null -> emptySet()
        backup.metadataFields.isNotEmpty() -> backup.metadataFields
        else -> BackupMetadataField.entries.toSet() // schema v2 metadata was one indivisible category
    }

    private fun settingKeys(group: BackupSettingsGroup): Set<String> = when (group) {
        BackupSettingsGroup.APPEARANCE -> setOf(
            "navMode", "themeMode", "themePresetId", "useDynamicColor", "amoledDark",
            "customSeedColor", "colorSource", "launcherIconId", "appDisplayNameOverride",
            "uiPreset", "appFont", "animationSpeed", "vendorAnimationSpeed", "reduceMotion", "cornerRadiusDp",
            "tabIndicatorStyle", "activityIndicatorStyle", "enabledTabs",
        )
        BackupSettingsGroup.PLAYER -> setOf(
            "progressBarStyle", "defaultPlayerLayout", "fluidProgressEnabled", "normalizationMode",
            "preAmpDb", "skipSilence", "automaticSleepTimerEnabled",
            "automaticSleepTimerSchedule", "automaticSleepTimerBedtimeMinutes",
            "automaticSleepTimerInactivityChecks", "smartShuffleEnabled", "playerCommentButtonEnabled",
            "playerTopShowBack", "playerTopShowSongProperties", "playerTopShowSleepTimer",
            "playerTopShowLyrics", "playerTopShowQueue",
            "playerShowShuffle", "playerShowRepeat", "playerShowLike", "playerShowShare",
            "playerShowDownload", "playerShowLyrics", "playerBottomPrefAutoArtworkFallback",
            "playerTopBarStyle", "playerLikePosition", "playerSleepTimerPosition",
            "playerLyricsPosition", "playerQueuePosition", "playerShufflePosition",
            "playerRepeatPosition", "playerCommentsPosition",
            "playerArtworkTapShowsLyrics", "playerAlwaysShowLyrics",
            "playerCenterTrackInfo", "playerPlayButtonCornerRadiusDp", "playerShowSectionSeparator",
            "playerShowDragHandle", "playerStyle",
            "playerActionOrder",
            "notificationPlayerActions",
            "samsungShrinkCoverOnPause",
            "headGestures",
        )
        BackupSettingsGroup.METADATA_AND_LYRICS -> setOf(
            "autoEnrichEnabled", "autoEnrichOnlineOnly", "metadataEnricherOptions",
            "floatingLyricsEnabled", "lyricsSource", "lyricsLook", "lyricsStyle", "playerLyricsFontScalePercent",
            "lyricsTimingOffsetMs", "lyricsLooseFileMatching",
            "translationProvidersEnabled", "translationProviderOrder",
            "translationTargetLanguage", "autoTranslateLyrics", "autoSaveTranslations", "showTranslateIconOnLyrics",
        )
        BackupSettingsGroup.CUSTOM_PROVIDERS -> setOf("customMetadataProviders")
        BackupSettingsGroup.DOWNLOADS -> setOf(
            "downloadTreeUri", "defaultDownloadFormat", "maxConcurrentDownloads", "streamLikeDownloadSource",
            "legalDisclaimerAccepted",
        )
        BackupSettingsGroup.SERVICES -> setOf(
            "networking", "streamingFallbacks", "soulseekSearchEnabled", "streamingEnabled", "strictYouTubeSearchEnabled",
            "ensureYouTubeMusicResults",
            "newPipeResolveAmount", "showExtraSearchInformation",
            "deezerArtistSearchEnabled", "ytDlpVersion", "ytDlpUpdatedAtMs", "soulseekUsername",
            "scrobblingEnabled", "lastFm", "homeLayout", "replaceSettingsWithProfile",
        )
    }

    private fun MetadataCacheEntity.merge(
        item: BackupMetadata,
        fields: Set<BackupMetadataField>,
    ): MetadataCacheEntity = copy(
        title = if (BackupMetadataField.TAGS in fields) item.title else title,
        artist = if (BackupMetadataField.TAGS in fields) item.artist else artist,
        album = if (BackupMetadataField.TAGS in fields) item.album else album,
        releaseDate = if (BackupMetadataField.TAGS in fields) item.releaseDate else releaseDate,
        genres = if (BackupMetadataField.TAGS in fields) item.genres.orEmpty() else genres,
        sources = if (BackupMetadataField.TAGS in fields) item.sources.orEmpty() else sources,
        artworkUrl = if (BackupMetadataField.ORIGINAL_COVER_URLS in fields) item.artworkUrl else artworkUrl,
        lyrics = if (BackupMetadataField.LYRICS in fields) item.lyrics else lyrics,
        lyricsOrigin = if (BackupMetadataField.LYRICS in fields) item.lyricsOrigin else lyricsOrigin,
        artistMbid = if (BackupMetadataField.ARTIST_DETAILS in fields) item.artistMbid else artistMbid,
        artistCountry = if (BackupMetadataField.ARTIST_DETAILS in fields) item.artistCountry else artistCountry,
        artistImageUrl = if (BackupMetadataField.ARTIST_DETAILS in fields) item.artistImageUrl else artistImageUrl,
        artistImageSource = if (BackupMetadataField.ARTIST_DETAILS in fields) item.artistImageSource else artistImageSource,
        wikidataId = if (BackupMetadataField.ARTIST_DETAILS in fields) item.wikidataId else wikidataId,
        tumblrUrl = if (BackupMetadataField.ARTIST_DETAILS in fields) item.tumblrUrl else tumblrUrl,
        bandcampUrl = if (BackupMetadataField.ARTIST_DETAILS in fields) item.bandcampUrl else bandcampUrl,
        listeners = if (BackupMetadataField.LISTENERS_AND_POPULARITY in fields) item.listeners else listeners,
        popularity = if (BackupMetadataField.LISTENERS_AND_POPULARITY in fields) item.popularity else popularity,
        trackSmallInfo = if (BackupMetadataField.TRACK_INFO in fields) item.trackSmallInfo else trackSmallInfo,
        trackBigInfo = if (BackupMetadataField.TRACK_INFO in fields) item.trackBigInfo else trackBigInfo,
        notes = if (BackupMetadataField.TRACK_INFO in fields) item.notes.orEmpty() else notes,
        normalTrackDurationMs = if (BackupMetadataField.TRACK_INFO in fields) item.normalTrackDurationMs else normalTrackDurationMs,
        commentsJson = if (BackupMetadataField.COMMENTS in fields) item.commentsJson else commentsJson,
        fetchedAtEpochMs = nowSec() * 1000L,
        enriched = true,
    )

    // --- Path resolution + SAF I/O -----------------------------------------------------------

    private suspend fun resolvePaths(paths: List<String>): List<Long> {
        if (paths.isEmpty()) return emptyList()
        val all = songDao.observeAll().first()
        val byUri = all.associateBy { it.mediaUri }
        val byTail = HashMap<String, SongEntity>(all.size)
        for (s in all) byTail.putIfAbsent(s.mediaUri.fileTail(), s)
        return paths.mapNotNull { p ->
            (byUri[p] ?: byTail[p.fileTail()])?.id
        }
    }

    private fun String.fileTail(): String = substringAfterLast('/').substringBefore('?').lowercase()

    private fun writeText(documentUri: String, content: String) {
        context.contentResolver.openOutputStream(Uri.parse(documentUri), "wt")?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        } ?: error("Cannot open output stream for $documentUri")
    }

    private fun readText(documentUri: String): String? =
        runCatching {
            context.contentResolver.openInputStream(Uri.parse(documentUri))?.use {
                it.readBytes().toString(Charsets.UTF_8)
            }
        }.getOrNull()

    private fun nowSec(): Long = System.currentTimeMillis() / 1000L

    private suspend inline fun <T> io(crossinline block: suspend () -> InamiResult<T>): InamiResult<T> =
        withContext(ioDispatcher) { runCatching { block() }.getOrElse { InamiResult.Error(it) } }
}

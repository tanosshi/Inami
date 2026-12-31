package com.tanos.inami.data.impl

import kotlinx.coroutines.CancellationException
import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.BackupCatalog
import com.tanos.inami.data.BackupCatalogItem
import com.tanos.inami.data.BackupContributor
import com.tanos.inami.data.BackupExportSelection
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupMetadata
import com.tanos.inami.data.BackupMetadataField
import com.tanos.inami.data.BackupPlayEvent
import com.tanos.inami.data.BackupPlayStat
import com.tanos.inami.data.BackupPlaylist
import com.tanos.inami.data.BackupPreview
import com.tanos.inami.data.BackupResult
import com.tanos.inami.data.BackupSettingsGroup
import com.tanos.inami.data.BackupSmartPlaylist
import com.tanos.inami.data.BackupTelemetryCounter
import com.tanos.inami.data.LibraryBackup
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SyncRepository
import com.tanos.inami.data.internal.BackupSongMatcher
import com.tanos.inami.data.internal.SettingsBackupKeys
import com.tanos.inami.data.internal.SettingsDataStore
import com.tanos.inami.data.work.BackupReminder
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.PlayEventEntity
import com.tanos.inami.database.PlayStatsDao
import com.tanos.inami.database.PlaylistDao
import com.tanos.inami.database.PlaylistEntity
import com.tanos.inami.database.PlaylistSongEntity
import com.tanos.inami.database.RecapDao
import com.tanos.inami.database.SmartPlaylistDao
import com.tanos.inami.database.SmartPlaylistEntity
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.SongInfoDao
import com.tanos.inami.database.TelemetryCounterEntity
import com.tanos.inami.database.TelemetryDao
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.corners
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import com.tanos.inami.data.BackupOnlineSong
import com.tanos.inami.database.CrossSyncRemoteItemEntity
import com.tanos.inami.model.onlineSongId
import com.tanos.inami.model.onlineTrackKey
import java.io.IOException

@Singleton
internal class SyncRepositoryImpl @Inject constructor(
    private val downloadFolder: com.tanos.inami.data.DownloadFolderAccess,
    private val backupReminder: BackupReminder,
    @ApplicationContext private val context: Context,
    private val songDao: SongDao,
    private val playlistDao: PlaylistDao,
    private val smartPlaylistDao: SmartPlaylistDao,
    private val database: InamiDatabase,
    private val playStatsDao: PlayStatsDao,
    private val recapDao: RecapDao,
    private val telemetryDao: TelemetryDao,
    private val metadataDao: MetadataCacheDao,
    private val songInfoDao: SongInfoDao,
    private val artistDao: ArtistDao,
    private val settingsRepository: SettingsRepository,
    private val settingsStore: SettingsDataStore,
    private val favoritesBackup: FavoritesBackup,
    private val contributors: Set<@JvmSuppressWildcards BackupContributor>,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : SyncRepository {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        // A backup from a newer version may name a choice this one doesn't have yet.
        coerceInputValues = true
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
        writeText(destDocumentUri, encodeBackup(selection))
        backupReminder.backupWritten()
        InamiResult.Success(Unit)
    }

    override suspend fun backupText(selection: BackupExportSelection): InamiResult<String> = io {
        InamiResult.Success(encodeBackup(selection))
    }

    private suspend fun encodeBackup(selection: BackupExportSelection): String {
        // Also songs whose file is away now: their plays and playlist places belong to the person all the same.
        val songById = songDao.allRows().associateBy { it.id }

        val storedGroups = selection.settingsGroups - BackupSettingsGroup.CUSTOM_PROVIDERS
        val preferences = storedGroups.takeIf { it.isNotEmpty() }?.let { groups ->
            SettingsBackupKeys.export(settingsStore.rawSnapshot(), groups)
        }
        val extras = contributors
            .filter { it.group in selection.settingsGroups }
            .mapNotNull { contributor -> contributor.export()?.let { contributor.id to it } }
            .toMap()
            .takeIf { it.isNotEmpty() }
        // Provider header secrets live outside the settings store, so providers travel decoded, headers included.
        val settings = if (BackupSettingsGroup.CUSTOM_PROVIDERS in selection.settingsGroups) {
            val element = json.encodeToJsonElement(
                AppSettings.serializer(),
                settingsRepository.observeSettings().first(),
            ).jsonObject
            JsonObject(element.filterKeys { it == CUSTOM_PROVIDERS_KEY })
        } else {
            null
        }

        val playlists = selection.playlistIds.takeIf { it.isNotEmpty() }?.let { ids ->
            playlistDao.observePlaylists().first().filter { it.id in ids }.map { pl ->
                val paths = playlistDao.observePlaylistTracks(pl.id).first().map { songById[it.id]?.mediaUri ?: it.mediaUri }
                val online = playlistDao.onlineItems(pl.id).distinctBy { it.remoteTrackId }.map {
                    BackupOnlineSong(it.remoteTrackId, it.sourceUrl, it.title, it.artist, it.durationMs, it.thumbnailUrl)
                }
                BackupPlaylist(name = pl.name, songPaths = paths, onlineSongs = online)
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

        val telemetry = if (selection.includeTelemetry) {
            telemetryDao.all().map { BackupTelemetryCounter(it.category, it.key, it.value, it.firstAtMs, it.lastAtMs) }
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
                    editedFields = entity.editedFields.takeIf { BackupMetadataField.TAGS in fields },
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

        val events = if (selection.includeStats) {
            playStatsDao.allEvents().mapNotNull { event ->
                val path = songById[event.songId]?.mediaUri
                when {
                    path != null -> BackupPlayEvent(path, event.playedAtSec, event.msPlayed, event.completed)
                    event.title == null -> null
                    else -> BackupPlayEvent(
                        "", event.playedAtSec, event.msPlayed, event.completed,
                        event.title, event.artist, event.durationMs, event.sourceUrl,
                    )
                }
            }
        } else null

        val favorites = if (BackupSettingsGroup.LIBRARY in selection.settingsGroups) favoritesBackup.export(songById) else null

        val usedPaths = buildSet {
            favorites?.let { addAll(it.songPaths) }
            playlists?.forEach { addAll(it.songPaths) }
            stats?.forEach { add(it.songPath) }
            events?.forEach { add(it.songPath) }
            metadata?.forEach { add(it.mediaUri) }
        }
        val songRefs = songById.values.filter { it.mediaUri in usedPaths }.map(BackupSongMatcher::refOf)

        val backup = LibraryBackup(
            exportedAtSec = nowSec(),
            settings = settings,
            settingsGroups = selection.settingsGroups,
            preferences = preferences,
            extras = extras,
            playlists = playlists,
            smartPlaylists = smart,
            playStats = stats,
            playEvents = events,
            telemetryCounters = telemetry,
            metadata = metadata,
            metadataFields = selection.metadataFields,
            songs = songRefs.takeIf { it.isNotEmpty() },
            favorites = favorites,
        )
        return json.encodeToString(LibraryBackup.serializer(), backup)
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
                madeAtSec = backup.exportedAtSec.takeIf { it > 0 },
            ),
        )
    }

    override suspend fun importBackup(
        srcDocumentUri: String,
        selection: BackupImportSelection,
    ): InamiResult<BackupResult> = io {
        val backup = readBackup(srcDocumentUri) ?: return@io InamiResult.Error(IllegalStateException("Cannot read backup"))

        var playlistsRestored = 0
        var statsRestored = 0
        var metadataRestored = 0

        val settingsGroups = selection.settingsGroups.intersect(availableSettingsGroups(backup))
        // Read before anything is written: a backup that can't be understood changes nothing.
        val decodedSettings = backup.settings?.let { json.decodeFromJsonElement(AppSettings.serializer(), it) }

        val library = songDao.allRows().filterNot { it.isDeleted }.sortedBy { it.isUnavailable }
        val libraryById = library.associateBy(SongEntity::id)
        val matcher = BackupSongMatcher(library, backup.songs.orEmpty())

        val chosenPlaylists = backup.playlists.orEmpty().filterIndexed { index, _ -> index in selection.playlistIndexes }
        val playlistsToRestore = chosenPlaylists.map { playlist ->
            RestoredPlaylist(playlist.name, playlist.songPaths.mapNotNull(matcher::resolve), playlist.onlineSongs)
        }
        val existingPlaylists = playlistDao.observePlaylists().first()
            .filter { existing -> playlistsToRestore.any { it.name == existing.name } }
            .mapTo(HashSet()) { playlist ->
                Triple(
                    playlist.name,
                    playlistDao.observePlaylistTracks(playlist.id).first().map { it.id },
                    playlistDao.onlineItems(playlist.id).mapTo(HashSet()) { it.remoteTrackId },
                )
            }
        val existingSmart = smartPlaylistDao.observeAll().first().map { it.name to it.ruleSetJson }.toSet()

        val existingEvents = if (selection.includeStats) playStatsDao.allEvents() else emptyList()
        val selectedMetadata = selection.metadataFields.intersect(availableMetadataFields(backup))

        database.withTransaction {
            playlistsToRestore.forEach { restored ->
                if (Triple(restored.name, restored.songIds, restored.onlineIds) in existingPlaylists) return@forEach
                val playlistId = playlistDao.insertPlaylist(
                    PlaylistEntity(name = restored.name, createdAtSec = nowSec(), isSmart = false),
                )
                if (restored.songIds.isNotEmpty()) playlistDao.insertMembers(restored.songIds.mapIndexed { i, id ->
                    PlaylistSongEntity(playlistId = playlistId, songId = id, position = i)
                })
                if (restored.onlineSongs.isNotEmpty()) {
                    playlistDao.upsertResolvedItems(restored.onlineSongs.mapIndexed { i, song -> song.toPlaylistRow(playlistId, i) })
                }
                playlistsRestored++
            }

            backup.smartPlaylists.orEmpty().forEachIndexed { index, sp ->
                if (index in selection.smartPlaylistIndexes && (sp.name to sp.ruleSetJson) !in existingSmart) {
                    smartPlaylistDao.insert(SmartPlaylistEntity(name = sp.name, ruleSetJson = sp.ruleSetJson))
                    playlistsRestored++
                }
            }

            if (selection.includeStats) {
                statsRestored += restorePlays(backup, matcher, existingEvents, library)
                // Restored plays enter through recordAll, so the year fold is rebuilt from them once.
                recapDao.rebuildFromPlayEvents()
                backup.telemetryCounters.orEmpty().forEach { counter ->
                    val current = telemetryDao.get(counter.category, counter.key)
                    telemetryDao.upsert(
                        TelemetryCounterEntity(
                            category = counter.category,
                            key = counter.key,
                            value = maxOf(counter.value, current?.value ?: 0L),
                            firstAtMs = listOfNotNull(counter.firstAtMs, current?.firstAtMs).filter { it > 0L }.minOrNull() ?: 0L,
                            lastAtMs = maxOf(counter.lastAtMs, current?.lastAtMs ?: 0L),
                        ),
                    )
                    statsRestored++
                }
            }

            if (selectedMetadata.isNotEmpty()) {
                backup.metadata.orEmpty().forEach { item ->
                    val songId = matcher.resolve(item.mediaUri) ?: return@forEach
                    val old = metadataDao.get(songId) ?: MetadataCacheEntity(songId = songId)
                    val merged = old.merge(item, selectedMetadata)
                    metadataDao.upsert(merged)
                    if (BackupMetadataField.ARTIST_DETAILS in selectedMetadata) {
                        val artistName = merged.artist?.trim()?.takeIf { it.isNotBlank() }
                            ?: libraryById[songId]?.artist
                        if (!artistName.isNullOrBlank()) {
                            artistDao.getByName(artistName)?.let { artist ->
                                val updated = artist.copy(
                                    mbid = merged.artistMbid?.takeIf { it.isNotBlank() } ?: artist.mbid,
                                    country = merged.artistCountry?.takeIf { it.isNotBlank() } ?: artist.country,
                                    imageUri = merged.artistImageUrl?.takeIf { it.isNotBlank() } ?: artist.imageUri,
                                )
                                if (updated != artist) artistDao.update(updated)
                            }
                        }
                    }
                    metadataRestored++
                }
                songInfoDao.markFoundFromCache()
            }
        }

        // After the library, which is restored whole or not at all.
        val favorites = backup.favorites?.takeIf { BackupSettingsGroup.LIBRARY in settingsGroups }
        val settingsGroupsRestored = settingsStore.allOrNothing {
            favorites?.let { favoritesBackup.restore(it, matcher) }
            restoreSettings(backup, settingsGroups, decodedSettings)
        }
        val notFound = (chosenPlaylists.flatMap { it.songPaths } + favorites?.songPaths.orEmpty())
            .distinct()
            .count { matcher.resolve(it) == null }

        InamiResult.Success(BackupResult(playlistsRestored, settingsGroupsRestored, statsRestored, metadataRestored, notFound))
    }

    /** Returns how many groups were restored. */
    private suspend fun restoreSettings(backup: LibraryBackup, groups: Set<BackupSettingsGroup>, decoded: AppSettings?): Int {
        val storedPreferences = backup.preferences
        if (storedPreferences == null) {
            if (decoded == null) return 0
            groups.forEach { group -> restoreSettingsGroup(group, decoded, backup.settings.orEmpty().keys) }
            return groups.size
        }
        val restored = HashSet<BackupSettingsGroup>()
        val storedGroups = groups - BackupSettingsGroup.CUSTOM_PROVIDERS
        if (storedGroups.isNotEmpty()) {
            contributors.forEach { contributor ->
                if (contributor.group !in storedGroups) return@forEach
                val data = backup.extras?.get(contributor.id) ?: return@forEach
                contributor.restore(data)
                restored += contributor.group
            }
            settingsStore.editRaw { prefs -> restored += SettingsBackupKeys.restore(prefs, storedPreferences, storedGroups) }
            // The launcher alias is a component switch, not a stored value, so it is applied again.
            if (BackupSettingsGroup.APPEARANCE in restored) {
                val current = settingsStore.settings.first()
                settingsRepository.setLauncherIdentity(current.launcherIconId, current.launcherNameId)
            }
        }
        if (BackupSettingsGroup.CUSTOM_PROVIDERS in groups && decoded != null) {
            restoreSettingsGroup(BackupSettingsGroup.CUSTOM_PROVIDERS, decoded, backup.settings.orEmpty().keys)
            restored += BackupSettingsGroup.CUSTOM_PROVIDERS
        }
        return restored.size
    }

    /**
     * Restores a group from decoded settings, the format of backups before schema 6 and of custom providers.
     * [present] holds the keys the backup really contains, so settings added after it was made keep their values.
     */
    private suspend fun restoreSettingsGroup(group: BackupSettingsGroup, s: AppSettings, present: Set<String>) {
        when (group) {
            BackupSettingsGroup.PLAYBACK, BackupSettingsGroup.LIBRARY, BackupSettingsGroup.WIDGETS -> Unit
            BackupSettingsGroup.APPEARANCE -> {
                settingsRepository.setNavMode(s.navMode)
                settingsRepository.setThemeMode(s.themeMode)
                settingsRepository.setThemePreset(s.themePresetId)
                settingsRepository.setUseDynamicColor(s.useDynamicColor)
                settingsRepository.setAmoledDark(s.amoledDark)
                settingsRepository.setCustomSeedColor(s.customSeedColor)
                settingsRepository.setLauncherIdentity(s.launcherIconId, s.launcherNameId)
                settingsRepository.setUiPreset(s.uiPreset)
                settingsRepository.setAppFont(s.appFont)
                settingsRepository.setAnimationSpeed(s.animationSpeed)
                settingsRepository.setVendorAnimationSpeed(s.vendorAnimationSpeed)
                settingsRepository.setReduceMotion(s.reduceMotion)
                settingsRepository.updateCorners { now ->
                    if ("cornerOverrides" in present) s.corners else now.copy(general = s.cornerRadiusDp)
                }
                settingsRepository.setTabIndicatorStyle(s.tabIndicatorStyle)
                settingsRepository.setNavRailSide(s.navRailSide)
                settingsRepository.setSideNavStyle(s.sideNavStyle)
                settingsRepository.setBottomBarStyle(s.bottomBarStyle)
                settingsRepository.setBottomBarLabels(s.bottomBarLabels)
                settingsRepository.setBottomBarAlbumBackdrop(s.bottomBarAlbumBackdrop)
                settingsRepository.setMiniPlayerSkipButton(s.miniPlayerSkipButton)
                settingsRepository.setMiniPlayerPlayButtonFilled(s.miniPlayerPlayButtonFilled)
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
                settingsRepository.setFadeOnPause(s.fadeOnPause)
                settingsRepository.setPlayOnHeadphones(s.playOnHeadphones)
                settingsRepository.setPlayAlongsideApps(s.playAlongsideApps)
                settingsRepository.setSongGapSeconds(s.songGapSeconds)
                settingsRepository.setSoundShape(s.soundShape)
                settingsRepository.setPlaybackRate(s.playbackRate)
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
                if ("classicPlayerStyle" in present) {
                    settingsRepository.updatePlayerLook { it.copy(classicPlayerStyle = s.classicPlayerStyle) }
                }
                settingsRepository.setPlayerActionOrder(s.playerActionOrder)
                settingsRepository.setNotificationPlayerActions(s.notificationPlayerActions)
                if ("notificationSmallIcon" in present) {
                    settingsRepository.setNotificationSmallIcon(s.notificationSmallIcon)
                }
                settingsRepository.setHeadGestures(s.headGestures)
                settingsRepository.setDiscodShrinkCoverOnPause(s.discodShrinkCoverOnPause)
            }
            BackupSettingsGroup.METADATA_AND_LYRICS -> {
                settingsRepository.setAutoEnrichEnabled(s.autoEnrichEnabled)
                settingsRepository.setAutoEnrichOnlineOnly(s.autoEnrichOnlineOnly)
                settingsRepository.setMetadataEnricherOptions(s.metadataEnricherOptions)
                settingsRepository.setFloatingLyricsEnabled(s.floatingLyricsEnabled)
                if ("floatingLyrics" in present) settingsRepository.updateFloatingLyrics { s.floatingLyrics }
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
                settingsRepository.setAutomaticUpdateCheck(s.automaticUpdateCheck)
                settingsRepository.setShowTranslateIconOnLyrics(s.showTranslateIconOnLyrics)
                if ("translatedLyricsPlace" in present) settingsRepository.setTranslatedLyricsPlace(s.translatedLyricsPlace)
                if ("lyricsRomanization" in present) settingsRepository.setLyricsRomanization(s.lyricsRomanization)
            }
            BackupSettingsGroup.CUSTOM_PROVIDERS ->
                settingsRepository.setCustomMetadataProviders(s.customMetadataProviders)
            BackupSettingsGroup.DOWNLOADS -> {
                downloadFolder.restoreFromBackup(s.downloadTreeUri)
                settingsRepository.setDefaultDownloadFormat(s.defaultDownloadFormat)
                settingsRepository.setMaxConcurrentDownloads(s.maxConcurrentDownloads)
                settingsRepository.setDownloadOnWifiOnly(s.downloadOnWifiOnly)
                settingsRepository.setStreamLikeDownloadSource(s.streamLikeDownloadSource)
                settingsRepository.setLegalDisclaimerAccepted(s.legalDisclaimerAccepted)
            }
            BackupSettingsGroup.SERVICES -> {
                settingsRepository.setNetworking(s.networking)
                settingsRepository.setStreamingFallbacks(s.streamingFallbacks)
                settingsRepository.setSoulseekSearchEnabled(s.soulseekSearchEnabled)
                settingsRepository.setSoulseekStreamingEnabled(s.soulseekStreamingEnabled)
                settingsRepository.setSoundCloudSearchEnabled(s.soundCloudSearchEnabled)
                settingsRepository.setStreamingEnabled(s.streamingEnabled)
                settingsRepository.setStrictYouTubeSearchEnabled(s.strictYouTubeSearchEnabled)
                settingsRepository.setEnsureYouTubeMusicResults(s.ensureYouTubeMusicResults)
                settingsRepository.setNewPipeResolveAmount(s.newPipeResolveAmount)
                settingsRepository.setYouTubeDns(s.youTubeDns)
                settingsRepository.setYtDlpAutoUpdate(s.ytDlpAutoUpdate)
                settingsRepository.setAiMusic(s.aiMusic)
                settingsRepository.setHideExplicitSongs(s.hideExplicitSongs)
                settingsRepository.setShowExtraSearchInformation(s.showExtraSearchInformation)
                settingsRepository.setDeezerArtistSearchEnabled(s.deezerArtistSearchEnabled)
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
        backup.preferences != null -> backup.settingsGroups.filterTo(HashSet()) { group ->
            if (group == BackupSettingsGroup.CUSTOM_PROVIDERS) backup.settings?.containsKey(CUSTOM_PROVIDERS_KEY) == true else true
        }
        backup.settings == null -> emptySet()
        backup.settingsGroups.isNotEmpty() -> backup.settingsGroups intersect BackupSettingsGroup.legacy
        else -> BackupSettingsGroup.legacy // schema v2 backups contained all settings
    }

    private fun availableMetadataFields(backup: LibraryBackup): Set<BackupMetadataField> = when {
        backup.metadata == null -> emptySet()
        backup.metadataFields.isNotEmpty() -> backup.metadataFields
        else -> BackupMetadataField.entries.toSet() // schema v2 metadata was one indivisible category
    }

    /** Details the backup doesn't have stay as they are: they may have been found after it was made. */
    private fun MetadataCacheEntity.merge(
        item: BackupMetadata,
        fields: Set<BackupMetadataField>,
    ): MetadataCacheEntity {
        fun <T : Any> pick(field: BackupMetadataField, saved: T?, current: T?): T? =
            saved?.takeIf { field in fields && (it as? String)?.isBlank() != true } ?: current

        fun text(field: BackupMetadataField, saved: String?, current: String): String = pick(field, saved, current).orEmpty()
        val takesLyrics = BackupMetadataField.LYRICS in fields && !item.lyrics.isNullOrBlank()
        return copy(
            title = pick(BackupMetadataField.TAGS, item.title, title),
            artist = pick(BackupMetadataField.TAGS, item.artist, artist),
            album = pick(BackupMetadataField.TAGS, item.album, album),
            releaseDate = pick(BackupMetadataField.TAGS, item.releaseDate, releaseDate),
            genres = text(BackupMetadataField.TAGS, item.genres, genres),
            sources = text(BackupMetadataField.TAGS, item.sources, sources),
            editedFields = text(BackupMetadataField.TAGS, item.editedFields, editedFields),
            artworkUrl = pick(BackupMetadataField.ORIGINAL_COVER_URLS, item.artworkUrl, artworkUrl),
            lyrics = if (takesLyrics) item.lyrics else lyrics,
            lyricsOrigin = if (takesLyrics) item.lyricsOrigin else lyricsOrigin,
            artistMbid = pick(BackupMetadataField.ARTIST_DETAILS, item.artistMbid, artistMbid),
            artistCountry = pick(BackupMetadataField.ARTIST_DETAILS, item.artistCountry, artistCountry),
            artistImageUrl = pick(BackupMetadataField.ARTIST_DETAILS, item.artistImageUrl, artistImageUrl),
            artistImageSource = pick(BackupMetadataField.ARTIST_DETAILS, item.artistImageSource, artistImageSource),
            wikidataId = pick(BackupMetadataField.ARTIST_DETAILS, item.wikidataId, wikidataId),
            tumblrUrl = pick(BackupMetadataField.ARTIST_DETAILS, item.tumblrUrl, tumblrUrl),
            bandcampUrl = pick(BackupMetadataField.ARTIST_DETAILS, item.bandcampUrl, bandcampUrl),
            listeners = pick(BackupMetadataField.LISTENERS_AND_POPULARITY, item.listeners, listeners),
            popularity = pick(BackupMetadataField.LISTENERS_AND_POPULARITY, item.popularity, popularity),
            trackSmallInfo = pick(BackupMetadataField.TRACK_INFO, item.trackSmallInfo, trackSmallInfo),
            trackBigInfo = pick(BackupMetadataField.TRACK_INFO, item.trackBigInfo, trackBigInfo),
            notes = text(BackupMetadataField.TRACK_INFO, item.notes, notes),
            normalTrackDurationMs = pick(BackupMetadataField.TRACK_INFO, item.normalTrackDurationMs, normalTrackDurationMs),
            commentsJson = pick(BackupMetadataField.COMMENTS, item.commentsJson, commentsJson),
            fetchedAtEpochMs = nowSec() * 1000L,
            enriched = true,
        )
    }

    private class RestoredPlaylist(val name: String, val songIds: List<Long>, val onlineSongs: List<BackupOnlineSong>) {
        val onlineIds: Set<String> = onlineSongs.mapTo(HashSet()) { it.id }
    }

    private fun BackupOnlineSong.toPlaylistRow(playlistId: Long, position: Int) = CrossSyncRemoteItemEntity(
        provider = "RESOLVED",
        remotePlaylistId = "local:$playlistId",
        remoteTrackId = id,
        position = position,
        addedAtSec = nowSec(),
        sourceUrl = sourceUrl,
        title = title,
        artist = artist,
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
    )

    // --- Path resolution + SAF I/O -----------------------------------------------------------

    private suspend fun resolvePaths(paths: List<String>): List<Long> {
        if (paths.isEmpty()) return emptyList()
        val matcher = BackupSongMatcher(songDao.observeAll().first())
        return paths.mapNotNull(matcher::resolve)
    }

    /**
     * Exact events are merged by (song, time), so restoring the same backup again adds nothing. Older backups
     * only hold a count per song: only the plays the library is missing are added.
     */
    private suspend fun restorePlays(
        backup: LibraryBackup,
        matcher: BackupSongMatcher,
        existing: List<PlayEventEntity>,
        library: List<SongEntity>,
    ): Int {
        val events = backup.playEvents
        if (events != null) {
            val known = existing.mapTo(HashSet()) { it.songId to it.playedAtSec }
            existing.forEach { event -> event.title?.let { known += goneSongId(it, event.artist) to event.playedAtSec } }
            val refs = backup.songs.orEmpty().associateBy { it.path }
            val added = events.mapNotNull { event ->
                val ref = refs[event.songPath]
                val title = event.title ?: ref?.title
                val librarySong = matcher.resolve(event.songPath)
                // A song this phone doesn't have keeps its place in the history under its name.
                val songId = librarySong ?: title?.let { goneSongId(it, event.artist ?: ref?.artist) } ?: return@mapNotNull null
                if (!known.add(songId to event.playedAtSec)) return@mapNotNull null
                PlayEventEntity(
                    songId = songId,
                    playedAtSec = event.playedAtSec,
                    msPlayed = event.msPlayed,
                    completed = event.completed,
                    title = title.takeIf { librarySong == null },
                    artist = (event.artist ?: ref?.artist).takeIf { librarySong == null },
                    durationMs = (event.durationMs ?: ref?.durationMs).takeIf { librarySong == null },
                    sourceUrl = event.sourceUrl.takeIf { librarySong == null },
                )
            }
            if (added.isNotEmpty()) {
                playStatsDao.recordAll(added)
                playStatsDao.fillMissingEventDetails()
            }
            return added.distinctBy { it.songId }.size
        }

        val completedCounts = existing.filter { it.completed }.groupingBy { it.songId }.eachCount().toMutableMap()
        val durations = library.associate { it.id to it.durationMs }
        var restored = 0
        backup.playStats.orEmpty().forEach { stat ->
            val songId = matcher.resolve(stat.songPath) ?: return@forEach
            val missing = stat.playCount - (completedCounts[songId] ?: 0)
            if (missing <= 0) return@forEach
            playStatsDao.recordAll(
                List(missing) { offset ->
                    PlayEventEntity(
                        songId = songId,
                        playedAtSec = stat.lastPlayedSec - offset,
                        msPlayed = durations[songId] ?: 0L,
                        completed = true,
                    )
                },
            )
            completedCounts[songId] = stat.playCount
            restored++
        }
        if (restored > 0) playStatsDao.fillMissingEventDetails()
        return restored
    }

    private fun goneSongId(title: String, artist: String?): Long = onlineSongId(onlineTrackKey(title, artist.orEmpty()))

    private fun writeText(documentUri: String, content: String) {
        val document = Uri.parse(documentUri)
        val before = runCatching { context.contentResolver.openInputStream(document)?.use { it.readBytes() } }.getOrNull()
        fun write(bytes: ByteArray) {
            context.contentResolver.openOutputStream(document, "wt")?.use { it.write(bytes) }
                ?: error("Cannot open output stream for $documentUri")
        }
        try {
            write(content.toByteArray(Charsets.UTF_8))
        } catch (error: IOException) {
            // The person may have chosen an older backup to write over; half a file must not take its place.
            if (before != null && before.isNotEmpty()) runCatching { write(before) }
            throw error
        }
    }

    private fun readText(documentUri: String): String? =
        runCatching {
            context.contentResolver.openInputStream(Uri.parse(documentUri))?.use {
                it.readBytes().toString(Charsets.UTF_8)
            }
        }.getOrNull()

    private fun nowSec(): Long = System.currentTimeMillis() / 1000L

    private suspend inline fun <T> io(crossinline block: suspend () -> InamiResult<T>): InamiResult<T> =
        withContext(ioDispatcher) {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                InamiResult.Error(error)
            }
        }

    private companion object {
        const val CUSTOM_PROVIDERS_KEY = "customMetadataProviders"
    }
}

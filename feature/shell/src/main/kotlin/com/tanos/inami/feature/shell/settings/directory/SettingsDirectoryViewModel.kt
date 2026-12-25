package com.tanos.inami.feature.shell.settings.directory

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.ambience.AmbienceController
import com.tanos.inami.ambience.AmbienceStatus
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.deviceLanguageCode
import com.tanos.inami.common.diagnostics.CrashReports
import com.tanos.inami.common.timeAgo
import com.tanos.inami.data.DiscordPresenceRepository
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.LastFmAccessRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.data.PhoneMemory
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SongInfoCounts
import com.tanos.inami.data.SoulseekStandingSource
import com.tanos.inami.data.StorageSenseRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.news.AppNews
import com.tanos.inami.data.news.InstalledRelease
import com.tanos.inami.designsystem.isDynamicColorSupported
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.readableTreeUri
import com.tanos.inami.feature.shell.settings.songinfo.songInfoCard
import com.tanos.inami.feature.shell.settings.songinfo.songInfoKinds
import com.tanos.inami.feature.shell.storage.formatBytes
import com.tanos.inami.feature.widget.glance.WidgetReceivers
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DiscordFailure
import com.tanos.inami.model.DiscordPresenceStatus
import com.tanos.inami.model.SoulseekAccess
import com.tanos.inami.playback.SleepTimerController
import com.tanos.inami.playback.audio.AndroidOutputRouteMonitor
import com.tanos.inami.playback.headgesture.GalaxyBudsSeen
import com.tanos.inami.remote.android.RemoteHostController
import com.tanos.inami.remote.android.client.ActiveBackend
import com.tanos.inami.remote.session.InamiSession
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import java.util.Optional
import javax.inject.Inject
import kotlin.jvm.optionals.getOrNull

/** How everything stands, one line per page. A page is missing from [lines] until its line is known. */
@HiltViewModel
internal class SettingsDirectoryViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    settingsRepository: SettingsRepository,
    music: MusicRepository,
    library: LibraryRepository,
    metadata: MetadataService,
    downloads: DownloadRepository,
    private val storage: StorageSenseRepository,
    outputs: AndroidOutputRouteMonitor,
    ambience: AmbienceController,
    sleepTimer: SleepTimerController,
    lastFm: LastFmRepository,
    lastFmAccess: LastFmAccessRepository,
    discord: DiscordPresenceRepository,
    accounts: OnlineAccounts,
    soulseek: Optional<Lazy<SoulseekStandingSource>>,
    remoteDevices: ActiveBackend,
    private val remoteHost: Lazy<RemoteHostController>,
    phone: PhoneMemory,
    buds: GalaxyBudsSeen,
    news: AppNews,
    private val installed: InstalledRelease,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val settings = settingsRepository.observeSettings()

    /** Null while this phone shows its own library, and until Remote has started. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val controlledDevice: Flow<String?> = remoteDevices.clientSettings.flatMapLatest { client ->
        client?.sessionManager?.activeSession?.map { (it as? InamiSession.Remote)?.device?.displayName } ?: flowOf(null)
    }.distinctUntilChanged()

    val galaxyBudsSeen: StateFlow<Boolean> =
        buds.seen.stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_MS), false)

    private val sources: List<Pair<SettingsCategory, Flow<String?>>> = listOf(
        SettingsCategory.LIBRARY to combine(music.observeSongCount(), library.observeScanState(), library.observeSafTrees()) { songs, scan, folders ->
            libraryLine(songs, scan, folders.size)
        },
        SettingsCategory.METADATA to combine(
            metadata.observeSongInfoCounts().map<_, SongInfoCounts?> { it }.onStart { emit(null) },
            settings.map { it.songInfoKinds() }.distinctUntilChanged(),
            library.observeScanState().map { it is ScanState.Scanning }.distinctUntilChanged(),
            metadata.state,
            metadata.enrichmentRun,
            ::songInfoCard,
        ).mapNotNull(::songInfoLine),
        SettingsCategory.DOWNLOADS to combine(
            downloads.observeActiveDownloadCount(),
            settings.map { it.downloadTreeUri }.distinctUntilChanged(),
        ) { active, folder -> downloadsLine(active, folder?.let(::readableTreeUri)) },
        SettingsCategory.STORAGE to merge(
            // Last run's size stands in until this run has measured.
            flow { if (storage.latest.value == null) storage.lastKnownBytes()?.let { emit(it) } },
            storage.latest.filterNotNull().map { it.inami.totalBytes },
            flow { measureStorage() },
        ).map { bytes -> "Inami uses ${formatBytes(context, bytes)}" },
        SettingsCategory.PLAYBACK to combine(settings, sleepTimer.state.map(::sleepTimerLine).distinctUntilChanged(), ::playbackLine),
        SettingsCategory.EXTERNAL_AUDIO to outputs.path.map { outputLine(it.route) },
        SettingsCategory.HEAD_GESTURES to settings.map { if (it.headGestures.enabled) "On" else "Off" },
        SettingsCategory.AMBIENCE to ambience.state.map {
            "${it.sound.label} · ${if (it.status == AmbienceStatus.HELD) "paused" else if (it.isOn) "on" else "off"}"
        },
        SettingsCategory.PERSONALIZATION to settings.map { lookLine(it, isDynamicColorSupported) },
        SettingsCategory.HOME to settings.map(::tabsLine),
        SettingsCategory.PLAYER to settings.map(::playerLine),
        SettingsCategory.LYRICS to settings.map { lyricsLine(it, deviceLanguageCode(context)) },
        SettingsCategory.WIDGETS to flow { emit(widgetsLine(WidgetReceivers.installed(context).size)) }.flowOn(ioDispatcher),
        SettingsCategory.PROVIDERS to combine(
            settings,
            accounts.connections,
            combine(lastFm.observeProfile(), lastFmAccess.state) { profile, access ->
                ConnectedService("Last.fm", profile.isLoggedIn, "needs a working key".takeIf { profile.isLoggedIn && access.keyProblem != null })
            },
            discord.state.map { state ->
                val expired = (state.status as? DiscordPresenceStatus.Failed)?.failure == DiscordFailure.SESSION_EXPIRED
                ConnectedService("Discord", state.account != null && state.enabled, "needs a new sign-in".takeIf { expired })
            }.distinctUntilChanged(),
            soulseek.getOrNull()?.let { source ->
                flow { emitAll(source.get().standing.map<_, SoulseekAccess?> { it.access }) }.onStart { emit(null) }.flowOn(ioDispatcher)
            } ?: flowOf(null),
        ) { settings, connections, lastFmService, discordService, soulseekAccess ->
            accountsLine(
                listOf(
                    youTubeService(settings, connections.youtubeMusic),
                    ConnectedService("SoundCloud", settings.soundCloudSearchEnabled),
                    soulseekService(settings, soulseekAccess),
                    spotifyService(settings, connections.spotify),
                    lastFmService,
                    discordService,
                ),
            )
        },
        SettingsCategory.REMOTE to flow {
            // Building the host opens its key store, so it never happens on the main thread.
            val host = remoteHost.get()
            emitAll(
                combine(controlledDevice, host.settingsStore.settings, host.status) { device, remote, status ->
                    remoteLine(device, remote.enabled, status.connectedClients)
                },
            )
        }.flowOn(ioDispatcher),
        SettingsCategory.NOTIFICATIONS to flowOf(null),
        SettingsCategory.NETWORKING to settings.map {
            when {
                it.networking.offlineMode -> "Offline mode is on"
                it.networking.dataSaver -> "Data saver is on"
                else -> "Offline mode is off"
            }
        },
        SettingsCategory.BACKUP_SYNC to phone.lastBackupAtMs.map { at -> if (at == null) "No backup yet" else "Last backup ${timeAgo(at)}" },
        SettingsCategory.DIAGNOSTICS to flow {
            val crash = CrashReports.list(context).firstOrNull()
            emit("A crash report is ready to send".takeIf { crash != null && System.currentTimeMillis() - crash.timeMillis < CRASH_NEWS_MS })
        }.flowOn(ioDispatcher),
        SettingsCategory.ABOUT to news.update.map { newer ->
            if (newer != null) "Version ${newer.version} is out" else "Version ${installed.version}"
        },
    )

    val lines: StateFlow<Map<SettingsCategory, String?>> = combine(
        sources.map { (page, line) ->
            line.distinctUntilChanged()
                .map<_, Pair<SettingsCategory, String?>?> { page to it }
                // A page whose state can't be read still says what it is for.
                .catch { emit(page to null) }
                .onStart { emit(null) }
        },
    ) { known -> known.filterNotNull().toMap() }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_MS), emptyMap())

    /** Walks Inami's folders, so it waits until the page has settled and an old answer has grown stale. */
    private suspend fun measureStorage() {
        if (storage.latest.value == null) delay(SETTLE_MS)
        storage.measureIfOlderThan(STORAGE_STALE_MS)
    }

    private companion object {
        const val KEEP_MS = 5_000L
        const val SETTLE_MS = 600L
        const val STORAGE_STALE_MS = 10 * 60_000L
        const val CRASH_NEWS_MS = 7 * 24 * 60 * 60_000L
    }
}

private fun youTubeService(settings: AppSettings, connection: YouTubeMusicConnection) = ConnectedService(
    name = "YouTube",
    on = settings.streamingEnabled,
    needs = "needs a new sign-in".takeIf { settings.streamingEnabled && connection is YouTubeMusicConnection.Error },
)

private fun spotifyService(settings: AppSettings, connection: YouTubeMusicConnection) = ConnectedService(
    name = "Spotify",
    on = connection is YouTubeMusicConnection.Connected,
    needs = when {
        connection is YouTubeMusicConnection.Error -> "needs a new sign-in"
        connection is YouTubeMusicConnection.Connected && !settings.streamingEnabled -> "needs YouTube"
        else -> null
    },
)

private fun soulseekService(settings: AppSettings, access: SoulseekAccess?) = ConnectedService(
    name = "Soulseek",
    on = settings.soulseekEnabled,
    needs = when {
        !settings.soulseekEnabled -> null
        access == SoulseekAccess.SIGNED_OUT -> "needs a sign-in"
        access == SoulseekAccess.SHARING_OFF -> "is locked"
        else -> null
    },
)

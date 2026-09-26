package com.tanos.inami.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.shell.nav.*
import com.tanos.inami.feature.shell.settings.remote.RemoteClientSettingsController
import com.tanos.inami.platform.InamiLayoutMode
import com.tanos.inami.platform.PlatformInfo
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.session.*
import com.tanos.inami.remote.ui.*
import kotlinx.coroutines.launch

/** A new services object replaces the store even when the device ID is unchanged. */
internal class BackendLifetimeKey(val services: InamiBackendServices) {
    override fun equals(other: Any?) = other is BackendLifetimeKey && services === other.services
    override fun hashCode() = services.key.hashCode()
}

internal class BackendViewModelOwner : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    fun close() = viewModelStore.clear()
}

data class BackendUiPolicy(
    val remote: Boolean = false,
    val capabilities: RemoteCapabilities = LocalBackendServices.LOCAL_CAPABILITIES,
    val connected: Boolean = true,
    val artworkAllowed: Boolean = capabilities.artwork,
) {
    val playback get() = connected && capabilities.playback
    val queueEditing get() = connected && capabilities.queueEditing
    val favoritesEditing get() = connected && capabilities.favoritesEditing
    val playlistEditing get() = connected && capabilities.playlistEditing
    val localFiles get() = !remote
    /** Moving songs to the recycle bin: this device's own, or the host's when it allows file actions (G08). */
    val recycleSongs get() = !remote || (connected && capabilities.fileActions)
    /** The other device's own tag editor (G11); this device's songs use the normal tag editor. */
    val remoteSongInfo get() = remote && connected && capabilities.metadataEditing && capabilities.libraryBrowsing
    /** "Download on <device>" (G02): the other device downloads its own online songs. */
    val remoteDownloads get() = remote && connected && capabilities.downloads && capabilities.libraryBrowsing
}

internal val LocalActiveDependencies = staticCompositionLocalOf<AppDependencies?> { null }
val LocalBackendUiPolicy = staticCompositionLocalOf { BackendUiPolicy() }
val LocalDeviceControls = staticCompositionLocalOf<DeviceControls?> { null }
internal val LocalSettingsDependencies = staticCompositionLocalOf<AppDependencies?> { null }
internal val LocalRemoteHostSettings =
    staticCompositionLocalOf<com.tanos.inami.feature.shell.settings.remote.RemoteHostSettingsController?> { null }

class DeviceControls(
    val client: RemoteClientSettingsController,
    val showSelector: () -> Unit,
    /**
     * Runs a handover in the root's scope, which outlives the backend the handover replaces, and shows why
     * it failed.
     */
    val handOver: (suspend RemoteHandover.() -> String?) -> Unit = {},
    val connect: (InamiDevice?) -> Unit,
)

internal fun backendRoot(route: NavKey, policy: BackendUiPolicy): NavKey {
    val root = when (route) {
        is AlbumDetail -> Albums
        is ArtistDetail, is ArtistLocalSongs, is ArtistOnlineSongs -> Artists
        is GenreDetail -> Genres
        is PlaylistDetail, is PlaylistCrossSync, is OnlinePlaylistDetail, is SmartPlaylistEditor -> Playlists
        is SettingsCategoryDetail -> Settings
        is SongProperties, is TagEditor -> Tracks
        else -> route
    }
    return if (backendSupports(root, policy)) root else Home
}

fun backendSupports(route: NavKey, policy: BackendUiPolicy): Boolean {
    if (!policy.remote) return true
    return when (route) {
        Home, Settings, Help -> true
        Tracks, Albums, Artists, Genres, Folders, Favourites, Search,
        is AlbumDetail, is ArtistDetail, is ArtistLocalSongs, is GenreDetail, is SongProperties ->
            policy.capabilities.libraryBrowsing
        Playlists, is PlaylistDetail -> policy.capabilities.playlistBrowsing
        MostPlayed, RecentlyPlayed -> policy.capabilities.history
        Lyrics -> policy.capabilities.lyrics
        else -> false
    }
}

/** Device dialogs and root navigation outlive the backend's entire feature/ViewModel subtree. */
@Composable
fun InamiApp(
    dependencies: AppDependencies,
    platform: PlatformInfo,
    windowClass: InamiLayoutMode,
    modifier: Modifier = Modifier,
    remoteClientSettings: RemoteClientSettingsController? = null,
    remoteInitializationError: String? = null,
    /** This device's "Share this device" controls; null where hosting isn't available here. */
    remoteHostSettings: com.tanos.inami.feature.shell.settings.remote.RemoteHostSettingsController? = null,
) {
    val manager = remoteClientSettings?.sessionManager
    val services = manager?.activeServices?.collectAsState()?.value ?: dependencies.backendServices
    val caps = services?.capabilities?.collectAsState()?.value ?: LocalBackendServices.LOCAL_CAPABILITIES
    val session = manager?.activeSession?.collectAsState()?.value
    val transportState = (services as? RemoteBackendServices)?.context?.transport?.connectionState?.collectAsState()?.value
    val sharedAccessDenied = transportState is com.tanos.inami.remote.transport.RemoteConnectionState.Lost &&
        transportState.code in com.tanos.inami.remote.backend.RemoteBackendContext.ACCESS_DENIED
    val policy = BackendUiPolicy(services?.key is BackendKey.Remote, caps,
        session?.let { it.backendKey == services?.key && it.allowsCommands } ?: true,
        caps.artwork && !sharedAccessDenied)
    val active = remember(dependencies, services?.let(::BackendLifetimeKey)) {
        services?.let(dependencies::forBackend) ?: dependencies
    }
    var root by remember { mutableStateOf<NavKey?>(null) }
    val selector = remember { DeviceSelectorState() }
    var connecting by remember { mutableStateOf(false) }
    var initialDevice by remember { mutableStateOf<InamiDevice?>(null) }
    var details by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val controls = remoteClientSettings?.let { client ->
        remember(client) {
            val handover = RemoteHandover(client.sessionManager)
            DeviceControls(client, selector::open, handOver = { move ->
                scope.launch { handover.move()?.let { snackbar.showSnackbar(it) } }
            }) { device ->
                initialDevice = device
                selector.dismiss()
                connecting = true
            }
        }
    }
    val appearance = remember(dependencies) {
        dependencies.appearanceSettingsStore?.observeSettings() ?: kotlinx.coroutines.flow.flowOf(com.tanos.inami.model.AppSettings())
    }
    val settings by appearance.collectAsState(com.tanos.inami.model.AppSettings())
    com.tanos.inami.designsystem.SharedInamiTheme(
        preset = com.tanos.inami.designsystem.theme.ThemePresets.builtIn(settings.themePresetId),
        darkTheme = when (settings.themeMode) {
            com.tanos.inami.model.ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
            com.tanos.inami.model.ThemeMode.DARK -> true
            com.tanos.inami.model.ThemeMode.LIGHT -> false
        },
        customSeedColor = settings.customSeedColor, amoledDark = settings.amoledDark,
        cornerRadiusDp = settings.cornerRadiusDp, appFont = settings.appFont,
        uiPreset = settings.uiPreset, animationSpeed = settings.animationSpeed,
    ) {
    val playHere = (services as? RemoteBackendServices)?.playHere
    val remoteLibrary = rememberRemoteLibrary(services as? RemoteBackendServices, session)
    CompositionLocalProvider(
        LocalActiveDependencies provides active,
        LocalBackendUiPolicy provides policy,
        LocalDeviceControls provides controls,
        LocalSettingsDependencies provides dependencies,
        LocalPlayHere provides playHere,
        LocalRemoteLibrary provides remoteLibrary,
        LocalRemoteHostSettings provides remoteHostSettings,
    ) {
        val remotePlayer = (services as? RemoteBackendServices)?.remotePlayer
        val deviceName by rememberUpdatedState(
            (session as? com.tanos.inami.remote.session.InamiSession.Remote)?.device?.displayName.orEmpty())
        LaunchedEffect(remotePlayer) {
            // Refused commands used to fail silently; each one now says what was refused and why.
            remotePlayer?.errors?.collect { error ->
                snackbar.showSnackbar(com.tanos.inami.remote.ui.RemoteErrorMessages.forPlayer(error, deviceName))
            }
        }
        LaunchedEffect(playHere) {
            // Fallbacks are announced, never silent (D3); saves say how they went.
            playHere?.messages?.collect { snackbar.showSnackbar(it) }
        }
        playHere?.let { OnlineMatchDialog(it, deviceName) }
        // A device asking to pair is answered from any screen, not only from settings.
        remoteHostSettings?.let { HostPairingDialog(it) }
        Box(modifier) {
        Column(Modifier.fillMaxSize()) {
            remoteInitializationError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
            if (controls != null && session != null) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    // One slim row: sync status on the left, the target chip on the right.
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val progress = (manager as? DefaultInamiSessionManager)?.syncProgress?.collectAsState()?.value
                        Box(Modifier.weight(1f)) { if (progress != null) RemoteSyncStatus(session, progress) }
                        Box {
                            DeviceTargetChip()
                            if (selector.isOpen && manager != null) {
                                val devices by manager.knownDevices.collectAsState()
                                val localPlaying = (manager as? DefaultInamiSessionManager)?.localPlaying?.collectAsState()?.value == true
                                DisposableEffect(controls.client) {
                                    controls.client.setDiscoveryActive(true)
                                    onDispose { controls.client.setDiscoveryActive(false) }
                                }
                                DeviceSelector(
                                    model = deviceSelectorModel(controls.client.thisDeviceName, session, devices, localPlaying),
                                    layoutMode = windowClass,
                                    onSelectThisDevice = {
                                        scope.launch {
                                            selector.actionFinished(runSessionAction(RemoteSessionAction.USE_THIS_DEVICE) { manager.useLocalDevice() })
                                        }
                                    },
                                    onSelectDevice = { device ->
                                        if (controls.client.playHere?.settings?.value?.tapAction == RemoteSessionMode.PLAY_HERE) {
                                            scope.launch { selector.actionFinished(playHere(manager, device)) }
                                        } else controls.connect(device)
                                    },
                                    onPlayHere = { device -> scope.launch { selector.actionFinished(playHere(manager, device)) } },
                                    onDeviceDetails = { selector.dismiss(); details = it.id },
                                    onConnectManually = { controls.connect(null) },
                                    onDismiss = selector::dismiss,
                                    error = selector.error,
                                )
                            }
                        }
                    }
                }
            }
            BackendScope(dependencies, services, active) { scoped ->
                BackendInamiApp(
                    dependencies = scoped, platform = platform, windowClass = windowClass,
                    modifier = Modifier.weight(1f),
                    initialDestination = root?.let { backendRoot(it, policy) },
                    onRootDestinationChanged = { root = backendRoot(it, policy) },
                )
            }
        }
        androidx.compose.material3.SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp))
        }
        if (manager != null) {
            details?.let { id ->
                RemoteDeviceDetailHost(manager, id, windowClass, onDismiss = { details = null })
            }
            if (connecting) {
                // This dialog belongs to the root. Pairing can replace activeServices without removing it.
                Dialog(onDismissRequest = { connecting = false }) {
                    Surface(shape = RoundedCornerShape(28.dp)) {
                        com.tanos.inami.feature.shell.settings.remote.SettingsConnectionFlow(
                            sessionManager = manager, initialDevice = initialDevice,
                            onDone = { connecting = false },
                            modifier = Modifier.widthIn(min = 320.dp, max = 460.dp)
                                .verticalScroll(rememberScrollState()).padding(24.dp),
                        )
                    }
                }
            }
        }
    }
    }
}

/** Whether the device selector is open, and the error from its last action. Each visit starts without one. */
@Stable
class DeviceSelectorState {
    var isOpen by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun open() {
        error = null
        isOpen = true
    }

    fun dismiss() {
        isOpen = false
        error = null
    }

    /** Closes on success; keeps the selector open with [failure] shown otherwise. */
    fun actionFinished(failure: String?) {
        error = failure
        if (failure == null) isOpen = false
    }
}

@Composable
fun DeviceTargetChip(modifier: Modifier = Modifier) {
    val controls = LocalDeviceControls.current ?: return
    val session by controls.client.sessionManager.activeSession.collectAsState()
    RemoteTargetLabel(session, controls.showSelector, modifier, controls.client.thisDeviceName)
}

/** The player overflow uses the same root-owned selector as the app bar. */
@Composable
fun DeviceControlOverflow() {
    val controls = LocalDeviceControls.current ?: return
    val playHere = LocalPlayHere.current
    val session by controls.client.sessionManager.activeSession.collectAsState()
    val remote = session as? InamiSession.Remote
    var expanded by remember { mutableStateOf(false) }
    var choosingSource by remember { mutableStateOf(false) }
    fun handOver(move: suspend RemoteHandover.() -> String?) {
        expanded = false
        controls.handOver(move)
    }
    Box {
        TextButton(onClick = { expanded = true }) { Text("More") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false; choosingSource = false }) {
            if (playHere != null && choosingSource) {
                PlayFromItems(playHere, onDone = { expanded = false; choosingSource = false })
            } else {
                DropdownMenuItem(text = { Text("Control device") }, onClick = {
                    expanded = false
                    controls.showSelector()
                })
                if (playHere != null) {
                    DropdownMenuItem(text = { Text("Play from…") }, onClick = { choosingSource = true })
                }
                // The only actions that move the current song between devices (D1).
                if (remote != null && remote.allowsCommands) {
                    when (remote.mode) {
                        RemoteSessionMode.CONTROL -> DropdownMenuItem(text = { Text("Continue here") },
                            onClick = { handOver { continueHere() } })
                        RemoteSessionMode.PLAY_HERE -> DropdownMenuItem(text = { Text("Continue on ${remote.device.displayName}") },
                            onClick = { handOver { continueOn() } })
                    }
                }
            }
        }
    }
}

/** Disposing a backend clears actual ViewModels, not just remember values. Playback belongs to the manager. */
@Composable
internal fun BackendScope(
    local: AppDependencies,
    services: InamiBackendServices?,
    resolved: AppDependencies? = null,
    content: @Composable (AppDependencies) -> Unit,
) {
    key(services?.let(::BackendLifetimeKey) ?: local) {
        val owner = remember { BackendViewModelOwner() }
        val dependencies = remember(local, resolved) { resolved ?: services?.let(local::forBackend) ?: local }
        DisposableEffect(owner) { onDispose(owner::close) }
        CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { content(dependencies) }
    }
}

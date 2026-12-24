package com.tanos.inami.provider.soulseek.ui.community

import com.tanos.inami.model.SoulseekStanding
import com.tanos.inami.provider.soulseek.share.SoulseekGate
import kotlinx.coroutines.NonCancellable
import com.tanos.inami.data.impl.FolderGrants
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.http.ConnectivityMonitor
import com.tanos.inami.provider.soulseek.chat.ChatMessage
import com.tanos.inami.provider.soulseek.chat.ChatThread
import com.tanos.inami.provider.soulseek.chat.JoinedRoomState
import com.tanos.inami.provider.soulseek.chat.RoomsState
import com.tanos.inami.provider.soulseek.chat.SoulseekChatRepository
import com.tanos.inami.provider.soulseek.network.soulseek.PortStatus
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekNetworkState
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekShareStats
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekUpload
import com.tanos.inami.provider.soulseek.network.soulseek.UploadPhase
import com.tanos.inami.provider.soulseek.presence.PresencePhase
import com.tanos.inami.provider.soulseek.presence.SoulseekPresence
import com.tanos.inami.provider.soulseek.presence.WishlistEntry
import com.tanos.inami.provider.soulseek.share.ShareFolderSource
import com.tanos.inami.provider.soulseek.share.ShareState
import com.tanos.inami.provider.soulseek.share.SoulseekShareConfig
import com.tanos.inami.provider.soulseek.share.SoulseekShareIndex
import com.tanos.inami.provider.soulseek.share.SoulseekShareSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val STOP_TIMEOUT_MS = 5_000L

internal data class CommunityState(
    val enabled: Boolean = false,
    val account: String? = null,
    val phase: PresencePhase = PresencePhase.OFFLINE,
    val share: ShareState = ShareState(),
    val sharingOn: Boolean = true,
    val unread: Int = 0,
    val activeUploads: Int = 0,
    /** Null until the saved account has been read. */
    val standing: SoulseekStanding? = null,
)

@HiltViewModel
internal class SoulseekCommunityViewModel @Inject constructor(
    private val presence: SoulseekPresence,
    chat: SoulseekChatRepository,
    index: SoulseekShareIndex,
    shareSettings: SoulseekShareSettings,
    networkState: SoulseekNetworkState,
    settingsRepository: SettingsRepository,
    private val gate: SoulseekGate,
) : ViewModel() {
    init {
        presence.start()
    }

    private val enabled = settingsRepository.observeSettings()
        .map { it.soulseekSearchEnabled || it.soulseekStreamingEnabled }
        .distinctUntilChanged()

    private val activeUploads = networkState.uploads
        .map { list -> list.count { it.phase == UploadPhase.SENDING || it.phase == UploadPhase.CONNECTING } }
        .distinctUntilChanged()

    val state: StateFlow<CommunityState> = combine(
        combine(enabled, chat.account, presence.phase) { on, account, phase -> Triple(on, account, phase) },
        index.state,
        combine(shareSettings.config.map { it.sharingEnabled }.distinctUntilChanged(), gate.current, ::Pair),
        chat.unreadCount,
        activeUploads,
    ) { (on, account, phase), share, (sharingOn, standing), unread, uploads ->
        CommunityState(on, account, phase, share, sharingOn, unread, uploads, standing)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CommunityState())

    fun setForeground(visible: Boolean) = presence.setForeground(visible)

    fun turnSharingOn() = gate.turnSharingOn()

    fun reclaim() = presence.reclaim()
}

internal data class SharingUiState(
    val config: SoulseekShareConfig = SoulseekShareConfig(),
    val share: ShareState = ShareState(),
    val uploads: List<SoulseekUpload> = emptyList(),
    val stats: SoulseekShareStats = SoulseekShareStats(),
    val port: PortStatus = PortStatus.CHECKING,
    val phase: PresencePhase = PresencePhase.OFFLINE,
    val unmetered: Boolean = true,
)

@HiltViewModel
internal class SoulseekSharingViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SoulseekShareSettings,
    private val index: SoulseekShareIndex,
    private val folderGrants: FolderGrants,
    private val presence: SoulseekPresence,
    networkState: SoulseekNetworkState,
    connectivity: ConnectivityMonitor,
) : ViewModel() {
    private val folderError = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = folderError

    val state: StateFlow<SharingUiState> = combine(
        combine(settings.config, index.state) { config, share -> config to share },
        networkState.uploads,
        networkState.stats,
        combine(networkState.port, presence.phase) { port, phase -> port to phase },
        connectivity.isUnmetered,
    ) { (config, share), uploads, stats, (port, phase), unmetered ->
        SharingUiState(config, share, uploads, stats, port, phase, unmetered)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SharingUiState(settings.config.value, index.state.value))

    fun addFolder(uri: Uri) {
        viewModelScope.launch {
            val taken = runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
            if (!taken) {
                folderError.value = "Inami couldn't keep access to that folder. Pick it again."
                return@launch
            }
            val label = DocumentFile.fromTreeUri(context, uri)?.name?.takeIf(String::isNotBlank) ?: "Music"
            settings.update { config ->
                if (config.folders.any { it.treeUri == uri.toString() }) {
                    config
                } else {
                    config.copy(folders = config.folders + ShareFolderSource(uri.toString(), label), sharingEnabled = true)
                }
            }
            folderError.value = null
        }
    }

    fun removeFolder(folder: ShareFolderSource) {
        settings.update { config -> config.copy(folders = config.folders.filterNot { it.treeUri == folder.treeUri }) }
        viewModelScope.launch(NonCancellable) { folderGrants.releaseIfUnused(folder.treeUri) }
    }

    fun consumeError() {
        folderError.value = null
    }

    fun setSharingEnabled(enabled: Boolean) = settings.update { it.copy(sharingEnabled = enabled) }

    fun setBlockBots(enabled: Boolean) = settings.update { it.copy(blockBots = enabled) }

    fun setLimitRepeats(enabled: Boolean) = settings.update { it.copy(limitRepeats = enabled) }

    fun setShareDownloads(enabled: Boolean) = settings.update { it.copy(shareDownloads = enabled) }

    fun setUploadSlots(slots: Int) = settings.update { it.copy(uploadSlots = slots.coerceIn(1, MAX_SLOTS)) }

    fun setUploadSpeed(kbps: Int) = settings.update { it.copy(uploadSpeedKbps = kbps) }

    fun setMobileData(enabled: Boolean) = settings.update { it.copy(uploadOnMobileData = enabled) }

    fun setStayOnline(enabled: Boolean) = settings.update { it.copy(stayOnlineInBackground = enabled) }

    fun rescan() = index.rescan()

    fun reclaim() = presence.reclaim()

    companion object {
        const val MAX_SLOTS = 4
    }
}

internal data class MessagesUiState(
    val account: String? = null,
    val phase: PresencePhase = PresencePhase.OFFLINE,
    val threads: List<ChatThread>? = null,
    val rooms: RoomsState = RoomsState(),
    val wishlist: List<WishlistEntry> = emptyList(),
)

@HiltViewModel
internal class SoulseekMessagesViewModel @Inject constructor(
    private val chat: SoulseekChatRepository,
    private val presence: SoulseekPresence,
    private val shareSettings: SoulseekShareSettings,
    private val downloads: SoulseekDownloadController,
) : ViewModel() {
    val state: StateFlow<MessagesUiState> = combine(
        chat.account,
        presence.phase,
        chat.threads,
        chat.rooms,
        combine(shareSettings.config.map { it.wishlist }.distinctUntilChanged(), presence.wishlist) { wishes, found ->
            wishes.map { found[it] ?: WishlistEntry(it) }
        },
    ) { account, phase, threads, rooms, wishlist ->
        MessagesUiState(account, phase, threads, rooms, wishlist)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MessagesUiState())

    fun refreshRooms() {
        viewModelScope.launch { chat.refreshRoomList() }
    }

    fun join(room: String) {
        viewModelScope.launch { chat.join(room) }
    }

    fun leave(room: String) {
        viewModelScope.launch { chat.leave(room) }
    }

    fun addWish(query: String): Boolean = presence.addWish(query)

    fun removeWish(query: String) = presence.removeWish(query)

    fun seenWish(query: String) = presence.seenWish(query)

    fun download(item: SoulseekSearchItem) {
        viewModelScope.launch {
            val name = item.fileName.substringAfterLast('\\').substringAfterLast('/').substringBeforeLast('.')
            downloads.startDownload(
                track = RemoteTrack(
                    sourceId = "slsk:${item.username}:${item.fileName}",
                    sourceUrl = "slsk:${item.username}:${item.fileName}",
                    title = name,
                    backend = StreamSource.SOULSEEK,
                    soulseekItem = item,
                ),
                format = DownloadFormat.FLAC,
            )
        }
    }
}

internal data class ThreadUiState(
    val peer: String = "",
    val messages: List<ChatMessage>? = null,
    val blocked: Boolean = false,
    val online: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class SoulseekThreadViewModel @Inject constructor(
    private val chat: SoulseekChatRepository,
    private val presence: SoulseekPresence,
    shareSettings: SoulseekShareSettings,
) : ViewModel() {
    private val peer = MutableStateFlow("")

    val state: StateFlow<ThreadUiState> = combine(
        peer,
        peer.flatMapLatest { if (it.isEmpty()) MutableStateFlow(emptyList()) else chat.messages(it) },
        shareSettings.config.map { it.blockedUsers },
        presence.phase,
    ) { name, messages, blocked, phase ->
        ThreadUiState(name, messages.takeIf { name.isNotEmpty() }, name.lowercase() in blocked, phase == PresencePhase.ONLINE)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ThreadUiState())

    fun bind(name: String) {
        peer.value = name
    }

    fun setVisible(visible: Boolean) {
        chat.visiblePeer = if (visible) peer.value else null
        if (visible) viewModelScope.launch { chat.markRead(peer.value) }
    }

    fun markRead() {
        viewModelScope.launch { chat.markRead(peer.value) }
    }

    fun send(text: String) {
        viewModelScope.launch { chat.send(peer.value, text) }
    }

    fun retry(message: ChatMessage) {
        viewModelScope.launch { chat.retry(message) }
    }

    fun answer(check: ChatMessage) {
        viewModelScope.launch { chat.answerCheck(check) }
    }

    fun setBlocked(blocked: Boolean) = chat.setBlocked(peer.value, blocked)

    fun clear() {
        viewModelScope.launch { chat.clear(peer.value) }
    }

    override fun onCleared() {
        if (chat.visiblePeer == peer.value) chat.visiblePeer = null
    }
}

internal data class RoomUiState(
    val name: String = "",
    val room: JoinedRoomState? = null,
    val account: String? = null,
    val online: Boolean = false,
)

@HiltViewModel
internal class SoulseekRoomViewModel @Inject constructor(
    private val chat: SoulseekChatRepository,
    presence: SoulseekPresence,
) : ViewModel() {
    private val name = MutableStateFlow("")

    val state: StateFlow<RoomUiState> = combine(name, chat.rooms, chat.account, presence.phase) { room, rooms, account, phase ->
        RoomUiState(room, rooms.joined[room], account, phase == PresencePhase.ONLINE)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), RoomUiState())

    fun bind(room: String) {
        name.value = room
    }

    fun setVisible(visible: Boolean) {
        chat.visibleRoom = if (visible) name.value else null
        if (visible) chat.markRoomRead(name.value)
    }

    fun join() {
        viewModelScope.launch { chat.join(name.value) }
    }

    fun leave() {
        viewModelScope.launch { chat.leave(name.value) }
    }

    fun say(text: String) {
        viewModelScope.launch { chat.say(name.value, text) }
    }

    fun block(user: String) = chat.setBlocked(user, blocked = true)

    override fun onCleared() {
        if (chat.visibleRoom == name.value) chat.visibleRoom = null
    }
}

package com.tanos.inami.provider.soulseek.network.soulseek

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

internal enum class UploadPhase { QUEUED, CONNECTING, SENDING, DONE, FAILED }

internal data class SoulseekUpload(
    val id: Long,
    val peer: String,
    val path: String,
    val size: Long,
    val sent: Long = 0L,
    val phase: UploadPhase = UploadPhase.QUEUED,
    val place: Int = 0,
) {
    val name: String get() = path.substringAfterLast('\\')
}

internal enum class PortStatus { CHECKING, OPEN, CLOSED }

internal data class SoulseekShareStats(
    val uploadedFiles: Int = 0,
    val uploadedBytes: Long = 0L,
    val peersServed: Int = 0,
    val browses: Int = 0,
    val searchesAnswered: Int = 0,
    val lastAnnouncedFiles: Int? = null,
)

internal sealed interface SoulseekServerEvent {
    data class PrivateMessage(val message: SoulseekCodec.PrivateMessage, val ack: () -> Unit) : SoulseekServerEvent
    data class RoomSaid(val message: SoulseekCodec.RoomMessage) : SoulseekServerEvent
    data class RoomJoined(val room: SoulseekCodec.JoinedRoom) : SoulseekServerEvent
    data class RoomLeft(val room: String) : SoulseekServerEvent
    data class RoomUserJoined(val room: String, val user: SoulseekCodec.RoomUser) : SoulseekServerEvent
    data class RoomUserLeft(val room: String, val username: String) : SoulseekServerEvent
    data class RoomList(val rooms: List<SoulseekCodec.RoomListing>) : SoulseekServerEvent
    data class PeerStats(val stats: SoulseekCodec.UserStats) : SoulseekServerEvent
    data class PeerStatus(val status: SoulseekCodec.UserStatus) : SoulseekServerEvent
    data object Connected : SoulseekServerEvent
}

@Singleton
internal class SoulseekNetworkState @Inject constructor() {
    private val uploadsFlow = MutableStateFlow<List<SoulseekUpload>>(emptyList())
    private val statsFlow = MutableStateFlow(SoulseekShareStats())
    private val portFlow = MutableStateFlow(PortStatus.CHECKING)
    private val privilegedFlow = MutableStateFlow<Set<String>>(emptySet())
    private val ownPrivilegeFlow = MutableStateFlow(0L)
    private val wishlistIntervalFlow = MutableStateFlow(DEFAULT_WISHLIST_SECONDS)
    private val events = MutableSharedFlow<SoulseekServerEvent>(
        extraBufferCapacity = EVENT_BUFFER,
        onBufferOverflow = BufferOverflow.SUSPEND,
    )

    val uploads: StateFlow<List<SoulseekUpload>> = uploadsFlow.asStateFlow()
    val stats: StateFlow<SoulseekShareStats> = statsFlow.asStateFlow()
    val port: StateFlow<PortStatus> = portFlow.asStateFlow()
    val privileged: StateFlow<Set<String>> = privilegedFlow.asStateFlow()
    val ownPrivilegeSeconds: StateFlow<Long> = ownPrivilegeFlow.asStateFlow()
    val wishlistIntervalSeconds: StateFlow<Long> = wishlistIntervalFlow.asStateFlow()
    val serverEvents: SharedFlow<SoulseekServerEvent> = events.asSharedFlow()

    internal suspend fun emit(event: SoulseekServerEvent) = events.emit(event)

    internal fun tryEmit(event: SoulseekServerEvent) = events.tryEmit(event)

    internal fun updateUploads(transform: (List<SoulseekUpload>) -> List<SoulseekUpload>) = uploadsFlow.update(transform)

    internal fun updateStats(transform: (SoulseekShareStats) -> SoulseekShareStats) = statsFlow.update(transform)

    internal fun setPort(status: PortStatus) {
        if (portFlow.value != PortStatus.OPEN || status == PortStatus.CHECKING) portFlow.value = status
    }

    internal fun setPrivileged(users: Set<String>) {
        privilegedFlow.value = users
    }

    internal fun setOwnPrivilege(seconds: Long) {
        ownPrivilegeFlow.value = seconds
    }

    internal fun setWishlistInterval(seconds: Long) {
        if (seconds > 0) wishlistIntervalFlow.value = seconds
    }

    internal fun sessionEnded() {
        uploadsFlow.value = emptyList()
        portFlow.value = PortStatus.CHECKING
    }

    fun isPrivileged(username: String): Boolean = username.lowercase() in privilegedFlow.value

    private companion object {
        const val EVENT_BUFFER = 256
        const val DEFAULT_WISHLIST_SECONDS = 720L
    }
}

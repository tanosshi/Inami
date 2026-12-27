package com.tanos.inami.model

data class DiscordAccount(
    val id: String,
    val username: String,
    val displayName: String?,
    val avatarUrl: String?,
) {
    val shownName: String get() = displayName?.takeIf(String::isNotBlank) ?: username.ifBlank { "Discord" }
}

/** What Discord shows for the current song, or would show once the cover is found. */
data class DiscordActivityPreview(
    val artist: String,
    val title: String,
    val album: String?,
    val coverUrl: String?,
    val cover: DiscordCoverState,
    val playing: Boolean,
    val startedAtMs: Long?,
    val endsAtMs: Long?,
)

enum class DiscordCoverState {
    SEARCHING,

    /** Found, and waiting for the NSFW filter's verdict. */
    CHECKING,
    FOUND,

    /** Found and shown, although no service could check it. */
    UNCHECKED,

    /** NSFW, so Discord shows a white picture instead. */
    FILTERED,
    NOT_FOUND,
    NO_SOURCES,
}

enum class DiscordFailure { SESSION_EXPIRED, REFUSED, UNREACHABLE }

sealed interface DiscordPresenceStatus {
    data object Off : DiscordPresenceStatus
    data object SignedOut : DiscordPresenceStatus
    data object Offline : DiscordPresenceStatus

    /** Signed in and on, with nothing playing: the session opens when a song starts. */
    data object Waiting : DiscordPresenceStatus
    data object Connecting : DiscordPresenceStatus
    data class Live(val showing: Boolean) : DiscordPresenceStatus
    data class Reconnecting(val retryAtMs: Long) : DiscordPresenceStatus
    data class Failed(val failure: DiscordFailure, val detail: String? = null) : DiscordPresenceStatus
}

sealed interface DiscordLoginState {
    data object Idle : DiscordLoginState
    data object InBrowser : DiscordLoginState
    data object Finishing : DiscordLoginState
    data class Failed(val message: String) : DiscordLoginState
}

data class DiscordPresenceState(
    val enabled: Boolean = false,
    val account: DiscordAccount? = null,
    val status: DiscordPresenceStatus = DiscordPresenceStatus.SignedOut,
    val login: DiscordLoginState = DiscordLoginState.Idle,
    val preview: DiscordActivityPreview? = null,
    val hasCoverSources: Boolean = true,
    val filtersNsfwCovers: Boolean = false,
)

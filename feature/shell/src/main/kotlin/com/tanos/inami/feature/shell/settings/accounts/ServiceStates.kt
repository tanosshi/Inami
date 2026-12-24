package com.tanos.inami.feature.shell.settings.accounts

import com.tanos.inami.model.DiscordFailure
import com.tanos.inami.model.DiscordLoginState
import com.tanos.inami.model.DiscordPresenceState
import com.tanos.inami.model.DiscordPresenceStatus
import com.tanos.inami.model.LastFmKeyProblem
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.provider.ui.ServiceTone

/** The next step of a service; [label] is what its button says. */
internal enum class NextStep(val label: String) {
    TURN_ON("Turn on"),
    SIGN_IN("Sign in"),
    CONNECT("Connect"),
    ADD_KEY("Fix key"),
}

internal data class ServiceState(
    val line: String,
    val tone: ServiceTone,
    val next: NextStep? = null,
    val busy: Boolean = false,
)

internal fun youTubeState(on: Boolean, connection: YouTubeMusicConnection): ServiceState = when {
    !on -> ServiceState("Search, stream and download without an account", ServiceTone.OFF, NextStep.TURN_ON)
    connection is YouTubeMusicConnection.Connected -> ServiceState("On · ${connection.playlists()} from your account", ServiceTone.ON)
    connection is YouTubeMusicConnection.Loading -> ServiceState("Loading your playlists", ServiceTone.ON, busy = true)
    connection is YouTubeMusicConnection.Error -> ServiceState("On · your account needs a new sign-in", ServiceTone.ATTENTION, NextStep.SIGN_IN)
    else -> ServiceState("On · works without an account", ServiceTone.ON)
}

/** Spotify only hands over playlists, so a linked account does nothing while YouTube is off. */
internal fun spotifyState(youTubeOn: Boolean, connection: YouTubeMusicConnection): ServiceState = when (connection) {
    is YouTubeMusicConnection.Connected -> if (youTubeOn) {
        ServiceState("Signed in · ${connection.playlists()}", ServiceTone.ON)
    } else {
        ServiceState("Its songs play from YouTube, which is off", ServiceTone.ATTENTION, NextStep.TURN_ON)
    }
    YouTubeMusicConnection.Loading -> ServiceState("Loading your playlists", ServiceTone.ON, busy = true)
    is YouTubeMusicConnection.Error -> ServiceState("Your account needs a new sign-in", ServiceTone.ATTENTION, NextStep.SIGN_IN)
    YouTubeMusicConnection.Disconnected -> ServiceState("Your playlists, played from YouTube", ServiceTone.OFF, NextStep.SIGN_IN)
}

internal fun lastFmState(profile: ProfileUiState, scrobbling: Boolean, keyProblem: LastFmKeyProblem?): ServiceState = when {
    !profile.isLoggedIn -> ServiceState("Keeps a history of what you play", ServiceTone.OFF, NextStep.CONNECT)
    keyProblem != null -> ServiceState("Last.fm no longer accepts the API key", ServiceTone.ATTENTION, NextStep.ADD_KEY)
    scrobbling -> ServiceState("Scrobbling as ${profile.username}", ServiceTone.ON)
    else -> ServiceState("Signed in as ${profile.username} · scrobbling off", ServiceTone.ON)
}

internal fun discordState(state: DiscordPresenceState, problem: String? = null): ServiceState {
    val failure = (state.status as? DiscordPresenceStatus.Failed)?.failure
    val signInProblem = problem ?: (state.login as? DiscordLoginState.Failed)?.message
    return when {
        state.login == DiscordLoginState.Finishing -> ServiceState("Signing you in", ServiceTone.OFF, busy = true)
        state.login == DiscordLoginState.InBrowser ->
            ServiceState("Approve Inami on Discord's page, then come back", ServiceTone.OFF, NextStep.CONNECT)
        signInProblem != null && state.account == null -> ServiceState(signInProblem, ServiceTone.ATTENTION, NextStep.CONNECT)
        failure == DiscordFailure.SESSION_EXPIRED ->
            ServiceState("Discord ended the sign-in", ServiceTone.ATTENTION, NextStep.CONNECT)
        state.account == null -> ServiceState("Shows friends what you're listening to", ServiceTone.OFF, NextStep.CONNECT)
        !state.enabled -> ServiceState("Connected as ${state.account?.shownName} · sharing off", ServiceTone.OFF)
        else -> ServiceState(discordStatusLine(state), ServiceTone.ON)
    }
}

internal fun discordStatusLine(state: DiscordPresenceState): String = when (val status = state.status) {
    DiscordPresenceStatus.SignedOut -> "Connect Discord first"
    DiscordPresenceStatus.Off -> "Off. Your profile stays as it is"
    DiscordPresenceStatus.Offline -> "Waiting for a connection"
    DiscordPresenceStatus.Waiting -> "Ready. Shows up when a song plays"
    DiscordPresenceStatus.Connecting -> "Connecting to Discord"
    is DiscordPresenceStatus.Live -> if (status.showing) "On your profile now" else "Hidden while paused"
    is DiscordPresenceStatus.Reconnecting -> "Connection dropped. Trying again shortly"
    is DiscordPresenceStatus.Failed -> when (status.failure) {
        DiscordFailure.SESSION_EXPIRED -> "Discord ended the sign-in. Connect again"
        DiscordFailure.REFUSED -> "Discord turned the connection down"
        DiscordFailure.UNREACHABLE -> "Couldn't reach Discord"
    }
}

private fun YouTubeMusicConnection.Connected.playlists(): String =
    library.playlists.size.let { if (it == 1) "1 playlist" else "$it playlists" }

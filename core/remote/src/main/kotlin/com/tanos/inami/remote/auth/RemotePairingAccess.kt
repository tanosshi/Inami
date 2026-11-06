package com.tanos.inami.remote.auth

import com.tanos.inami.model.RemotePermission
import com.tanos.inami.remote.host.RemoteAccessPolicy

/** What a pairing request may be granted from a prompt, and how that access is described to the user. */
object RemotePairingAccess {
    /**
     * Approving from a prompt never grants more than these; anything else is granted later in settings.
     * Streaming is included so Play here works right after pairing; the host's Allow streaming switch still gates it.
     */
    val SAFE_PERMISSIONS = setOf(
        RemotePermission.PLAYBACK_CONTROL, RemotePermission.QUEUE_EDIT, RemotePermission.LIBRARY_BROWSE,
        RemotePermission.PLAYLIST_EDIT, RemotePermission.FAVOURITES_EDIT, RemotePermission.LISTENING_HISTORY,
        RemotePermission.AUDIO_STREAM,
    )

    fun safePermissions(prompt: RemotePairingPrompt): Set<RemotePermission> =
        RemoteAccessPolicy.permissionsFor(prompt.requestedAccess, prompt.requestedPermissions) intersect SAFE_PERMISSIONS

    fun describe(prompt: RemotePairingPrompt): String {
        val names = safePermissions(prompt).map {
            when (it) {
                RemotePermission.PLAYBACK_CONTROL -> "Playback"
                RemotePermission.QUEUE_EDIT -> "Queue"
                RemotePermission.LIBRARY_BROWSE -> "Library"
                RemotePermission.PLAYLIST_EDIT -> "Playlists"
                RemotePermission.FAVOURITES_EDIT -> "Favourites"
                RemotePermission.LISTENING_HISTORY -> "Listening history"
                RemotePermission.AUDIO_STREAM -> "Streaming"
                else -> ""
            }
        }
        return names.filter(String::isNotBlank).joinToString(", ").ifBlank { "No control access" }
    }
}

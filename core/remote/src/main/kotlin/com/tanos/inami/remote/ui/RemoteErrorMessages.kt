package com.tanos.inami.remote.ui

import com.tanos.inami.remote.backend.player.RemoteCommandKind
import com.tanos.inami.remote.backend.player.RemotePlayerError
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.session.InamiSessionFailure
import com.tanos.inami.remote.session.RemoteTargetError

/** What the user tried to do when a Remote command was refused; sharpens PERMISSION_DENIED text (FOCUS §83). */
enum class RemoteAction(internal val phrase: String) {
    CONTROL_PLAYBACK("control playback"),
    EDIT_QUEUE("change the queue"),
    BROWSE_LIBRARY("browse the library"),
    EDIT_PLAYLISTS("edit playlists"),
    EDIT_FAVOURITES("change favourites"),
    VIEW_HISTORY("see listening history"),
    VIEW_LYRICS("see lyrics"),
    VIEW_ARTWORK("see artwork"),
}

/** Session-manager actions the Remote UI starts; each has its own failure text. */
enum class RemoteSessionAction { USE_THIS_DEVICE, CONNECT, DISCONNECT, CLEAR_CACHE, FORGET }

/**
 * Plain user text for Remote failures (FOCUS §82-83, §174). Never shows server text, status codes or
 * protocol terms; the code itself belongs in diagnostics only.
 */
object RemoteErrorMessages {
    fun forCode(code: RemoteErrorCode, deviceName: String, action: RemoteAction? = null): String {
        val device = deviceName.ifBlank { DEFAULT_DEVICE }
        return when (code) {
            RemoteErrorCode.AUTH_REQUIRED -> "Pair with $device again to continue"
            RemoteErrorCode.AUTH_DENIED -> "$device didn't allow this device"
            RemoteErrorCode.AUTH_REVOKED -> "$device removed access for this device"
            RemoteErrorCode.PERMISSION_DENIED ->
                if (action != null) "This device no longer has permission to ${action.phrase}"
                else "This device doesn't have permission to do that on $device"
            RemoteErrorCode.NOT_FOUND -> "This is no longer available on $device"
            RemoteErrorCode.INVALID_REQUEST -> "$device couldn't complete that"
            RemoteErrorCode.CONFLICT -> "This changed on $device. Showing the latest version"
            RemoteErrorCode.FULL_RESYNC_REQUIRED -> "Updating the library from $device"
            RemoteErrorCode.PLAYER_UNAVAILABLE -> "The player on $device isn't available right now"
            RemoteErrorCode.ITEM_UNAVAILABLE -> "This can't be played on $device right now"
            RemoteErrorCode.PROVIDER_UNAVAILABLE -> "An online service used by $device isn't available right now"
            RemoteErrorCode.PROVIDER_RATE_LIMITED -> "An online service used by $device is busy. Try again in a moment"
            RemoteErrorCode.SERVER_BUSY -> "$device is busy. Try again in a moment"
            RemoteErrorCode.INTERNAL_ERROR -> "Something went wrong on $device"
            RemoteErrorCode.AUDIO_STREAM_FORBIDDEN ->
                "$device doesn't let this device play its songs yet. On $device, open Remote › Share this device, " +
                    "turn on Allow streaming and give this device Full control"
            RemoteErrorCode.AUDIO_DOWNLOAD_FORBIDDEN -> "$device doesn't allow saving its music on this device"
            RemoteErrorCode.AUDIO_SOURCE_UNAVAILABLE -> "This song's audio isn't available on $device"
            RemoteErrorCode.AUDIO_NOT_SEEKABLE -> "You can't skip within this song"
            RemoteErrorCode.AUDIO_FORMAT_UNSUPPORTED -> "This song's format isn't supported"
            RemoteErrorCode.HELPER_REQUIRED -> "$device needs its helper app for this"
            RemoteErrorCode.HELPER_UNREACHABLE -> "The helper app on $device isn't responding"
            RemoteErrorCode.HELPER_PROTOCOL_MISMATCH -> "Update the helper app on $device"
            RemoteErrorCode.HELPER_PERMISSION_DENIED -> "The helper app on $device needs permission"
            RemoteErrorCode.RESOLVER_UNAVAILABLE -> "Online matching isn't available on $device right now"
            RemoteErrorCode.RESOLVER_FAILED -> "Couldn't find a match for this song"
            RemoteErrorCode.RESOLVER_RATE_LIMITED -> "Online matching is busy. Try again in a moment"
            RemoteErrorCode.LOW_MATCH_CONFIDENCE -> "No reliable match was found for this song"
            RemoteErrorCode.CACHE_FULL -> "There's no space left to keep music info from $device"
            RemoteErrorCode.CACHE_WRITE_FAILED -> "Couldn't save music info from $device on this device"
            RemoteErrorCode.PROTOCOL_UNSUPPORTED -> UPDATE_REQUIRED
            RemoteErrorCode.HOST_OFFLINE -> "$device is offline"
            RemoteErrorCode.LAN_ONLY -> "$device only accepts devices on the same local network"
            RemoteErrorCode.IDENTITY_MISMATCH -> "The device at this address isn't $device"
            RemoteErrorCode.RATE_LIMITED -> "$device is busy. Try again in a moment"
            RemoteErrorCode.HOST_STOPPED -> "Remote access is turned off on $device"
        }
    }

    /** Why a connection attempt or session ended. */
    fun forFailure(reason: InamiSessionFailure, deviceName: String): String {
        val device = deviceName.ifBlank { DEFAULT_DEVICE }
        return when (reason) {
            InamiSessionFailure.INVALID_TARGET -> "Couldn't find $device at this address"
            InamiSessionFailure.HOST_OFFLINE ->
                "Can't reach $device. Check that it's on the same network and Remote access is turned on"
            InamiSessionFailure.PAIRING_DENIED -> "$device didn't allow this device"
            InamiSessionFailure.PAIRING_EXPIRED -> "The pairing request expired. Try again"
            InamiSessionFailure.AUTH_REVOKED -> "$device removed access for this device. Pair again to reconnect"
            InamiSessionFailure.PROTOCOL_INCOMPATIBLE ->
                "$device isn't running a version of Inami this device understands. Update Inami on both devices"
            InamiSessionFailure.UPDATE_REQUIRED -> "Update Inami on this device to connect to $device"
            InamiSessionFailure.HOST_UPDATE_REQUIRED -> "Update Inami on $device to connect"
            InamiSessionFailure.SERVER_BUSY -> "$device is busy. Try again in a moment"
            InamiSessionFailure.UNKNOWN -> "Couldn't connect to $device"
        }
    }

    /** A refused player command, naming the permission it needed. */
    fun forPlayer(error: RemotePlayerError, deviceName: String): String = forCode(error.code, deviceName, when (error.kind) {
        RemoteCommandKind.PLAYBACK -> RemoteAction.CONTROL_PLAYBACK
        RemoteCommandKind.QUEUE -> RemoteAction.EDIT_QUEUE
        RemoteCommandKind.FAVOURITES -> RemoteAction.EDIT_FAVOURITES
    })

    /** A session-manager call that failed on this device before any session state could explain it. */
    fun forAction(action: RemoteSessionAction): String = when (action) {
        RemoteSessionAction.USE_THIS_DEVICE -> "Couldn't switch back to this device. Try again"
        RemoteSessionAction.CONNECT -> "Couldn't start connecting. Try again"
        RemoteSessionAction.DISCONNECT -> "Couldn't disconnect. Try again"
        RemoteSessionAction.CLEAR_CACHE -> "Couldn't clear cached data. Try again"
        RemoteSessionAction.FORGET -> "Couldn't forget this device. Try again"
    }

    /** Manual Host/IP + Port entry problems (FOCUS §57, §92). */
    fun forTarget(error: RemoteTargetError): String = when (error) {
        RemoteTargetError.EMPTY -> "Enter a host name or IP address"
        RemoteTargetError.CONTAINS_WHITESPACE -> "Remove the spaces from the address"
        RemoteTargetError.HAS_SCHEME,
        RemoteTargetError.HAS_USERINFO,
        RemoteTargetError.HAS_PATH,
        RemoteTargetError.HAS_QUERY,
        RemoteTargetError.HAS_FRAGMENT,
        -> "Enter only the host name or IP address"
        RemoteTargetError.INVALID_HOST -> "That isn't a valid host name or IP address"
        RemoteTargetError.MISSING_PORT -> "Enter a port"
        RemoteTargetError.INVALID_PORT -> "Enter a port between 1 and 65535"
    }

    private const val DEFAULT_DEVICE = "The other device"
    private const val UPDATE_REQUIRED = "Update Inami on one of the devices to connect"
}

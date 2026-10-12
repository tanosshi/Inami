package com.tanos.inami.data

import com.tanos.inami.common.UserFacingException
import com.tanos.inami.model.MediaItemSpec

/**
 * Turns a song another device shares (`inami-remote://`, [com.tanos.inami.model.SongSource.REMOTE]) into
 * something this device can play: its own copy, a saved copy, a stream from the device, or an online
 * match (D3). Players never open a remote song URI themselves; without a resolver they fail closed (I01).
 */
fun interface PlaybackSourceResolver {
    /** A playable spec with the same ID, or an exception whose message the player shows. */
    suspend fun resolve(spec: MediaItemSpec): MediaItemSpec
}

/** Why a remote song could not be played here; the message is plain user text. */
open class RemotePlaybackUnavailableException(message: String) : UserFacingException(message)

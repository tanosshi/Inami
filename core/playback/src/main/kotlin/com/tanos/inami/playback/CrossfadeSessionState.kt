package com.tanos.inami.playback

import androidx.core.os.bundleOf
import androidx.media3.session.MediaSession

internal const val CROSSFADE_TARGET_MEDIA_ID = "crossfade_target_media_id"

internal fun MediaSession.setCrossfadeTarget(mediaId: String?) {
    setSessionExtras(bundleOf(CROSSFADE_TARGET_MEDIA_ID to mediaId))
}

package com.tanos.inami.playback

import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.media3.session.MediaSession

private const val CROSSFADE_TARGET_MEDIA_ID = "crossfade_target_media_id"
private const val CROSSFADE_TARGET_POSITION_MS = "crossfade_target_position_ms"
private const val CROSSFADE_TARGET_SAMPLED_AT_MS = "crossfade_target_sampled_at_ms"
private const val CROSSFADE_TARGET_DURATION_MS = "crossfade_target_duration_ms"

/** The incoming song of an audible crossfade, playing on the overlap player the controller cannot see. */
data class CrossfadeTarget(
    val mediaId: String,
    val positionMs: Long,
    val sampledAtElapsedRealtimeMs: Long,
    val durationMs: Long,
) {
    fun positionAt(elapsedRealtimeMs: Long): Long {
        val position = positionMs + (elapsedRealtimeMs - sampledAtElapsedRealtimeMs).coerceAtLeast(0L)
        return if (durationMs > 0L) position.coerceAtMost(durationMs) else position
    }
}

internal fun MediaSession.setCrossfadeTarget(target: CrossfadeTarget?) {
    setSessionExtras(
        bundleOf(
            CROSSFADE_TARGET_MEDIA_ID to target?.mediaId,
            CROSSFADE_TARGET_POSITION_MS to target?.positionMs,
            CROSSFADE_TARGET_SAMPLED_AT_MS to target?.sampledAtElapsedRealtimeMs,
            CROSSFADE_TARGET_DURATION_MS to target?.durationMs,
        ),
    )
}

internal fun Bundle.crossfadeTarget(): CrossfadeTarget? {
    val mediaId = getString(CROSSFADE_TARGET_MEDIA_ID) ?: return null
    return CrossfadeTarget(
        mediaId = mediaId,
        positionMs = getLong(CROSSFADE_TARGET_POSITION_MS),
        sampledAtElapsedRealtimeMs = getLong(CROSSFADE_TARGET_SAMPLED_AT_MS),
        durationMs = getLong(CROSSFADE_TARGET_DURATION_MS),
    )
}

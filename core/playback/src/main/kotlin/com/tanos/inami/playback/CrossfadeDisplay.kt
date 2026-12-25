package com.tanos.inami.playback

internal fun resolveDisplayedMediaItemIndex(
    currentIndex: Int,
    mediaIds: List<String>,
    crossfadeMediaId: String?,
): Int = crossfadeMediaId?.let(mediaIds::indexOf)?.takeIf { it >= 0 } ?: currentIndex

internal fun resolveDisplayedCrossfadeTarget(
    target: CrossfadeTarget?,
    currentIndex: Int,
    currentMediaId: String?,
    mediaIds: List<String>,
): CrossfadeTarget? {
    if (target == null) return null
    if (currentMediaId != null && currentMediaId == target.mediaId) return target
    val index = mediaIds.indexOf(target.mediaId)
    return target.takeIf { index >= 0 && index != currentIndex }
}

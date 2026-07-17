package com.tanos.inami.playback

internal fun streamPreloadIndices(
    currentIndex: Int,
    streamItems: List<Boolean>,
    limit: Int = 2,
): List<Int> {
    if (currentIndex !in streamItems.indices || limit <= 0) return emptyList()
    return ((currentIndex + 1)..<streamItems.size)
        .takeWhile { streamItems[it] }
        .take(limit)
}

package com.tanos.inami.playback

internal data class RecycledQueueTransition(
    val removalIndicesDescending: List<Int>,
    val nextIndex: Int?,
    val clearPlayback: Boolean,
)

internal fun planRecycledQueueTransition(
    queueLocalSongIds: List<Long?>,
    currentIndex: Int,
    forwardTraversal: List<Int>,
    recycledSongIds: Set<Long>,
): RecycledQueueTransition {
    val removalIndices = queueLocalSongIds.indices
        .filter { index -> queueLocalSongIds[index]?.let(recycledSongIds::contains) == true }
    val removed = removalIndices.toHashSet()
    val currentWasRecycled = currentIndex in removed
    val nextIndex = if (currentWasRecycled) {
        forwardTraversal.firstOrNull { index ->
            index in queueLocalSongIds.indices && index !in removed
        }
    } else {
        null
    }
    return RecycledQueueTransition(
        removalIndicesDescending = removalIndices.sortedDescending(),
        nextIndex = nextIndex,
        clearPlayback = currentWasRecycled && nextIndex == null,
    )
}

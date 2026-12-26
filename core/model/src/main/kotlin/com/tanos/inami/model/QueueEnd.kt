package com.tanos.inami.model

/** What happens when the last song of the queue is over. */
enum class QueueEnd {
    STOP,

    /** Goes on with online songs like the ones in the queue; without an online source this is the same as [STOP]. */
    SIMILAR,
    LIBRARY,
}

/** What the player does at the end of the queue with these settings: similar songs need an online source. */
val AppSettings.effectiveQueueEnd: QueueEnd
    get() = if (queueEnd == QueueEnd.SIMILAR && (!streamingEnabled || networking.isOffline)) QueueEnd.STOP else queueEnd

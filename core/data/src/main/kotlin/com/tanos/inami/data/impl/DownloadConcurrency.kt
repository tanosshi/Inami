package com.tanos.inami.data.impl

import com.tanos.inami.model.normalizeMaxConcurrentDownloads

internal fun downloadQueueLane(cursor: Int, maxConcurrentDownloads: Int): Int =
    Math.floorMod(cursor, normalizeMaxConcurrentDownloads(maxConcurrentDownloads))

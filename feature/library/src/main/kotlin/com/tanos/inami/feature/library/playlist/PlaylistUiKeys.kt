package com.tanos.inami.feature.library.playlist

import com.tanos.inami.data.ResolveLogEntry

internal fun resolveLogStableKey(entry: ResolveLogEntry): String =
    "${entry.timestampMillis}_${entry.message.hashCode()}_${entry.isError}"

package com.tanos.inami.playback.queue

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo

/**
 * A refused or expired stream URL answers the same status on every retry: the default policy spent four loads and
 * about six seconds on it before the player error reached the re-resolve that fetches a working URL.
 */
@UnstableApi
internal object StreamLoadErrorPolicy : DefaultLoadErrorHandlingPolicy() {

    private val refusedStatuses = setOf(401, 403, 404, 410)

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorInfo): Long =
        if (isRefusal(loadErrorInfo.exception) || PendingStreamDataSource.isPendingFailure(loadErrorInfo.exception)) {
            C.TIME_UNSET
        } else {
            super.getRetryDelayMsFor(loadErrorInfo)
        }

    fun isRefusal(error: Throwable): Boolean =
        generateSequence(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .any { it.responseCode in refusedStatuses }
}

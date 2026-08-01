package com.tanos.inami.playback

import androidx.media3.common.C
import androidx.media3.common.PlaybackException

internal enum class SmartShuffleRemoteFailureKind {
    TEMPORARY,
    PERMANENT,
    NOT_ELIGIBLE,
}

internal enum class SmartShuffleRemoteDisposition {
    DEFER_ONCE,
    REMOVE,
    KEEP_NORMAL_HANDLING,
}

internal class SmartShuffleFallbackSession {
    private val temporaryFailureCounts = mutableMapOf<String, Int>()
    private val rejectedLocalIds = linkedSetOf<Long>()

    @Synchronized
    fun disposition(
        remoteMediaId: String,
        kind: SmartShuffleRemoteFailureKind,
    ): SmartShuffleRemoteDisposition = when (kind) {
        SmartShuffleRemoteFailureKind.PERMANENT -> SmartShuffleRemoteDisposition.REMOVE
        SmartShuffleRemoteFailureKind.NOT_ELIGIBLE -> SmartShuffleRemoteDisposition.KEEP_NORMAL_HANDLING
        SmartShuffleRemoteFailureKind.TEMPORARY -> {
            val failures = temporaryFailureCounts.getOrDefault(remoteMediaId, 0) + 1
            temporaryFailureCounts[remoteMediaId] = failures
            if (failures == 1) SmartShuffleRemoteDisposition.DEFER_ONCE
            else SmartShuffleRemoteDisposition.REMOVE
        }
    }

    @Synchronized
    fun rejectLocal(localSongId: Long) {
        rejectedLocalIds += localSongId
    }

    @Synchronized
    fun rejectedLocalSongIds(): Set<Long> = rejectedLocalIds.toSet()

    @Synchronized
    fun resolved(remoteMediaId: String) {
        temporaryFailureCounts.remove(remoteMediaId)
    }

    @Synchronized
    fun reset() {
        temporaryFailureCounts.clear()
        rejectedLocalIds.clear()
    }
}

internal object SmartShuffleFallbackPolicy {
    const val PREPARE_REMAINING_MS = 30_000L
    const val RESERVE_REMAINING_MS = 5_000L
    const val DEMANDED_REMOTE_TIMEOUT_MS = 6_000L
    const val DEFER_PLAYABLE_ITEMS = 3

    fun canCrossfadeInto(isPendingRemote: Boolean): Boolean = !isPendingRemote

    fun shouldPrepare(
        durationMs: Long,
        positionMs: Long,
        isPendingRemote: Boolean,
    ): Boolean {
        if (!isPendingRemote) return false
        if (durationMs == C.TIME_UNSET || durationMs <= 0L) return true
        return durationMs - positionMs.coerceAtLeast(0L) <= PREPARE_REMAINING_MS
    }

    fun readinessDeadlineMs(durationMs: Long, positionMs: Long): Long {
        if (durationMs == C.TIME_UNSET || durationMs <= 0L) return DEMANDED_REMOTE_TIMEOUT_MS
        return (durationMs - positionMs - RESERVE_REMAINING_MS).coerceAtLeast(1L)
    }

    fun classifyPlaybackError(errorCode: Int): SmartShuffleRemoteFailureKind = when (errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        -> SmartShuffleRemoteFailureKind.TEMPORARY

        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
        PlaybackException.ERROR_CODE_AUTHENTICATION_EXPIRED,
        PlaybackException.ERROR_CODE_NOT_AVAILABLE_IN_REGION,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        -> SmartShuffleRemoteFailureKind.PERMANENT

        else -> SmartShuffleRemoteFailureKind.NOT_ELIGIBLE
    }

    fun classifyResolverFailure(
        httpStatus: Int?,
        timedOut: Boolean,
    ): SmartShuffleRemoteFailureKind = when {
        timedOut -> SmartShuffleRemoteFailureKind.TEMPORARY
        httpStatus == 408 || httpStatus == 429 || httpStatus != null && httpStatus >= 500 ->
            SmartShuffleRemoteFailureKind.TEMPORARY
        httpStatus != null -> SmartShuffleRemoteFailureKind.PERMANENT
        else -> SmartShuffleRemoteFailureKind.PERMANENT
    }

    fun deferredInsertionIndex(failedIndex: Int, queueSizeAfterReplacement: Int): Int =
        (failedIndex + 1 + DEFER_PLAYABLE_ITEMS).coerceIn(0, queueSizeAfterReplacement)
}

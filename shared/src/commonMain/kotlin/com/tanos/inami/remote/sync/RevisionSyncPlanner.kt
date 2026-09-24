package com.tanos.inami.remote.sync

sealed interface RevisionSyncPlan {
    /** Cache already matches the host revision: no catalog transfer. */
    data object NoOp : RevisionSyncPlan

    /** Fetch host changes after [afterRevision] up to [targetRevision]. */
    data class Delta(val afterRevision: Long, val targetRevision: Long) : RevisionSyncPlan

    /**
     * Fetch a full paged snapshot pinned to [pinnedRevision]. Once stored, plan again with the pinned
     * revision as the cached one to catch up on anything that changed during the snapshot (FOCUS §36).
     */
    data class FullSnapshot(val pinnedRevision: Long) : RevisionSyncPlan
}

/**
 * Decides how to bring one cached collection up to the host revision (FOCUS §35-36, §111-112).
 * The host always wins: when its revision moves backwards (reset or reinstall) the cache is rebuilt.
 */
object RevisionSyncPlanner {
    /**
     * @param cachedRevision revision the local cache holds, or null if never synced.
     * @param serverRevision current host revision from bootstrap or an event.
     * @param fullResyncRequired host reported `FULL_RESYNC_REQUIRED`.
     * @param oldestDeltaRevision lowest `afterRevision` the host journal can still serve, if known.
     */
    fun plan(
        cachedRevision: Long?,
        serverRevision: Long,
        fullResyncRequired: Boolean = false,
        oldestDeltaRevision: Long? = null,
    ): RevisionSyncPlan {
        require(serverRevision >= 0L) { "Server revision must not be negative" }
        require(cachedRevision == null || cachedRevision >= 0L) { "Cached revision must not be negative" }
        return when {
            cachedRevision == null || fullResyncRequired -> RevisionSyncPlan.FullSnapshot(serverRevision)
            serverRevision == cachedRevision -> RevisionSyncPlan.NoOp
            serverRevision < cachedRevision -> RevisionSyncPlan.FullSnapshot(serverRevision)
            oldestDeltaRevision != null && cachedRevision < oldestDeltaRevision ->
                RevisionSyncPlan.FullSnapshot(serverRevision)
            else -> RevisionSyncPlan.Delta(afterRevision = cachedRevision, targetRevision = serverRevision)
        }
    }

    /**
     * Idempotency guard for mutation responses, WebSocket echoes and reconnect replays: a revision
     * equal to or older than the applied one is ignored.
     */
    fun shouldApply(incomingRevision: Long, appliedRevision: Long?): Boolean =
        appliedRevision == null || incomingRevision > appliedRevision

    /** Every page of a full snapshot must come from the pinned revision; otherwise restart the snapshot. */
    fun isSnapshotPageConsistent(pinnedRevision: Long, pageRevision: Long): Boolean =
        pinnedRevision == pageRevision
}

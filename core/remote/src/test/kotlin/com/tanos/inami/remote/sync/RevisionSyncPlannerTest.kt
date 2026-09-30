package com.tanos.inami.remote.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RevisionSyncPlannerTest {
    @Test
    fun firstConnectionTakesAFullSnapshotPinnedToTheServerRevision() {
        assertEquals(RevisionSyncPlan.FullSnapshot(500), RevisionSyncPlanner.plan(cachedRevision = null, serverRevision = 500))
    }

    @Test
    fun sameRevisionTransfersNothing() {
        assertEquals(RevisionSyncPlan.NoOp, RevisionSyncPlanner.plan(cachedRevision = 500, serverRevision = 500))
    }

    @Test
    fun newerServerRevisionRequestsChangesAfterTheCachedOne() {
        assertEquals(
            RevisionSyncPlan.Delta(afterRevision = 500, targetRevision = 503),
            RevisionSyncPlanner.plan(cachedRevision = 500, serverRevision = 503),
        )
    }

    @Test
    fun fullResyncRequiredForcesASnapshot() {
        assertEquals(
            RevisionSyncPlan.FullSnapshot(900),
            RevisionSyncPlanner.plan(cachedRevision = 500, serverRevision = 900, fullResyncRequired = true),
        )
        assertEquals(
            RevisionSyncPlan.FullSnapshot(500),
            RevisionSyncPlanner.plan(cachedRevision = 500, serverRevision = 500, fullResyncRequired = true),
        )
    }

    @Test
    fun cacheOlderThanTheHostJournalNeedsASnapshot() {
        assertEquals(
            RevisionSyncPlan.FullSnapshot(900),
            RevisionSyncPlanner.plan(cachedRevision = 100, serverRevision = 900, oldestDeltaRevision = 400),
        )
        assertEquals(
            RevisionSyncPlan.Delta(afterRevision = 400, targetRevision = 900),
            RevisionSyncPlanner.plan(cachedRevision = 400, serverRevision = 900, oldestDeltaRevision = 400),
        )
    }

    @Test
    fun hostRevisionGoingBackwardsRebuildsTheCacheBecauseTheHostWins() {
        assertEquals(RevisionSyncPlan.FullSnapshot(12), RevisionSyncPlanner.plan(cachedRevision = 500, serverRevision = 12))
    }

    @Test
    fun snapshotIsPinnedThenCaughtUpWithADelta() {
        val first = RevisionSyncPlanner.plan(cachedRevision = null, serverRevision = 500)
        val pinned = (first as RevisionSyncPlan.FullSnapshot).pinnedRevision

        assertTrue(RevisionSyncPlanner.isSnapshotPageConsistent(pinned, pageRevision = 500))
        assertFalse(RevisionSyncPlanner.isSnapshotPageConsistent(pinned, pageRevision = 501))

        // Library changed to 503 while pages were fetched at 500.
        assertEquals(
            RevisionSyncPlan.Delta(afterRevision = 500, targetRevision = 503),
            RevisionSyncPlanner.plan(cachedRevision = pinned, serverRevision = 503),
        )
    }

    @Test
    fun duplicateAndOlderRevisionsAreIgnored() {
        assertTrue(RevisionSyncPlanner.shouldApply(incomingRevision = 1, appliedRevision = null))
        assertTrue(RevisionSyncPlanner.shouldApply(incomingRevision = 504, appliedRevision = 503))
        assertFalse(RevisionSyncPlanner.shouldApply(incomingRevision = 503, appliedRevision = 503))
        assertFalse(RevisionSyncPlanner.shouldApply(incomingRevision = 480, appliedRevision = 503))
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeServerRevisionIsRejected() {
        RevisionSyncPlanner.plan(cachedRevision = null, serverRevision = -1)
    }
}

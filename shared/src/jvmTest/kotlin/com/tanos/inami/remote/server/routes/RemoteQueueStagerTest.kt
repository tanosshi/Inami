package com.tanos.inami.remote.server.routes

import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.server.RemoteServerException
import com.tanos.inami.remote.transport.*
import org.junit.Assert.*
import org.junit.Test

class RemoteQueueStagerTest {
    private fun batch(id: String = "build", offset: Int = 0, total: Int = 1200, revision: Long = 5) =
        RemotePlayItemRequest(songIds = List(minOf(500, total - offset)) { ((offset + it) % 3 + 1).toString() },
            startIndex = minOf(700, total - 1), expectedQueueRevision = revision,
            stage = RemoteQueueStage(id, offset, total))
    private fun fails(code: RemoteErrorCode, block: () -> Unit) {
        try { block(); fail("Expected $code") }
        catch (failure: RemoteServerException) { assertEquals(code, failure.code) }
    }

    @Test fun completeBuildPreservesAllDuplicateOccurrencesAndOrder() {
        val stages = RemoteQueueStager()
        assertNull(stages.append("client", batch(), 5))
        assertNull(stages.append("client", batch(offset = 500), 5))
        val result = stages.append("client", batch(offset = 1000), 5)
        assertEquals(List(1200) { (it % 3 + 1).toString() }, result)
    }

    @Test fun buildsAreClientBoundAndExpireWithoutBackgroundWork() {
        var now = 0L
        val stages = RemoteQueueStager(clockMs = { now }, ttlMs = 100)
        stages.append("a", batch(), 5)
        fails(RemoteErrorCode.CONFLICT) { stages.append("b", batch(offset = 500), 5) }
        assertNull(stages.append("a", batch(offset = 500), 5))
        now = 100
        fails(RemoteErrorCode.CONFLICT) { stages.append("a", batch(offset = 1000), 5) }
        assertNull(stages.append("b", batch(), 5))
    }

    @Test fun revisionConflictAndOutOfOrderChunksDiscardTheBuild() {
        val stages = RemoteQueueStager()
        stages.append("a", batch(), 5)
        fails(RemoteErrorCode.CONFLICT) { stages.append("a", batch(offset = 500), 6) }
        fails(RemoteErrorCode.CONFLICT) { stages.append("a", batch(offset = 500), 5) }
        stages.append("a", batch(), 5)
        fails(RemoteErrorCode.CONFLICT) { stages.append("a", batch(offset = 1000), 5) }
    }

    @Test fun oneClientCannotOccupyMultipleBuildSlots() {
        val stages = RemoteQueueStager(capacity = 2)
        stages.append("a", batch(id = "old"), 5)
        stages.append("a", batch(id = "replacement"), 5)
        assertNull(stages.append("b", batch(), 5))
        fails(RemoteErrorCode.CONFLICT) { stages.append("a", batch(id = "old", offset = 500), 5) }
        assertNull(stages.append("a", batch(id = "replacement", offset = 500), 5))
        assertNotNull(stages.append("a", batch(id = "replacement", offset = 1000), 5))
    }

    @Test fun concurrentBuildsAndTotalSizeAreBounded() {
        val stages = RemoteQueueStager(capacity = 1)
        stages.append("a", batch(), 5)
        fails(RemoteErrorCode.SERVER_BUSY) { stages.append("b", batch(), 5) }
        try { RemoteQueueStage("large", 0, 10001); fail("Over limit") }
        catch (_: IllegalArgumentException) { }
    }
}

package com.tanos.inami.remote.host

import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.server.RemoteServerException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RemoteCatalogCacheTest {
    @Test fun aCatalogIsNeverKeptWhileNoObserverCanInvalidateIt() = runBlocking<Unit> {
        val cache = RemoteCatalogCache<Int>()
        var builds = 0
        assertEquals(1, cache.get { ++builds })
        assertEquals(2, cache.get { ++builds })
        cache.observerAttached()
        assertEquals(3, cache.get { ++builds })
        assertEquals(3, cache.get { ++builds })
        cache.invalidate()
        assertEquals(4, cache.get { ++builds })
        cache.observerDetached()
        assertEquals(5, cache.get { ++builds })
        assertEquals(6, cache.get { ++builds })
    }

    @Test fun aBuildThatRacesAChangeIsRetriedOnceBeforeConflicting() = runBlocking<Unit> {
        val cache = RemoteCatalogCache<Int>().apply { observerAttached() }
        var builds = 0
        assertEquals(2, cache.get { (++builds).also { if (it == 1) cache.invalidate() } })
        assertEquals(2, cache.get { ++builds })
        cache.invalidate()
        try {
            cache.get { cache.invalidate(); ++builds }
            fail("A catalog that keeps changing must report a conflict")
        } catch (failure: RemoteServerException) { assertEquals(RemoteErrorCode.CONFLICT, failure.code) }
        assertEquals(4, builds)
        assertEquals(5, cache.get { ++builds })
    }

    @Test fun onlyAnIntactFolderKeyIsReused() {
        assertNull(RemoteFolderTree.storedKeyOrNull(null))
        assertNull(RemoteFolderTree.storedKeyOrNull(ByteArray(0)))
        assertNull(RemoteFolderTree.storedKeyOrNull(ByteArray(31)))
        assertNull(RemoteFolderTree.storedKeyOrNull(ByteArray(33)))
        assertNotNull(RemoteFolderTree.storedKeyOrNull(ByteArray(RemoteFolderTree.KEY_BYTES)))
    }
}

package com.tanos.inami.remote.session

import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteHandoverTest {
    @Test fun aLongQueueMovesAroundTheCurrentSong() {
        val items = (0 until 10).toList()
        assertEquals(items to 3, RemoteHandover.window(items, 3, max = 10))
        assertEquals((2 until 6).toList() to 2, RemoteHandover.window(items, 4, max = 4))
        assertEquals((0 until 4).toList() to 1, RemoteHandover.window(items, 1, max = 4))
        assertEquals((6 until 10).toList() to 3, RemoteHandover.window(items, 9, max = 4))
    }
}

package com.tanos.inami.data

import com.tanos.inami.model.PlaylistSort
import com.tanos.inami.model.PlaylistSortField
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistSortStoreTest {
    @Test
    fun `sorts survive saving and unreadable ones are dropped`() {
        val sort = PlaylistSort(PlaylistSortField.ARTIST, descending = true)
        val saved = setOf(PlaylistSortStore.encode("PL12-_x", sort), "GONE|true|7", "broken")

        assertEquals(mapOf("PL12-_x" to sort), PlaylistSortStore.decode(saved))
    }
}

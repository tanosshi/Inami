package com.tanos.inami.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tanos.inami.model.PlaylistShelf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlaylistShelfStoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `pins keep their order and one playlist is pinned once under all its names`() = runTest {
        val store = store()
        store.setPinned(listOf("1", "PLa"), pinned = true)
        store.setPinned(listOf("2"), pinned = true)
        store.setPinned(listOf("3"), pinned = true)
        store.setPinned(listOf("PLa", "1"), pinned = false)
        assertEquals(listOf("2", "3"), store.shelf.first().pins)
    }

    @Test
    fun `a deleted playlist leaves nothing behind`() = runTest {
        val store = store()
        store.setPinned(listOf("1"), pinned = true)
        store.recordPlay("1", 10L)
        store.recordPlay("1", 20L)
        store.recordPlay("PL|x", 30L)
        assertEquals(mapOf("1" to 20L, "PL|x" to 30L), store.shelf.first().lastPlayedSec)
        store.forget("1")
        store.forget("PL|x")
        assertEquals(PlaylistShelf(), store.shelf.first())
    }

    private fun kotlinx.coroutines.test.TestScope.store() = PlaylistShelfStore(
        PreferenceDataStoreFactory.create(scope = backgroundScope) { folder.root.resolve("shelf.preferences_pb") },
    )
}

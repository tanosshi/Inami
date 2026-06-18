package com.tanos.inami.data.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IgnoredFolderMatcherTest {
    @Test
    fun `parse storage path normalizes volume and separators`() {
        assertEquals(
            StoragePath(volume = "primary", path = "music/podcasts"),
            parseStoragePath("external_primary:Music\\Podcasts/"),
        )
    }

    @Test
    fun `folder matches itself and descendants`() {
        assertTrue(isSameOrDescendant("Music/Podcasts", "Music/Podcasts"))
        assertTrue(isSameOrDescendant("Music/Podcasts/Season 1", "Music/Podcasts"))
    }

    @Test
    fun `folder does not match a sibling with the same prefix`() {
        assertFalse(isSameOrDescendant("Music/Podcasts Old", "Music/Podcasts"))
    }
}

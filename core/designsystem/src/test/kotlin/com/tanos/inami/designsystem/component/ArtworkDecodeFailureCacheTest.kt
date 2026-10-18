package com.tanos.inami.designsystem.component

import java.io.FileNotFoundException
import java.io.IOException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkDecodeFailureCacheTest {
    private val nullBitmap = IllegalStateException("BitmapFactory returned a null bitmap. Often this means...")

    @Test
    fun remembersPermanentLocalFailures() {
        val cache = ArtworkDecodeFailureCache(maxEntries = 8)
        assertTrue(cache.record("content://media/external/audio/albumart/37847", nullBitmap))
        assertTrue(cache.record("/storage/emulated/0/Music/cover.jpg", FileNotFoundException()))
        assertTrue(cache.isKnownFailure("content://media/external/audio/albumart/37847"))
        assertTrue(cache.isKnownFailure("/storage/emulated/0/Music/cover.jpg"))
        assertFalse(cache.isKnownFailure("content://media/external/audio/albumart/1"))
    }

    @Test
    fun ignoresTransientErrorsAndNetworkArtwork() {
        val cache = ArtworkDecodeFailureCache(maxEntries = 8)
        assertFalse(cache.record("content://media/external/audio/albumart/2", IOException("timeout")))
        assertFalse(cache.record("content://media/external/audio/albumart/3", SecurityException()))
        assertFalse(cache.record("https://example.com/cover.jpg", nullBitmap))
        assertFalse(cache.record("//example.com/cover.jpg", nullBitmap))
        assertFalse(cache.record("inami-remote://host/artwork/1", nullBitmap))
        assertFalse(cache.isKnownFailure("content://media/external/audio/albumart/2"))
        assertFalse(cache.isKnownFailure("https://example.com/cover.jpg"))
    }

    @Test
    fun evictsLeastRecentlyUsedBeyondCapacity() {
        val cache = ArtworkDecodeFailureCache(maxEntries = 2)
        cache.record("content://a", nullBitmap)
        cache.record("content://b", nullBitmap)
        assertTrue(cache.isKnownFailure("content://a"))
        cache.record("content://c", nullBitmap)
        assertTrue(cache.isKnownFailure("content://a"))
        assertFalse(cache.isKnownFailure("content://b"))
        assertTrue(cache.isKnownFailure("content://c"))
    }
}

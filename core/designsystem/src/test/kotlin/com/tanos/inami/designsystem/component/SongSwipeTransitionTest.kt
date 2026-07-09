package com.tanos.inami.designsystem.component

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongSwipeTransitionTest {
    @Test
    fun targetIsCurrentOnlyAfterMatchingSongLands() {
        assertFalse(isSongSwipeTargetCurrent(targetSongId = null, currentSongId = null))
        assertFalse(isSongSwipeTargetCurrent(targetSongId = 2L, currentSongId = 1L))
        assertFalse(isSongSwipeTargetCurrent(targetSongId = 2L, currentSongId = null))
        assertTrue(isSongSwipeTargetCurrent(targetSongId = 2L, currentSongId = 2L))
    }
}
package com.tanos.inami.feature.library.browse

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Stars
import org.junit.Assert.assertEquals
import org.junit.Test

class GenreVisualsTest {
    @Test
    fun specificRulesWinOverBroadOnes() {
        assertEquals(Icons.Rounded.ElectricBolt, genreIcon("Folk Metal"))
        assertEquals(Icons.Rounded.Stars, genreIcon("K-Pop"))
        assertEquals(Icons.Rounded.Speaker, genreIcon("Classic Rock"))
    }

    @Test
    fun wholeWordsKeepLookalikeGenresApart() {
        assertEquals(Icons.Rounded.BeachAccess, genreIcon("Dancehall"))
        assertEquals(Icons.Rounded.GraphicEq, genreIcon("Dubstep"))
        assertEquals(Icons.Rounded.BeachAccess, genreIcon("dub"))
    }

    @Test
    fun punctuationVariantsMatchTheSameRule() {
        assertEquals(Icons.Rounded.Mic, genreIcon("Hip-Hop"))
        assertEquals(Icons.Rounded.Mic, genreIcon("hip hop"))
        assertEquals(Icons.Rounded.Favorite, genreIcon("R&B"))
    }

    @Test
    fun unknownOrBlankFallsBackToMusicNote() {
        assertEquals(Icons.Rounded.MusicNote, genreIcon("Zeuhl"))
        assertEquals(Icons.Rounded.MusicNote, genreIcon("   "))
    }
}

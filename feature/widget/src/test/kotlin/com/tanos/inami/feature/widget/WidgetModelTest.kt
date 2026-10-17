package com.tanos.inami.feature.widget

import com.tanos.inami.feature.widget.data.WidgetJson
import com.tanos.inami.feature.widget.data.WidgetStudioState
import com.tanos.inami.feature.widget.model.ArtShape
import com.tanos.inami.feature.widget.model.ColorSource
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetElement
import com.tanos.inami.feature.widget.model.WidgetLayout
import com.tanos.inami.feature.widget.model.WidgetPresets
import com.tanos.inami.feature.widget.sync.lyricWindow
import com.tanos.inami.feature.widget.sync.nextLyricChange
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetModelTest {

    private val synced = Lyrics.Synced(
        listOf(
            LyricLine(1_000L, "first"),
            LyricLine(4_000L, ""),
            LyricLine(7_000L, "third"),
        ),
    )

    @Test
    fun lyricWindowBeforeFirstLineShowsNoteAndUpcomingLine() {
        val window = lyricWindow(synced, 500L)!!
        assertEquals("♪", window.current)
        assertEquals("first", window.next)
        assertNull(window.previous)
    }

    @Test
    fun lyricWindowReplacesBlankLinesAndKeepsNeighbours() {
        val window = lyricWindow(synced, 5_000L)!!
        assertEquals("first", window.previous)
        assertEquals("♪", window.current)
        assertEquals("third", window.next)
    }

    @Test
    fun nextLyricChangeCountsToNextLineAndStopsAtEnd() {
        assertEquals(2_000L, nextLyricChange(synced, 5_000L))
        assertNull(nextLyricChange(synced, 8_000L))
        assertNull(nextLyricChange(Lyrics.Plain("a\nb"), 0L))
    }

    @Test
    fun plainAndMissingLyrics() {
        val plain = lyricWindow(Lyrics.Plain("\n line one \n\nline two"), 0L)!!
        assertEquals("line one", plain.current)
        assertEquals("line two", plain.next)
        assertFalse(plain.synced)
        assertNull(lyricWindow(Lyrics.None, 0L))
    }

    @Test
    fun livePositionExtrapolatesOnlyWhilePlayingAndClampsToDuration() {
        val playing = NowPlayingSnapshot(title = "t", isPlaying = true, positionMs = 10_000L, durationMs = 12_000L, sampledAtElapsedMs = 1_000L)
        assertEquals(11_500L, playing.livePositionMs(nowElapsedMs = 2_500L))
        assertEquals(12_000L, playing.livePositionMs(nowElapsedMs = 60_000L))
        assertEquals(10_000L, playing.copy(isPlaying = false).livePositionMs(nowElapsedMs = 60_000L))
        assertEquals(0f, NowPlayingSnapshot().progress(nowElapsedMs = 0L))
    }

    @Test
    fun styleSurvivesJsonRoundTripAndUnknownKeys() {
        val style = WidgetPresets.defaultFor(WidgetLayout.EXPRESSIVE).copy(
            artShape = ArtShape.COOKIE_9,
            hidden = setOf(WidgetElement.TIMES),
            colors = WidgetPresets.defaultFor(WidgetLayout.EXPRESSIVE).colors.copy(source = ColorSource.CUSTOM, accentOverride = 0xFF123456),
        )
        val state = WidgetStudioState(instances = mapOf(42 to style), presets = listOf(style))
        val json = WidgetJson.encodeToString(WidgetStudioState.serializer(), state)
        assertEquals(state, WidgetJson.decodeFromString(WidgetStudioState.serializer(), json))
        val withExtra = json.replaceFirst("{", "{\"futureField\":1,")
        assertEquals(state, WidgetJson.decodeFromString(WidgetStudioState.serializer(), withExtra))
    }

    @Test
    fun everyLayoutHasABuiltInDefaultAndHiddenPartsBelongToIt() {
        WidgetLayout.entries.forEach { layout ->
            val style = WidgetPresets.defaultFor(layout)
            assertTrue(WidgetPresets.isBuiltIn(style.id))
            assertTrue(style.hidden.all { it in layout.elements })
        }
        assertEquals(WidgetPresets.all.size, WidgetPresets.all.map { it.id }.toSet().size)
    }
}

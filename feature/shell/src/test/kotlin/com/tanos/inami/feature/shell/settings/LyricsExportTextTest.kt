package com.tanos.inami.feature.shell.settings

import com.tanos.inami.data.LyricsExportSummary
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsExportTextTest {
    @Test
    fun `a folder that takes nothing is a failure`() {
        assertEquals(
            LyricsExportUiState.Failed("Inami couldn't write to that folder. Pick another one."),
            LyricsExportSummary(syncedFound = 12, exported = 0, skipped = 0, failed = 12).toUiState(),
        )
    }

    @Test
    fun `nothing saved yet says what to do first`() {
        assertEquals(
            LyricsExportUiState.Failed("No synced lyrics saved yet. Play a few songs with lyrics first."),
            LyricsExportSummary(syncedFound = 0, exported = 0, skipped = 0, failed = 0).toUiState(),
        )
    }

    @Test
    fun `what was left out is named`() {
        assertEquals(
            LyricsExportUiState.Success(
                "Saved the lyrics of 1 song. 2 left out, another song has the same file name. 3 couldn't be written",
            ),
            LyricsExportSummary(syncedFound = 6, exported = 1, skipped = 2, failed = 3).toUiState(),
        )
    }
}

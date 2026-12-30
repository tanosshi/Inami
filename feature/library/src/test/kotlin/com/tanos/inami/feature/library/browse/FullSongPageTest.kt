package com.tanos.inami.feature.library.browse

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class FullSongPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val online = Song(
        id = 7, title = "Nightcall", artist = "Kavinsky", album = "", durationMs = 1_000,
        sourceUri = "https://example.com/1", source = SongSource.STREAM, streamSourceUrl = "https://example.com/1",
    )

    @Test
    fun `the small sheet leads to the full page`() {
        var opened = 0
        compose.setContent {
            MaterialTheme { SongPropertiesContent(online, origin = null, onBack = {}, fullPage = FullSongPage(editable = true) { opened++ }) }
        }
        compose.onNodeWithText("Edit or see everything").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    @Test
    fun `an unrelated library song with the same id is not opened`() {
        assertTrue(online.copy(title = "Edited name").isSameSongAs(online))
        assertTrue(online.copy(streamSourceUrl = null).isSameSongAs(online))
        assertFalse(online.copy(title = "Other", streamSourceUrl = null).isSameSongAs(online))
    }

    @Test
    fun `a file of a picked folder is looked up, since its id is negative like one opened from another app`() {
        val file = online.copy(id = -5, source = SongSource.LOCAL, streamSourceUrl = null)
        assertFalse(file.surelyInLibrary)
        assertTrue(file.isSameSongAs(file.copy(durationMs = 2)))
        assertTrue(file.copy(id = 5).surelyInLibrary)
        assertFalse(online.surelyInLibrary)
    }

    @Test
    fun `only a song with a public link has an online page`() {
        assertTrue(online.hasOnlinePage)
        assertFalse(online.copy(streamSourceUrl = null).hasOnlinePage)
        assertFalse(online.copy(source = SongSource.LOCAL).hasOnlinePage)
    }
}

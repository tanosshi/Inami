package com.tanos.inami.feature.library.playlist

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.core.app.ActivityOptionsCompat
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class PlaylistExportRestoreTest {
    @get:Rule
    val compose = createComposeRule()

    private class Picker : ActivityResultRegistry(), ActivityResultRegistryOwner {
        var request: Int? = null
        override val activityResultRegistry get() = this
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            request = requestCode
        }
    }

    @Test
    fun `a file picked while the songs load again is written once they are there`() {
        val song = Song(1, "First song", "Artist", "Album", durationMs = 1_000, sourceUri = "file:///Music/a.mp3")
        val ready = PlaylistShareSongs.Ready(listOf(song), emptyList())
        val target = Uri.parse("content://documents/mix.m3u")
        val written = ByteArrayOutputStream()
        shadowOf(RuntimeEnvironment.getApplication().contentResolver).registerOutputStream(target, written)
        val picker = Picker()
        var songs by mutableStateOf<PlaylistShareSongs>(ready)
        var dismissed = false
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) {
                MaterialTheme {
                    PlaylistShareSheet("Mix", null, null, songs, onRetrySongs = {}, onDismiss = { dismissed = true })
                }
            }
        }
        compose.onNodeWithText("Export M3U file").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil { picker.request != null }

        songs = PlaylistShareSongs.Loading
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnUiThread { picker.dispatchResult(picker.request!!, Activity.RESULT_OK, Intent().setData(target)) }
        compose.waitForIdle()
        assertEquals(0, written.size())

        songs = ready
        // Only a wait for idle lets the main thread see the new songs and the finished file.
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            dismissed
        }
        assertTrue(written.toString().contains("First song"))
    }
}

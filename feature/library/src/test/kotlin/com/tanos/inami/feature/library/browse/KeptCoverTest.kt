package com.tanos.inami.feature.library.browse

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import com.tanos.inami.designsystem.component.ArtworkImage
import kotlinx.coroutines.awaitCancellation
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class KeptCoverTest {
    private data class Cover(val name: String, val arrives: Boolean)

    @get:Rule
    val compose = createComposeRule()

    private var fetched = 0
    private var cover by mutableStateOf(Cover("first", arrives = true))
    private var song by mutableStateOf(1L)

    @Before
    fun setUp() {
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(RuntimeEnvironment.getApplication()).components {
                add(
                    Fetcher.Factory<Cover> { data, _, _ ->
                        Fetcher {
                            if (!data.arrives) awaitCancellation()
                            ImageFetchResult(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImage(), false, DataSource.NETWORK)
                                .also { fetched++ }
                        }
                    },
                )
            }.build(),
        )
    }

    @After
    fun tearDown() = SingletonImageLoader.reset()

    private fun placeholderShows() = compose.onAllNodesWithText("no cover").fetchSemanticsNodes().isNotEmpty()

    private fun showFirstSong() {
        compose.setContent {
            MaterialTheme {
                ArtworkImage(
                    model = cover,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    crossfade = false,
                    fallbackIcon = { Text("no cover") },
                    retainPreviousCover = true,
                    coverOwner = song,
                )
            }
        }
        compose.waitUntil(10_000) { fetched == 1 && !placeholderShows() }
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun `the last song's cover goes away when the next one takes long`() {
        showFirstSong()
        song = 2L
        cover = Cover("second", arrives = false)
        compose.mainClock.advanceTimeBy(200)
        assertFalse(placeholderShows())
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(placeholderShows())
    }

    @Test
    fun `a slow better cover of the same song keeps the one it has`() {
        showFirstSong()
        cover = Cover("better", arrives = false)
        compose.mainClock.advanceTimeBy(5_000)
        assertFalse(placeholderShows())
    }
}

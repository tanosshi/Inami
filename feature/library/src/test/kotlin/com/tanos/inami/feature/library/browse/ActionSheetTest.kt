package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiActionSheet
import com.tanos.inami.designsystem.component.InamiActionSheetContent
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.SheetAction
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class ActionSheetTest {
    @get:Rule
    val compose = createComposeRule()

    private val tapped = mutableListOf<String>()

    private fun show(fontScale: Float = 1f, enabled: Boolean = true) = compose.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            MaterialTheme {
                Box(Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                    InamiActionSheetContent(
                        title = "Whatever It Takes",
                        subtitle = "Imagine Dragons",
                        primary = listOf(
                            SheetAction("Play", Icons.Rounded.PlayArrow, emphasized = true, enabled = enabled) {},
                            SheetAction("Play next", Icons.AutoMirrored.Rounded.QueueMusic) {},
                            SheetAction("Add to playlist", Icons.AutoMirrored.Rounded.PlaylistAdd, shortLabel = "Playlist") {},
                        ),
                        groups = listOf(
                            listOf(SheetAction("Add to queue", Icons.AutoMirrored.Rounded.PlaylistPlay) {}),
                            listOf(
                                SheetAction("Go to artist", Icons.Rounded.Person) {},
                                SheetAction("Go to album", Icons.Rounded.Album) {},
                            ),
                            emptyList(),
                            listOf(
                                SheetAction("Show properties", Icons.Rounded.Info) {},
                                SheetAction("Select", Icons.Rounded.CheckCircle) {},
                                SheetAction("Share", Icons.Rounded.Share) {},
                            ),
                            listOf(SheetAction("Delete", Icons.Rounded.DeleteOutline, destructive = true) {}),
                        ),
                        onAction = { tapped += it.label },
                        artwork = { ArtworkImage(null, null, it, shape = InamiArtworkShapes.thumbnail) },
                    )
                }
            }
        }
    }

    @Test
    fun `large buttons and rows run their action and keep their full name for screen readers`() {
        show()
        compose.onNodeWithContentDescription("Add to playlist").performClick()
        compose.onNodeWithText("Delete").performScrollTo().performClick()
        assertEquals(listOf("Add to playlist", "Delete"), tapped)
    }

    @Test
    fun `the last action is reachable with the largest font`() {
        show(fontScale = 2f)
        compose.onNodeWithText("Delete").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(listOf("Delete"), tapped)
    }

    @Test
    fun `a disabled button does nothing`() {
        show(enabled = false)
        compose.onNodeWithContentDescription("Play").assertIsNotEnabled().performClick()
        assertEquals(emptyList<String>(), tapped)
    }

    private var open by mutableStateOf(true)
    private var dismissals = 0

    private fun showSheet(action: () -> Unit) = compose.setContent {
        MaterialTheme {
            if (open) {
                InamiActionSheet(
                    title = "Song",
                    primary = listOf(SheetAction("Play", Icons.Rounded.PlayArrow, onClick = action)),
                    groups = emptyList(),
                    onDismiss = {
                        dismissals++
                        open = false
                    },
                    artwork = {},
                )
            }
        }
    }

    @Test
    fun `tapping an action runs it once and closes the sheet once`() {
        showSheet { tapped += "Play" }
        compose.onNodeWithContentDescription("Play").performClick()
        compose.waitForIdle()
        assertEquals(listOf("Play"), tapped)
        assertEquals(1, dismissals)
    }

    @Test
    fun `an action that leaves the screen still reports the sheet as closed`() {
        showSheet { open = false }
        compose.onNodeWithContentDescription("Play").performClick()
        compose.waitForIdle()
        assertEquals(1, dismissals)
    }
}

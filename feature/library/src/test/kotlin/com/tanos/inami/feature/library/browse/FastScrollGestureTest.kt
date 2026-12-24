package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.InamiTabPager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Replays finger paths from a screen recording of the Playlists and Tracks tabs, as millis to dp from the touch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w450dp-h900dp-xhdpi")
class FastScrollGestureTest {
    @get:Rule
    val compose = createComposeRule()

    private val list = LazyListState(firstVisibleItemIndex = 60)
    private val pager = PagerState(currentPage = 1) { 3 }
    private var enabled by mutableStateOf(true)
    private var grabbed = false

    private fun show() = compose.setContent {
        MaterialTheme {
            InamiTabPager(pager, Modifier.fillMaxSize().testTag("tabs")) { page ->
                if (page != 1) return@InamiTabPager
                InamiFastScrollbar(
                    listState = list,
                    items = List(200) { it },
                    labelForItem = { item, _, _ -> "$item" },
                    isEnabled = enabled,
                    onDraggingChanged = { if (it) grabbed = true },
                ) {
                    LazyColumn(Modifier.fillMaxSize(), list) {
                        items(200) { Text("$it", Modifier.fillMaxWidth().height(64.dp)) }
                    }
                }
            }
        }
    }

    private fun TouchInjectionScope.follow(from: Offset, path: List<Triple<Long, Float, Float>>) {
        var at = 0L
        var x = 0f
        var y = 0f
        path.forEach { (millis, toX, toY) ->
            val steps = ((millis - at) / 8).toInt().coerceAtLeast(1)
            val fromX = x
            val fromY = y
            repeat(steps) { step ->
                val part = (step + 1f) / steps
                x = fromX + (toX - fromX) * part
                y = fromY + (toY - fromY) * part
                moveTo(from + Offset(x.dp.toPx(), y.dp.toPx()), delayMillis = (millis - at) / steps)
            }
            at = millis
        }
    }

    private fun edge(path: List<Triple<Long, Float, Float>>) {
        show()
        compose.onNodeWithTag("tabs").performTouchInput {
            val from = Offset(width - 18.dp.toPx(), 280.dp.toPx())
            down(from)
            follow(from, path)
            up()
        }
        compose.waitForIdle()
    }

    @Test
    fun `losing the bar mid scroll leaves the drag with the list`() {
        show()
        val from = Offset(450f, 560f)
        val tabs = compose.onNodeWithTag("tabs")
        tabs.performTouchInput {
            down(from)
            follow(from, listOf(Triple(30L, 1f, 2f), Triple(60L, 7f, 33f)))
        }
        compose.runOnIdle { enabled = false }
        val before = compose.runOnIdle { list.firstVisibleItemIndex }
        tabs.performTouchInput {
            val now = from + Offset(7.dp.toPx(), 33.dp.toPx())
            follow(now, listOf(Triple(60L, 23f, 109f), Triple(140L, 50f, 211f)))
        }
        compose.runOnIdle {
            assertEquals(0f, pager.currentPageOffsetFraction, 0f)
            assertEquals(1, pager.currentPage)
            assertTrue(list.firstVisibleItemIndex < before)
        }
    }

    @Test
    fun `a quick swipe on the edge scrolls the list`() {
        edge(listOf(Triple(30L, 0f, 12f), Triple(60L, 0f, 33f), Triple(90L, 0f, 63f), Triple(120L, 0f, 82f), Triple(200L, 4f, 133f)))
        assertFalse(grabbed)
        assertTrue(list.firstVisibleItemIndex < 60)
    }

    @Test
    fun `a steady drag on the edge grabs the bar`() {
        edge(listOf(Triple(60L, 0f, 4f), Triple(90L, 1f, 9f), Triple(120L, 3f, 19f), Triple(200L, 3f, 55f), Triple(400L, 2f, 115f)))
        assertTrue(grabbed)
        // The finger ends 395 dp down a 900 dp track, which is about 40 percent of 200 rows.
        assertTrue("${list.firstVisibleItemIndex}", list.firstVisibleItemIndex in 65..85)
    }

    @Test
    fun `resting on the edge and then dragging grabs the bar`() {
        edge(listOf(Triple(200L, 0f, 3f), Triple(300L, 1f, 14f), Triple(400L, 7f, 77f)))
        assertTrue(grabbed)
    }
}

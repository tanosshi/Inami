package com.tanos.inami.diagnostics

import android.app.Application
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.util.zip.ZipFile

class RecordedApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PerfDiagnostics.install(this)
        ProfiledDiagnostics.install(this, DiagnosticOptions(testing = true, buildType = "qa", gitCommit = "abc1234"))
    }
}

/** The whole way of a bug: something is tapped, the bug is marked and named, and the archive explains it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = RecordedApp::class, qualifiers = "w411dp-h891dp-xhdpi")
class TestersRecordingTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var played = 0

    @Test
    fun `a marked bug ends up in the archive with the tap and the screen before it`() {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Button(onClick = { played++ }) { Text("Play song") }
                    BugCatcher()
                }
            }
        }
        compose.waitForIdle()
        val window = compose.activity.window.decorView
        val x = window.width / 2f
        val y = window.height / 2f

        touch(window, MotionEvent.ACTION_DOWN, x, y)
        touch(window, MotionEvent.ACTION_UP, x, y)
        settle()
        assertEquals(1, played)

        val second = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        val third = MotionEvent.ACTION_POINTER_DOWN or (2 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        touch(window, MotionEvent.ACTION_DOWN, x, y)
        touch(window, second, x, y, fingers = 2)
        touch(window, third, x, y, fingers = 3)
        touch(window, MotionEvent.ACTION_UP, x, y)
        waitFor("the moment to be kept") { ProfiledDiagnostics.draft.value?.step == BugStep.READY }
        assertEquals("the three-finger tap must not reach the button", 1, played)

        compose.onNodeWithText("What went wrong?").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("Nothing played")
        compose.onNodeWithText("Save").performSemanticsAction(SemanticsActions.OnClick)
        waitFor("the bug to be saved") { ProfiledDiagnostics.draft.value == null && ProfiledDiagnostics.snapshot.value.bugs.isNotEmpty() }
        assertEquals("Nothing played", ProfiledDiagnostics.snapshot.value.bugs.single().note)

        val pulled = File.createTempFile("bugs", ".zip")
        Robolectric.setupContentProvider(BugReportsProvider::class.java, "bugs")
            .openFile(Uri.parse("content://bugs"), "r")
            .let { ParcelFileDescriptor.AutoCloseInputStream(it) }
            .use { from -> pulled.outputStream().use(from::copyTo) }
        ZipFile(pulled).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            val note = names.single { it.endsWith("/bug.md") }
            assertTrue(zip.getInputStream(zip.getEntry(note)).bufferedReader().readText().contains("Nothing played"))
            assertTrue("$names", listOf("screen.webp", "screen.txt", "timeline.txt").all { "${note.substringBeforeLast('/')}/$it" in names })
        }
        pulled.delete()

        ProfiledDiagnostics.export()
        waitFor("the archive") { ProfiledDiagnostics.snapshot.value.export.let { it is ExportState.Done || it is ExportState.Failed } }
        val report = (ProfiledDiagnostics.snapshot.value.export as ExportState.Done).report
        assertTrue(report.verified)
        ZipFile(File(report.file)).use { zip ->
            fun text(name: String) = zip.getInputStream(zip.entries().asSequence().first { it.name.endsWith(name) }).bufferedReader().readText()
            assertTrue(text("START-HERE.md").contains("Nothing played"))
            val bug = zip.entries().asSequence().first { it.name.endsWith("bug.md") }.name.substringBeforeLast('/')
            assertTrue(text("$bug/timeline.txt"), text("$bug/timeline.txt").contains("gesture=tap target=\"Play song\" role=Button reacts=true"))
            assertTrue(text("$bug/screen.txt").contains("Play song"))
            assertNotNull("no picture of the moment", zip.getEntry("$bug/screen.webp"))
        }
    }

    private fun touch(view: View, action: Int, x: Float, y: Float, fingers: Int = 1) {
        val now = SystemClock.uptimeMillis()
        val ids = Array(fingers) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val places = Array(fingers) {
            MotionEvent.PointerCoords().apply {
                this.x = x + it * 80
                this.y = y
                pressure = 1f
                size = 1f
            }
        }
        val event = MotionEvent.obtain(now, now, action, fingers, ids, places, 0, 0, 1f, 1f, 0, 0, 0, 0)
        compose.runOnUiThread { view.dispatchTouchEvent(event) }
        event.recycle()
    }

    private fun settle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        compose.waitForIdle()
    }

    /** The recorder works on its own threads, so real time has to pass as well. */
    private fun waitFor(what: String, done: () -> Boolean) {
        val giveUpAt = System.nanoTime() + 20_000_000_000L
        while (!done()) {
            check(System.nanoTime() < giveUpAt) { "Waited too long for $what: ${ProfiledDiagnostics.snapshot.value.export}" }
            Thread.sleep(20)
            settle()
        }
    }
}

package com.tanos.inami.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class TestersLogTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun line(wallMs: Long, text: String) = "${Timeline.stamp(wallMs)}  100  101 I Inami   : $text"

    @Test
    fun `the time of a log line is read, and stack trace lines without one are not mistaken for it`() {
        assertEquals("2023-11-14 22:13:20.000", stampOf(line(NOW, "hello")))
        assertEquals("", stampOf("--------- beginning of crash"))
        assertEquals("", stampOf(""))
    }

    @Test
    fun `full log files are packed and the oldest go first`() {
        val log = RollingLog(folder.root, maxFileBytes = 200, budgetBytes = 400, now = { NOW })
        repeat(200) { log.append(line(NOW + it, "line $it")) }
        log.close()

        val files = logFiles(folder.root)
        assertTrue(files.all { it.name.endsWith(".gz") })
        assertTrue(files.sumOf(File::length) <= 400)
        assertTrue(readLog(files.last()) { it.last() }!!.endsWith("line 199"))
        assertEquals(Timeline.stamp(NOW + 199), RollingLog(folder.root).lastStampOnDisk())
    }

    @Test
    fun `a file left open by a killed app is packed at the next start`() {
        RollingLog(folder.root, now = { NOW }).apply {
            append(line(NOW, "before the crash"))
            flush()
        }
        RollingLog(folder.root).compressLeftovers()

        val file = logFiles(folder.root).single()
        assertTrue(file.name.endsWith(".log.gz"))
        assertTrue(readLog(file) { it.single() }!!.endsWith("before the crash"))
    }

    @Test
    fun `a marked bug comes back as saved and an unfinished one does not`() {
        val marks = BugMarks(folder.root)
        val mark = BugMark(NOW, BugKind.PLAYBACK, BugTime.RECENT, "Song stopped \"twice\"", "player", "1.0 (1) abc")
        marks.save(mark)
        marks.folder(NOW + 5).mkdirs()

        assertEquals(listOf(mark), marks.all())
        marks.delete(NOW)
        assertEquals(emptyList<BugMark>(), marks.all())
    }

    @Test
    fun `every bug folder holds what happened around it and nothing else`() {
        val session = folder.newFolder("session")
        val pictures = folder.newFolder("pictures")
        val target = folder.newFolder("target")
        BugMarks(File(session, "bugs")).save(BugMark(NOW, BugKind.ONLINE, BugTime.NOW, "Didn't play", "home", "1.0"))
        RollingLog(File(session, "logs"), now = { NOW }).apply {
            append(line(NOW - 60 * 60_000L, "an hour ago"))
            append(line(NOW - 1_000L, "just before"))
            flush()
        }
        File(pictures, "${NOW - 2_000L}-tap.webp").writeText("a")
        File(pictures, "${NOW - 60 * 60_000L}-tap.webp").writeText("b")
        val events = sequenceOf(
            event("touch", NOW - 60 * 60_000L, mapOf("target" to "Old")),
            event("touch", NOW - 3_000L, mapOf("target" to "Play")),
            event("stream_failed", NOW - 1_000L, mapOf("error" to "HTTP 403 for all")),
            event("memory", NOW - 500L, mapOf("pssMb" to "10")),
        )

        BugArchive.write(session, pictures, { events }, target)

        val bug = target.listFiles()!!.single()
        assertEquals("2023-11-14_22-13-20-online", bug.name)
        val story = File(bug, "timeline.txt").readLines()
        assertEquals(2, story.size)
        assertTrue(story[0].contains("target=Play"))
        assertTrue(story[1].contains("error=\"HTTP 403 for all\""))
        assertEquals(1, File(bug, "log.txt").readLines().size)
        assertEquals(listOf("${NOW - 2_000L}-tap.webp"), File(bug, "pictures").list()!!.toList())
        assertTrue(File(bug, "bug.md").readText().contains("Didn't play"))
    }

    @Test
    fun `a testers archive starts with the bugs and the problems`() {
        val files = DiagnosticSessionFiles(folder.root)
        val meta = SessionMeta.new(NOW, 0)
        val session = files.sessionDir(meta.id)
        files.writeMeta(meta.id, meta)
        BugMarks(File(session, "bugs")).save(BugMark(NOW, BugKind.LOOKS, BugTime.NOW, "Title is cut off", "home", "1.0"))
        val store = DiagnosticStore(directory = session, compressClosedSegments = false)
        store.start()
        store.enqueue(event("player_error", NOW, mapOf("code" to "ERROR_CODE_IO_BAD_HTTP_STATUS")))
        store.flushNow(3_000)
        store.close()
        val environment = testEnvironment().copy(testers = TestersEvidence(mapOf("settings" to "theme = DARK"), emptyList()))

        val report = DiagnosticExporter(environment).export(session, meta, testStats())

        assertTrue(report.verified)
        ZipFile(File(report.file)).use { zip ->
            val start = zip.getInputStream(zip.getEntry("START-HERE.md")).bufferedReader().readText()
            assertTrue(start.contains("Title is cut off"))
            assertTrue(start.contains("ERROR_CODE_IO_BAD_HTTP_STATUS"))
            assertEquals("theme = DARK", zip.getInputStream(zip.getEntry("state/settings.txt")).bufferedReader().readText())
        }
    }

    @Test
    fun `only starts that ended in a crash count as failed`() {
        fun after(end: ProcessEnd) = SessionMeta.new(NOW, 0).apply {
            startupFailures = 2
            processes += ProcessInstance("a", 1, NOW, 0, NOW, NOW, end)
        }.failedStarts()

        assertEquals(3, after(ProcessEnd.CRASH))
        assertEquals(3, after(ProcessEnd.ANR))
        assertEquals(0, after(ProcessEnd.UNKNOWN))
        assertEquals(0, SessionMeta.new(NOW, 0).failedStarts())
    }

    @Test
    fun `fields of a settings text are split where the settings are, not inside them`() {
        val fields = fieldsOf("AppSettings(theme=DARK, order=[A, B], net=Net(offline=false, saver=S(a=1, b=2)), name=)")

        assertEquals(mapOf("theme" to "DARK", "order" to "[A, B]", "net" to "Net(offline=false, saver=S(a=1, b=2))", "name" to ""), fields)
        assertFalse("b" in fields)
    }

    @Test
    fun `swipes are named by where the finger went`() {
        assertEquals("swipe_left", swipeName(-90f, 20f))
        assertEquals("swipe_down", swipeName(10f, 200f))
    }

    private fun event(name: String, wallMs: Long, fields: Map<String, String>) = DiagnosticEvent(
        seq = wallMs % 100_000,
        sessionId = "session",
        processInstance = "proc",
        pid = 1,
        wallTimeMs = wallMs,
        uptimeMs = 0,
        monotonicNs = 0,
        category = DiagnosticCategory.UI,
        name = name,
        severity = Severity.INFO,
        fields = fields,
    )

    private fun testEnvironment() = ExportEnvironment(
        appVersion = "1.0",
        versionCode = 1,
        applicationId = "com.tanos.inami.full.testers",
        buildType = "qa",
        gitCommit = "abc",
        device = "test",
        manufacturer = "JUnit",
        model = "Test",
        androidRelease = "14",
        sdk = 34,
        abi = "arm64-v8a",
        totalRamMb = 8_000,
        verbosity = DiagnosticVerbosity.DETAILED,
        categories = DiagnosticCategory.ALL,
        sampling = "",
        budgetBytes = 512L * 1024 * 1024,
        segmentBytes = 6L * 1024 * 1024,
    )

    private fun testStats() = CollectionStats(
        droppedQueue = 0,
        emergencyRecords = 0,
        repairedSegments = 0,
        trimmedSegments = 0,
        queueCapacity = 4096,
        flushWindowMs = 1_500,
    )

    private companion object {
        const val NOW = 1_700_000_000_000L
    }
}

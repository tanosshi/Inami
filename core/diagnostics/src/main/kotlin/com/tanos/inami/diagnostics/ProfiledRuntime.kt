package com.tanos.inami.diagnostics

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.pm.PackageInfo
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import com.tanos.inami.common.ProviderDiagnostics
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.designsystem.component.AppMessages
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class ProfiledRuntime(private val app: Application, private val options: DiagnosticOptions = DiagnosticOptions()) {

    private val root = File(app.filesDir, ROOT)
    private val files = DiagnosticSessionFiles(root)
    private val settingsStore = DiagnosticSettingsStore(
        app,
        if (options.testing) {
            DiagnosticSettings(verbosity = DiagnosticVerbosity.DETAILED, budgetBytes = TESTING_BUDGET_BYTES)
        } else {
            DiagnosticSettings()
        },
    )
    private val recorder = DiagnosticRecorder()
    private val actions = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "InamiDiagnosticsActions").apply {
            priority = Thread.MIN_PRIORITY
            isDaemon = true
        }
    }

    private val _snapshot = MutableStateFlow(ProfiledSnapshot())
    val snapshot: StateFlow<ProfiledSnapshot> = _snapshot.asStateFlow()

    private val lock = Any()
    @Volatile private var meta: SessionMeta? = null
    private var store: DiagnosticStore? = null
    private var samplers: DiagnosticSamplers? = null
    private var crashCapture: CrashCapture? = null
    private var exportState: ExportState = ExportState.Idle
    private var lastStorageBytes = 0L
    private var lastFreeDisk = 0L
    private var lastStorageRefreshMs = 0L
    private var previousSessionCount = 0
    private var collectorIssue: String? = null
    private var installed = false
    val testing: Boolean get() = options.testing
    private var droppedBug = 0L
    private var logCapture: LogCapture? = null
    private val shots by lazy { ScreenShots { meta?.takeIf { store != null }?.let { File(files.sessionDir(it.id), SCREENS) } } }
    private val ui by lazy { UiTrace(app, shots) { store != null } }
    private val states = ConcurrentHashMap<String, () -> String>()
    @Volatile private var bugs: List<BugMark> = emptyList()

    private val _draft = MutableStateFlow<BugDraft?>(null)
    val draft: StateFlow<BugDraft?> = _draft.asStateFlow()

    fun install() {
        if (installed) return
        installed = true
        DiagnosticSink.recorder = recorder
        PerfDiagnostics.addSink(DiagnosticSink)
        recorder.updateSettings(settingsStore.current)
        if (options.testing) {
            ui.install()
            PerfDiagnostics.addSink { kind, _ -> if (kind in Timeline.PROBLEMS || kind == "message") ui.problem(kind) }
        }
        actions.execute {
            runCatching { resolvePreviousExits() }.onFailure { Log.w(TAG, "Could not read exit history", it) }
            runCatching { resumeIfActive() }.onFailure { Log.e(TAG, "Could not resume diagnostics", it) }
            if (options.testing) runCatching { keepTesting() }.onFailure { Log.e(TAG, "Could not start the testing log", it) }
            refreshStorage()
            publish()
        }
    }

    fun markRunning() {
        actions.execute {
            val current = meta ?: return@execute
            if (current.startupFailures == 0 && !current.crashLoopGuard) return@execute
            if (options.testing && store == null && current.phase == SessionPhase.ACTIVE) resumeActiveSession(manual = true)
            current.startupFailures = 0
            current.crashLoopGuard = false
            current.collectorIssue = null
            collectorIssue = null
            files.writeMeta(current.id, current)
            recorder.record(
                DiagnosticCategory.SESSION,
                "process_running",
                Severity.INFO,
                mapOf("sinceAppStartMs" to (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()).toString()),
            )
            publish()
        }
    }

    fun start() {
        actions.execute {
            val current = meta
            when {
                current == null -> beginSession(reason = "user_start")
                current.phase == SessionPhase.STOPPED -> beginSession(reason = "new_after_stop")
                store == null -> resumeActiveSession(manual = true)
            }
            refreshStorage()
            publish()
        }
    }

    fun stop() {
        actions.execute {
            stopCollection(reason = "user_stop", finalizeSession = true)
            publish()
        }
    }

    fun startNewSession() {
        actions.execute {
            stopCollection(reason = "new_session", finalizeSession = true)
            beginSession(reason = "new_session")
            refreshStorage()
            publish()
        }
    }

    fun clear() {
        actions.execute {
            stopCollection(reason = "clear", finalizeSession = false)
            runCatching { root.listFiles().orEmpty().forEach(File::deleteRecursively) }
            meta = null
            settingsStore.setCollectionEnabled(false)
            settingsStore.setActiveSession(null)
            exportState = ExportState.Idle
            collectorIssue = null
            recorder.updateSettings(settingsStore.current)
            lastStorageBytes = 0
            bugs = emptyList()
            if (options.testing) beginSession(reason = "clear")
            refreshStorage()
            publish()
        }
    }

    fun export() {
        if (exportState is ExportState.Running) return
        exportState = ExportState.Running("Preparing", System.currentTimeMillis())
        publish()
        actions.execute {
            val current = meta
            if (current == null) {
                exportState = ExportState.Failed("There is no session to export yet.", System.currentTimeMillis())
                publish()
                return@execute
            }
            val started = System.currentTimeMillis()
            try {
                flushAndPersist(current)
                val report = exporter().export(
                    sessionDir = files.sessionDir(current.id),
                    session = current,
                    stats = collectionStats(),
                    onStage = { stage ->
                        exportState = ExportState.Running(stage, started)
                        publish()
                    },
                )
                exportState = ExportState.Done(report)
                recorder.record(
                    DiagnosticCategory.SESSION,
                    "collection",
                    Severity.INFO,
                    mapOf(
                        "action" to "export",
                        "verified" to report.verified.toString(),
                        "entries" to report.entries.toString(),
                        "bytes" to report.bytes.toString(),
                    ),
                )
            } catch (error: Throwable) {
                Log.e(TAG, "Export failed", error)
                exportState = ExportState.Failed(error.message ?: error.javaClass.simpleName, System.currentTimeMillis())
            } finally {
                refreshStorage()
                publish()
            }
        }
    }

    fun setVerbosity(verbosity: DiagnosticVerbosity) {
        settingsStore.setVerbosity(verbosity)
        recorder.updateSettings(settingsStore.current)
        recorder.record(DiagnosticCategory.SESSION, "collection", Severity.INFO, mapOf("action" to "verbosity", "value" to verbosity.id))
        publish()
    }

    fun setCategory(category: DiagnosticCategory, enabled: Boolean) {
        val next = settingsStore.current.categories.toMutableSet()
        if (enabled) next.add(category) else next.remove(category)
        settingsStore.setCategories(next)
        recorder.updateSettings(settingsStore.current)
        recorder.record(
            DiagnosticCategory.SESSION,
            "collection",
            Severity.INFO,
            mapOf("action" to "category", "value" to category.id, "enabled" to enabled.toString()),
        )
        publish()
    }

    fun setBudget(bytes: Long) {
        settingsStore.setBudget(bytes)
        store?.setBudget(settingsStore.current.budgetBytes)
        recorder.record(
            DiagnosticCategory.SESSION,
            "collection",
            Severity.INFO,
            mapOf("action" to "budget", "bytes" to settingsStore.current.budgetBytes.toString()),
        )
        publish()
    }

    fun snapshotNow(): ProfiledSnapshot = buildSnapshot()

    fun publish() {
        _snapshot.value = buildSnapshot()
    }

    fun refreshStorage() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastStorageRefreshMs < STORAGE_REFRESH_MS) return
        lastStorageRefreshMs = now
        val sessionDir = meta?.let { files.sessionDir(it.id) }
        lastStorageBytes = if (options.testing) store?.storageBytes() ?: 0L else sizeOf(sessionDir ?: root)
        lastFreeDisk = runCatching { sessionDir?.usableSpace ?: root.usableSpace }.getOrDefault(0)
        previousSessionCount = files.sessionIds().count { it != meta?.id }
        _snapshot.value = buildSnapshot()
    }

    fun requestStorageRefresh() {
        lastStorageRefreshMs = 0
        actions.execute {
            refreshStorage()
            publish()
        }
    }

    /** The testers build records from the first start on, without anyone turning it on. */
    private fun keepTesting() {
        val current = meta
        if (store == null && current?.crashLoopGuard != true) beginSession(reason = "auto_start")
        files.sessionIds().filter { it != meta?.id }.dropLast(EARLIER_SESSIONS).forEach { files.sessionDir(it).deleteRecursively() }
    }

    /** Lets another part of the app say how things stand when a bug is marked or the log is saved. */
    fun provideState(name: String, read: () -> String) {
        states[name] = read
    }

    private fun readStates(): Map<String, String> = states.toSortedMap().mapValues { (_, read) ->
        runCatching { ProviderDiagnostics.withoutPersonalData(read()) }.getOrElse { "Couldn't read this: $it" }
    }

    /** Main thread. Keeps the moment first and asks about it afterwards, so nothing on screen has changed yet. */
    fun startBug() {
        if (_draft.value != null) return
        val id = System.currentTimeMillis()
        val draft = BugDraft(id, PerfDiagnostics.currentScreen)
        _draft.value = draft
        PerfDiagnostics.event("bug") { "id=$id step=marked" }
        ui.evidence { picture, outline ->
            actions.execute {
                if (droppedBug == id) return@execute
                val saved = runCatching {
                    if (store == null) keepTesting()
                    val folder = marks()?.folder(id)?.apply { mkdirs() } ?: throw IOException("Nothing is being recorded")
                    picture?.copyTo(File(folder, BugMarks.PICTURE), overwrite = true)
                    File(folder, BugMarks.OUTLINE).writeText(ProviderDiagnostics.withoutPersonalData(outline))
                    File(folder, BugMarks.STATE).writeText(readStates().entries.joinToString("\n\n") { "== ${it.key}\n${it.value}" })
                    // Kept right away, so a crash before the sheet is answered doesn't lose the bug.
                    if (!File(folder, BugMarks.NOTE).exists()) marks()?.save(draft.mark(BugKind.OTHER, BugTime.NOW, ""))
                }.onFailure { Log.w(TAG, "Couldn't keep the marked bug", it) }.isSuccess
                _draft.update { current ->
                    if (current?.id == id && current.step == BugStep.COLLECTING) current.copy(step = if (saved) BugStep.READY else BugStep.FAILED) else current
                }
            }
        }
    }

    private fun BugDraft.mark(kind: BugKind, time: BugTime, note: String): BugMark {
        val version = currentBuildStamp()?.let { "${it.version} (${it.code}) ${options.gitCommit}".trim() }.orEmpty()
        return BugMark(id, kind, time, note, screen, version)
    }

    fun saveBug(kind: BugKind, time: BugTime, note: String, closing: Boolean) {
        val draft = _draft.value ?: return
        if (draft.step == BugStep.SAVING) return
        _draft.value = draft.copy(step = BugStep.SAVING)
        actions.execute {
            val saved = runCatching {
                (marks() ?: throw IOException("Nothing is being recorded")).save(draft.mark(kind, time, note.trim()))
                PerfDiagnostics.event("bug") { "id=${draft.id} step=saved kind=$kind when=$time note=${PerfDiagnostics.quote(note.trim().take(400))}" }
                flushAndPersist()
            }.onFailure { Log.w(TAG, "Couldn't save the marked bug", it) }.isSuccess
            _draft.value = if (saved || closing) null else draft.copy(step = BugStep.FAILED)
            if (saved) AppMessages.show("Bug saved. It's in Settings › Help & diagnostics, under Testing log.") else if (closing) AppMessages.show("Couldn't save the bug.")
            refreshBugs()
            publish()
        }
    }

    /** Any thread but the main one. Every bug still kept, zipped into [target]. */
    fun writeBugs(target: File) {
        actions.submit {
            val current = meta ?: throw IOException("Nothing is being recorded")
            flushAndPersist(current)
            exporter().exportBugs(files.sessionDir(current.id), target)
        }.get()
    }

    fun dropBug() {
        val draft = _draft.value ?: return
        _draft.value = null
        actions.execute {
            droppedBug = draft.id
            marks()?.delete(draft.id)
            refreshBugs()
        }
    }

    fun deleteBug(id: Long) {
        actions.execute {
            marks()?.delete(id)
            refreshBugs()
            publish()
        }
    }

    private fun marks(): BugMarks? = meta?.let { BugMarks(File(files.sessionDir(it.id), BugMarks.DIRECTORY)) }

    private fun refreshBugs() {
        bugs = marks()?.all().orEmpty()
    }

    private fun beginSession(reason: String) {
        val nowWall = System.currentTimeMillis()
        val created = SessionMeta.new(nowWall, SystemClock.elapsedRealtime())
        meta = created
        files.writeMeta(created.id, created)
        settingsStore.setActiveSession(created.id)
        settingsStore.setCollectionEnabled(true)
        recorder.updateSettings(settingsStore.current)
        startCollection(created, resumed = false, reason = reason)
    }

    private fun resumeIfActive() {
        val activeId = settingsStore.current.activeSessionId
            ?: files.sessionIds().lastOrNull()?.takeIf { files.readMeta(it)?.phase == SessionPhase.ACTIVE }
        if (activeId == null) {
            publish()
            return
        }
        val loaded = files.readMeta(activeId) ?: return
        meta = loaded
        if (loaded.phase != SessionPhase.ACTIVE) {
            publish()
            return
        }
        val build = currentBuildStamp()
        if (build != null && sessionBuildChanged(loaded, build.version, build.code, build.installedAtMs)) {
            stopCollection(reason = "app_update", finalizeSession = true)
            beginSession(reason = "app_update")
            refreshStorage()
            publish()
            return
        }
        loaded.startupFailures = loaded.failedStarts()
        val open = loaded.processes.lastOrNull { it.end == ProcessEnd.RUNNING }
        if (open != null) {
            open.end = ProcessEnd.UNKNOWN
            open.endedWallMs = System.currentTimeMillis()
            loaded.interruptions++
            loaded.lastInterruption = "Process ended without a clean stop"
            loaded.crashes += 0
        }
        if (loaded.startupFailures >= CRASH_LOOP_THRESHOLD) {
            loaded.crashLoopGuard = true
            loaded.startupFailures = 0
            val issue = "Auto-resume paused after $CRASH_LOOP_THRESHOLD start attempts without a first frame."
            loaded.collectorIssue = issue
            files.writeMeta(loaded.id, loaded)
            collectorIssue = issue
            publish()
            return
        }
        files.writeMeta(loaded.id, loaded)
        startCollection(loaded, resumed = true, reason = "process_restart")
    }

    private fun resumeActiveSession(manual: Boolean) {
        val current = meta ?: return
        val build = currentBuildStamp()
        if (build != null && sessionBuildChanged(current, build.version, build.code, build.installedAtMs)) {
            stopCollection(reason = "app_update", finalizeSession = true)
            beginSession(reason = "app_update")
            refreshStorage()
            publish()
            return
        }
        if (manual && current.crashLoopGuard) {
            current.crashLoopGuard = false
            current.startupFailures = 0
            collectorIssue = null
            recorder.record(
                DiagnosticCategory.SESSION,
                "collection",
                Severity.INFO,
                mapOf("action" to "manual_resume_after_guard"),
            )
        }
        startCollection(current, resumed = true, reason = if (manual) "manual_resume" else "resume")
    }

    private fun startCollection(session: SessionMeta, resumed: Boolean, reason: String) {
        val checkpointWall = session.lastRecordWallMs
        val previousEnd = session.processes.lastOrNull()?.end
        stopCollection(reason = "restart_internal", finalizeSession = false)
        val nowWall = System.currentTimeMillis()
        val nowUptime = SystemClock.elapsedRealtime()
        val build = currentBuildStamp()
        val process = ProcessInstance(
            id = UUID.randomUUID().toString().take(8) + "-" + nowWall.toString(36),
            pid = Process.myPid(),
            startedWallMs = nowWall,
            startedUptimeMs = nowUptime,
            lastSeenWallMs = nowWall,
            appVersion = build?.version.orEmpty(),
            versionCode = build?.code ?: 0,
            installedAtMs = build?.installedAtMs ?: 0,
        )
        session.processes += process
        session.processCount++
        session.phase = SessionPhase.ACTIVE
        session.stoppedWallMs = 0
        session.lastRecordWallMs = session.lastRecordWallMs.takeIf { it > 0 } ?: nowWall
        files.writeMeta(session.id, session)
        settingsStore.setActiveSession(session.id)
        settingsStore.setCollectionEnabled(true)

        val sessionDir = files.sessionDir(session.id)
        val created = DiagnosticStore(
            directory = sessionDir,
            budgetBytes = settingsStore.current.budgetBytes,
        )
        created.start()
        store = created
        if (options.testing) {
            val previousPid = session.processes.dropLast(1).lastOrNull()?.pid
            logCapture = LogCapture(File(sessionDir, LOGS)).also { it.start(previousPid) }
            refreshBugs()
        }
        // stopCollection overwrites the meta timestamp with "now"; the last real record on disk is the honest gap start.
        val previousWall = maxOf(checkpointWall, created.lastWallOnDisk())
        val gapMs = (nowWall - previousWall).coerceAtLeast(0)
        val startSequence = maxOf(session.nextSeq, created.lastSequenceOnDisk() + 1)
        recorder.bind(created, session.id, process.id, startSequence, settingsStore.current)
        recorder.updateScreen(PerfDiagnostics.currentScreen)

        val sampler = DiagnosticSamplers(
            app = app,
            recorder = recorder,
            settings = { settingsStore.current },
            storeProvider = { store },
            sessionDirProvider = { meta?.let { files.sessionDir(it.id) } },
        )
        samplers = sampler
        sampler.start()

        crashCapture = CrashCapture(
            app = app,
            recorder = recorder,
            sessionDir = sessionDir,
            sessionId = session.id,
            processInstance = process.id,
            onFatal = { onFatalCrash(session, process) },
        ).also { it.install() }

        val processStartElapsed = Process.getStartElapsedRealtime()
        val processStartedWallMs = nowWall - (nowUptime - processStartElapsed).coerceAtLeast(0)
        recorder.record(
            DiagnosticCategory.SYSTEM,
            "process_start",
            Severity.INFO,
            mapOf(
                "processInstance" to process.id,
                "pid" to process.pid.toString(),
                "restarts" to (session.processCount - 1).toString(),
                "sinceProcessStartMs" to (nowUptime - processStartElapsed).coerceAtLeast(0).toString(),
                "processStartedWallMs" to processStartedWallMs.toString(),
            ),
        )
        session.collectorIssue?.let { issue ->
            recorder.recordCritical(
                DiagnosticCategory.SESSION,
                "collector_issue",
                Severity.ERROR,
                mapOf("reason" to "previous_start_guard", "detail" to issue),
            )
            session.collectorIssue = null
            runCatching { files.writeMeta(session.id, session) }
        }
        if (resumed && reason == "process_restart") {
            recorder.recordCritical(
                DiagnosticCategory.SYSTEM,
                "process_interrupted",
                Severity.WARN,
                mapOf(
                    "gapMs" to gapMs.toString(),
                    "reason" to (endSummary(previousEnd) ?: session.lastInterruption ?: "process ended without a clean stop"),
                    "previousRecordWall" to previousWall.toString(),
                ),
            )
        }
        recorder.record(
            DiagnosticCategory.SESSION,
            "session",
            Severity.INFO,
            mapOf(
                "action" to if (resumed) "resumed" else "started",
                "reason" to reason,
                "sessionId" to session.id,
                "processInstance" to process.id,
                "gapMs" to gapMs.toString(),
                "restarts" to (session.processCount - 1).toString(),
                "verbosity" to settingsStore.current.verbosity.id,
                "sampling" to SamplingIntervals.forVerbosity(settingsStore.current.verbosity).describe(),
                "sinceAppStartMs" to (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()).toString(),
            ),
        )
        if (resumed) {
            recorder.record(
                DiagnosticCategory.SYSTEM,
                "process_resumed",
                Severity.INFO,
                mapOf(
                    "gapMs" to gapMs.toString(),
                    "processesBefore" to (session.processCount - 1).toString(),
                    "interruptions" to session.interruptions.toString(),
                ),
            )
        }
        persistSoon(session)
        sampler.sampleNow()
        publish()
    }

    private fun stopCollection(reason: String, finalizeSession: Boolean) {
        val current = meta
        val liveEvents = store?.eventCount ?: 0
        val liveSegments = store?.segmentCount() ?: 0
        if (store != null) {
            recorder.record(
                DiagnosticCategory.SESSION,
                "session",
                Severity.INFO,
                mapOf("action" to if (finalizeSession) "stopped" else "detached", "reason" to reason),
            )
            flushAndPersist()
        }
        logCapture?.stop()
        logCapture = null
        samplers?.stop()
        samplers = null
        crashCapture?.uninstall()
        crashCapture = null
        store?.close()
        store = null
        recorder.unbind()
        val ended = System.currentTimeMillis()
        if (current != null) {
            val open = current.processes.lastOrNull { it.end == ProcessEnd.RUNNING }
            if (open != null) {
                open.end = if (finalizeSession) ProcessEnd.CLEAN else ProcessEnd.UNKNOWN
                open.endedWallMs = ended
            }
            current.lastRecordWallMs = ended
            current.events += liveEvents
            current.segments += liveSegments
            if (finalizeSession) {
                current.phase = SessionPhase.STOPPED
                current.stoppedWallMs = ended
                settingsStore.setCollectionEnabled(false)
            }
            runCatching { files.writeMeta(current.id, current) }
            if (finalizeSession) settingsStore.setActiveSession(current.id)
        }
    }

    private fun onFatalCrash(session: SessionMeta, process: ProcessInstance) {
        val now = System.currentTimeMillis()
        process.end = ProcessEnd.CRASH
        process.endedWallMs = now
        session.crashes++
        session.lastRecordWallMs = now
        runCatching { files.writeMeta(session.id, session) }
        store?.flushNow(CRASH_FLUSH_MS)
    }

    private fun flushAndPersist(session: SessionMeta? = meta) {
        val target = session ?: return
        target.nextSeq = recorder.nextSequence()
        target.lastRecordWallMs = System.currentTimeMillis()
        val open = target.processes.lastOrNull { it.end == ProcessEnd.RUNNING }
        open?.lastSeenWallMs = target.lastRecordWallMs
        runCatching { files.writeMeta(target.id, target) }
        store?.flushNow()
        logCapture?.flush()
    }

    private fun persistSoon(session: SessionMeta) {
        session.nextSeq = recorder.nextSequence()
        runCatching { files.writeMeta(session.id, session) }
    }

    private fun resolvePreviousExits() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val manager = app.getSystemService(ActivityManager::class.java) ?: return
        val handledUntil = settingsStore.lastHandledExitWall()
        val exits = runCatching {
            manager.getHistoricalProcessExitReasons(app.packageName, 0, MAX_EXIT_RECORDS)
        }.getOrDefault(emptyList())
        val fresh = exits.filter { it.timestamp > handledUntil }.sortedBy { it.timestamp }
        if (fresh.isEmpty()) return
        val currentMeta = meta ?: settingsStore.current.activeSessionId?.let { files.readMeta(it) }
        fresh.forEach { exit ->
            val label = exitReasonLabel(exit.reason)
            val end = endFor(exit.reason)
            val crashLike = end == ProcessEnd.CRASH || end == ProcessEnd.NATIVE_CRASH || end == ProcessEnd.ANR
            val process = currentMeta?.processes?.lastOrNull { it.startedWallMs <= exit.timestamp }
                ?: currentMeta?.processes?.lastOrNull()
            val wasRunning = process?.end == ProcessEnd.RUNNING
            if (process != null && wasRunning) {
                process.end = end
                process.endedWallMs = exit.timestamp
                if (crashLike && currentMeta != null) currentMeta.crashes = currentMeta.crashes + 1
            }
            val fields = mapOf(
                "reason" to label,
                "exitTimestamp" to exit.timestamp.toString(),
                "importance" to exit.importance.toString(),
                "pssMb" to (exit.pss / 1024).toString(),
                "rssMb" to (exit.rss / 1024).toString(),
                "description" to DiagnosticPrivacy.cleanMessage(exit.description.orEmpty().take(300)),
                "process" to (process?.id ?: "unknown"),
                "status" to if (exit.status in 0..255) exit.status.toString() else "n/a",
            )
            if (store != null) {
                recorder.recordCritical(DiagnosticCategory.SYSTEM, "previous_exit", Severity.WARN, fields)
            } else {
                currentMeta?.let { writeOrphanExit(it, fields) }
            }
            if (end == ProcessEnd.ANR) writeAnrTrace(exit, currentMeta)
        }
        settingsStore.setLastHandledExitWall(fresh.maxOf { it.timestamp })
        currentMeta?.let { runCatching { files.writeMeta(it.id, it) } }
        meta = currentMeta
    }

    private fun writeOrphanExit(session: SessionMeta, fields: Map<String, String>) {
        val dir = File(files.sessionDir(session.id), "crashes").apply { mkdirs() }
        val file = File(dir, "exit-${System.currentTimeMillis()}-${fields["reason"] ?: "unknown"}.json")
        if (!file.exists()) {
            runCatching {
                file.writeText(
                    buildString {
                        append("{\"kind\":\"previous_exit\"")
                        fields.forEach { (key, value) ->
                            append(",").append(DiagnosticJson.quote(key)).append(':').append(DiagnosticJson.quote(value))
                        }
                        append('}')
                    },
                    StandardCharsets.UTF_8,
                )
            }
        }
    }

    private fun writeAnrTrace(exit: ApplicationExitInfo, session: SessionMeta?) {
        if (session == null) return
        val trace = runCatching {
            exit.traceInputStream?.use { input -> readLimited(input, MAX_ANR_TRACE_CHARS) }
        }.getOrNull() ?: return
        val dir = File(files.sessionDir(session.id), "crashes").apply { mkdirs() }
        runCatching {
            File(dir, "anr-${exit.timestamp}.txt").writeText(
                buildString {
                    appendLine("Android reported an ANR for ${app.packageName}")
                    appendLine("Reason: ${exit.description.orEmpty().lineSequence().firstOrNull().orEmpty()}")
                    appendLine("Time: ${DiagnosticJson.isoTime(exit.timestamp)}")
                    appendLine("PSS: ${exit.pss / 1024} MB")
                    appendLine()
                    append(trace)
                },
                StandardCharsets.UTF_8,
            )
        }
    }

    private fun readLimited(input: InputStream, maxChars: Int): String {
        val buffer = CharArray(8 * 1024)
        val out = StringBuilder()
        input.reader(StandardCharsets.UTF_8).use { reader ->
            while (out.length < maxChars) {
                val read = reader.read(buffer)
                if (read < 0) break
                out.append(buffer, 0, read)
            }
        }
        return out.toString()
    }

    private fun endSummary(end: ProcessEnd?): String? = when (end) {
        ProcessEnd.USER_STOPPED -> "user stopped the app"
        ProcessEnd.CRASH, ProcessEnd.NATIVE_CRASH -> "process crashed"
        ProcessEnd.ANR -> "ANR"
        ProcessEnd.KILLED -> "process was killed"
        ProcessEnd.UNKNOWN -> "process ended without a clean stop"
        ProcessEnd.CLEAN, ProcessEnd.RUNNING, null -> null
    }

    private fun exitReasonLabel(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "native_crash"
        ApplicationExitInfo.REASON_ANR -> "anr"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "low_memory_kill"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "user_requested_stop"
        ApplicationExitInfo.REASON_USER_STOPPED -> "user_stopped"
        ApplicationExitInfo.REASON_SIGNALED -> "signaled"
        ApplicationExitInfo.REASON_EXIT_SELF -> "exit_self"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "initialization_failure"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission_change"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive_resource_usage"
        ApplicationExitInfo.REASON_OTHER, ApplicationExitInfo.REASON_UNKNOWN -> "unknown"
        else -> "reason_$reason"
    }

    private fun endFor(reason: Int): ProcessEnd = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> ProcessEnd.CRASH
        ApplicationExitInfo.REASON_CRASH_NATIVE -> ProcessEnd.NATIVE_CRASH
        ApplicationExitInfo.REASON_ANR -> ProcessEnd.ANR
        ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> ProcessEnd.KILLED
        ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> ProcessEnd.USER_STOPPED
        ApplicationExitInfo.REASON_SIGNALED -> ProcessEnd.KILLED
        else -> ProcessEnd.UNKNOWN
    }

    private data class BuildStamp(val version: String, val code: Long, val installedAtMs: Long)

    private fun currentBuildStamp(): BuildStamp? {
        val info = packageInfo() ?: return null
        return BuildStamp(
            version = info.versionName ?: "unknown",
            code = PackageInfoCompat.getLongVersionCode(info),
            installedAtMs = info.lastUpdateTime,
        )
    }

    private fun exporter(): DiagnosticExporter {
        val packageInfo = packageInfo()
        val memory = ActivityManager.MemoryInfo()
        runCatching { app.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory) }
        val databasesDir = runCatching { app.getDatabasePath("inami.db").parentFile }.getOrNull()
        return DiagnosticExporter(
            ExportEnvironment(
                appVersion = packageInfo?.versionName ?: "unknown",
                versionCode = packageInfo?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 0,
                applicationId = app.packageName,
                buildType = options.buildType.ifEmpty { Build.TYPE },
                gitCommit = options.gitCommit.ifEmpty { null },
                device = Build.DEVICE,
                manufacturer = Build.MANUFACTURER,
                model = Build.MODEL,
                androidRelease = Build.VERSION.RELEASE ?: "unknown",
                sdk = Build.VERSION.SDK_INT,
                abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown",
                totalRamMb = memory.totalMem / (1024 * 1024),
                verbosity = settingsStore.current.verbosity,
                categories = settingsStore.current.categories,
                sampling = SamplingIntervals.forVerbosity(settingsStore.current.verbosity).describe(),
                budgetBytes = settingsStore.current.budgetBytes,
                segmentBytes = DiagnosticStoreDefaults.SEGMENT_BYTES,
                filesDir = app.filesDir,
                databasesDir = databasesDir,
                testers = if (!options.testing) null else TestersEvidence(
                    state = readStates(),
                    earlierSessions = files.sessionIds().filter { it != meta?.id }.map(files::sessionDir),
                ),
            ),
        )
    }

    private fun collectionStats(): CollectionStats {
        val created = store
        return CollectionStats(
            droppedQueue = created?.droppedEvents ?: 0,
            emergencyRecords = created?.emergencyEvents ?: 0,
            repairedSegments = created?.repairedSegments ?: 0,
            trimmedSegments = created?.trimmedSegments ?: 0,
            queueCapacity = created?.capacity ?: DiagnosticStoreDefaults.QUEUE_CAPACITY,
            flushWindowMs = DiagnosticStoreDefaults.FLUSH_WINDOW_MS,
            collectorBytes = created?.storageBytes() ?: lastStorageBytes,
        )
    }

    private fun packageInfo(): PackageInfo? = runCatching {
        @Suppress("DEPRECATION")
        app.packageManager.getPackageInfo(app.packageName, 0)
    }.getOrNull()

    private fun buildSnapshot(): ProfiledSnapshot {
        val current = meta
        val created = store
        val settings = settingsStore.current
        val phase = when {
            current == null -> ProfiledPhase.NOT_STARTED
            current.phase == SessionPhase.STOPPED -> ProfiledPhase.STOPPED
            created != null -> ProfiledPhase.RECORDING
            else -> ProfiledPhase.NOT_STARTED
        }
        return ProfiledSnapshot(
            phase = phase,
            sessionId = current?.id,
            startedWallMs = current?.startedWallMs ?: 0,
            stoppedWallMs = current?.stoppedWallMs ?: 0,
            lastRecordWallMs = current?.lastRecordWallMs ?: 0,
            droppedEvents = created?.droppedEvents ?: 0,
            emergencyEvents = created?.emergencyEvents ?: 0,
            eventCount = (current?.events ?: 0) + (created?.eventCount ?: 0),
            segments = (current?.segments ?: 0) + (created?.segmentCount() ?: 0),
            repairedSegments = created?.repairedSegments ?: 0,
            trimmedSegments = created?.trimmedSegments ?: 0,
            processRestarts = ((current?.processCount ?: 0) - 1).coerceAtLeast(0),
            crashes = current?.crashes ?: 0,
            interruptions = current?.interruptions ?: 0,
            lastInterruptionReason = current?.lastInterruption,
            verbosity = settings.verbosity,
            categories = settings.categories,
            budgetBytes = settings.budgetBytes,
            storageBytes = lastStorageBytes,
            freeDiskBytes = lastFreeDisk,
            export = exportState,
            crashLoopGuard = current?.crashLoopGuard ?: false,
            sampling = SamplingIntervals.forVerbosity(settings.verbosity).describe(),
            previousSessions = previousSessionCount,
            collectorIssue = current?.collectorIssue ?: collectorIssue,
            testing = options.testing,
            bugs = bugs,
        )
    }

    private fun sizeOf(dir: File): Long = runCatching {
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }.getOrDefault(0)

    private companion object {
        const val TAG = "ProfiledDiagnostics"
        const val ROOT = "profiled_diagnostics"
        const val STORAGE_REFRESH_MS = 4_000L
        const val CRASH_LOOP_THRESHOLD = 3
        const val CRASH_FLUSH_MS = 1_200L
        const val MAX_EXIT_RECORDS = 8
        const val MAX_ANR_TRACE_CHARS = 96 * 1024
        const val TESTING_BUDGET_BYTES = 512L * 1024 * 1024
        const val EARLIER_SESSIONS = 2
        const val SCREENS = "screens"
        const val LOGS = "logs"

    }
}

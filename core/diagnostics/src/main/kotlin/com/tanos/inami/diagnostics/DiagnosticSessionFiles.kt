package com.tanos.inami.diagnostics

import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

enum class SessionPhase { ACTIVE, STOPPED }

enum class ProcessEnd { RUNNING, CLEAN, UNKNOWN, CRASH, NATIVE_CRASH, ANR, KILLED, USER_STOPPED }

data class ProcessInstance(
    val id: String,
    val pid: Int,
    val startedWallMs: Long,
    val startedUptimeMs: Long,
    var lastSeenWallMs: Long,
    var endedWallMs: Long = 0,
    var end: ProcessEnd = ProcessEnd.RUNNING,
    val appVersion: String = "",
    val versionCode: Long = 0,
    val installedAtMs: Long = 0,
)

internal fun sessionBuildChanged(session: SessionMeta, appVersion: String, versionCode: Long, installedAtMs: Long): Boolean {
    val last = session.processes.lastOrNull() ?: return false
    if (last.appVersion.isBlank()) return true
    return last.appVersion != appVersion || last.versionCode != versionCode || last.installedAtMs != installedAtMs
}

/**
 * Starts in a row that ended in a crash. Android also starts the app for a job or a widget and ends it without ever
 * drawing a screen; that is normal and must not pause recording.
 */
internal fun SessionMeta.failedStarts(): Int = when (processes.lastOrNull()?.end) {
    ProcessEnd.CRASH, ProcessEnd.NATIVE_CRASH, ProcessEnd.ANR -> startupFailures + 1
    else -> 0
}

data class SessionMeta(
    val id: String,
    var phase: SessionPhase,
    val startedWallMs: Long,
    val startedUptimeMs: Long,
    var stoppedWallMs: Long,
    var lastRecordWallMs: Long,
    var processCount: Int,
    var crashes: Int,
    var interruptions: Int,
    var lastInterruption: String?,
    var startupFailures: Int,
    var crashLoopGuard: Boolean,
    var nextSeq: Long,
    var events: Long = 0,
    var segments: Int = 0,
    var collectorIssue: String? = null,
    val processes: MutableList<ProcessInstance> = mutableListOf(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("version", 1)
        put("id", id)
        put("phase", phase.name)
        put("startedWallMs", startedWallMs)
        put("startedUptimeMs", startedUptimeMs)
        put("stoppedWallMs", stoppedWallMs)
        put("lastRecordWallMs", lastRecordWallMs)
        put("processCount", processCount)
        put("crashes", crashes)
        put("interruptions", interruptions)
        put("lastInterruption", lastInterruption ?: JSONObject.NULL)
        put("startupFailures", startupFailures)
        put("crashLoopGuard", crashLoopGuard)
        put("nextSeq", nextSeq)
        put("events", events)
        put("segments", segments)
        put("collectorIssue", collectorIssue ?: JSONObject.NULL)
        put(
            "processes",
            org.json.JSONArray().apply {
                processes.forEach { process ->
                    put(
                        JSONObject().apply {
                            put("id", process.id)
                            put("pid", process.pid)
                            put("startedWallMs", process.startedWallMs)
                            put("startedUptimeMs", process.startedUptimeMs)
                            put("lastSeenWallMs", process.lastSeenWallMs)
                            put("endedWallMs", process.endedWallMs)
                            put("end", process.end.name)
                            put("appVersion", process.appVersion)
                            put("versionCode", process.versionCode)
                            put("installedAtMs", process.installedAtMs)
                        },
                    )
                }
            },
        )
    }

    companion object {
        fun new(nowWall: Long, nowUptime: Long): SessionMeta = SessionMeta(
            id = UUID.randomUUID().toString(),
            phase = SessionPhase.ACTIVE,
            startedWallMs = nowWall,
            startedUptimeMs = nowUptime,
            stoppedWallMs = 0,
            lastRecordWallMs = nowWall,
            processCount = 0,
            crashes = 0,
            interruptions = 0,
            lastInterruption = null,
            startupFailures = 0,
            crashLoopGuard = false,
            nextSeq = 1,
        )

        fun parse(text: String): SessionMeta? = runCatching {
            val json = JSONObject(text)
            val processes = mutableListOf<ProcessInstance>()
            val array = json.optJSONArray("processes")
            if (array != null) {
                for (index in 0 until array.length()) {
                    val item = array.getJSONObject(index)
                    processes += ProcessInstance(
                        id = item.getString("id"),
                        pid = item.optInt("pid"),
                        startedWallMs = item.optLong("startedWallMs"),
                        startedUptimeMs = item.optLong("startedUptimeMs"),
                        lastSeenWallMs = item.optLong("lastSeenWallMs"),
                        endedWallMs = item.optLong("endedWallMs"),
                        end = runCatching { ProcessEnd.valueOf(item.optString("end")) }.getOrDefault(ProcessEnd.UNKNOWN),
                        appVersion = item.optString("appVersion"),
                        versionCode = item.optLong("versionCode"),
                        installedAtMs = item.optLong("installedAtMs"),
                    )
                }
            }
            SessionMeta(
                id = json.getString("id"),
                phase = runCatching { SessionPhase.valueOf(json.getString("phase")) }.getOrDefault(SessionPhase.STOPPED),
                startedWallMs = json.getLong("startedWallMs"),
                startedUptimeMs = json.optLong("startedUptimeMs"),
                stoppedWallMs = json.optLong("stoppedWallMs"),
                lastRecordWallMs = json.optLong("lastRecordWallMs"),
                processCount = json.optInt("processCount"),
                crashes = json.optInt("crashes"),
                interruptions = json.optInt("interruptions"),
                lastInterruption = json.optString("lastInterruption").takeIf { it.isNotBlank() && it != "null" },
                startupFailures = json.optInt("startupFailures"),
                crashLoopGuard = json.optBoolean("crashLoopGuard"),
                nextSeq = json.optLong("nextSeq", 1),
                events = json.optLong("events", 0),
                segments = json.optInt("segments", 0),
                collectorIssue = json.optString("collectorIssue").takeIf { it.isNotBlank() && it != "null" },
                processes = processes,
            )
        }.getOrNull()
    }
}

class DiagnosticSessionFiles(root: File) {
    val root: File = File(root, "sessions").apply { mkdirs() }

    fun sessionDir(sessionId: String): File = File(root, sessionId).apply { mkdirs() }

    fun readMeta(sessionId: String): SessionMeta? = runCatching {
        metaFile(sessionId).takeIf(File::exists)?.readText(StandardCharsets.UTF_8)?.let(SessionMeta::parse)
    }.getOrNull()

    fun writeMeta(sessionId: String, meta: SessionMeta) {
        val target = metaFile(sessionId)
        val temp = File(target.parentFile, "session.json.tmp")
        temp.writeText(meta.toJson().toString(), StandardCharsets.UTF_8)
        if (!temp.renameTo(target)) {
            target.writeText(meta.toJson().toString(), StandardCharsets.UTF_8)
            temp.delete()
        }
    }

    fun sessions(): List<File> = root.listFiles().orEmpty().filter { it.isDirectory }.sortedBy { it.name }

    fun latestSessionId(): String? = sessionIds().lastOrNull()

    fun sessionIds(): List<String> = sessions()
        .filter { File(it, META).exists() }
        .map { it.name }
        .sortedBy { readMeta(it)?.startedWallMs ?: 0 }

    fun metaFile(sessionId: String): File = File(sessionDir(sessionId), META)

    companion object {
        const val META = "session.json"
    }
}

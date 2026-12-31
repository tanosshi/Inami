package com.tanos.inami.diagnostics

import org.json.JSONObject
import java.io.File

enum class BugKind(val label: String) {
    LOOKS("Looks wrong"),
    PLAYBACK("Playback"),
    ONLINE("Online song"),
    SLOW("Slow or stuck"),
    OTHER("Other"),
}

/** How far back the evidence for a bug reaches. */
enum class BugTime(val label: String, val beforeMs: Long) {
    NOW("Just now", 3 * 60_000L),
    RECENT("Last 15 min", 16 * 60_000L),
    EARLIER("Last 3 hours", 181 * 60_000L),
}

/** A moment the person said something was wrong. [id] is the wall clock when the button was tapped. */
data class BugMark(
    val id: Long,
    val kind: BugKind,
    val time: BugTime,
    val note: String,
    val screen: String,
    val build: String,
)

/** The marked bugs of one session: `bugs/<id>/` with the note, the picture, the screen as text and the app's state. */
internal class BugMarks(private val directory: File) {
    fun folder(id: Long): File = File(directory, id.toString())

    fun save(mark: BugMark) {
        val target = folder(mark.id).apply { mkdirs() }
        val json = JSONObject()
            .put("id", mark.id)
            .put("kind", mark.kind.name)
            .put("time", mark.time.name)
            .put("note", mark.note)
            .put("screen", mark.screen)
            .put("build", mark.build)
        File(target, NOTE).writeText(json.toString(2))
    }

    fun delete(id: Long) {
        folder(id).deleteRecursively()
    }

    /** Oldest first. A folder without a note is a bug nobody finished marking. */
    fun all(): List<BugMark> = directory.listFiles().orEmpty().mapNotNull { read(File(it, NOTE)) }.sortedBy { it.id }

    private fun read(file: File): BugMark? = runCatching {
        val json = JSONObject(file.readText())
        BugMark(
            id = json.getLong("id"),
            kind = BugKind.valueOf(json.getString("kind")),
            time = BugTime.valueOf(json.getString("time")),
            note = json.optString("note"),
            screen = json.optString("screen"),
            build = json.optString("build"),
        )
    }.getOrNull()

    companion object {
        const val DIRECTORY = "bugs"
        const val NOTE = "note.json"
        const val PICTURE = "screen.webp"
        const val OUTLINE = "screen.txt"
        const val STATE = "state.txt"
    }
}

package com.tanos.inami.diagnostics

import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The story of a session in plain lines: what was tapped, shown, played and fetched, and what failed. */
internal object Timeline {
    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).withZone(ZoneOffset.UTC)

    /** The same shape as the time in the app log, so the two can be read side by side. */
    fun stamp(wallMs: Long): String = stamp.format(Instant.ofEpochMilli(wallMs))

    fun tells(event: DiagnosticEvent): Boolean = when (event.name) {
        in STORY -> true
        "http" -> "error" in event.fields || (event.long("code") ?: 0) >= 400
        "work" -> true
        else -> event.name.startsWith("playback_") || event.name.startsWith("player_") || event.name.startsWith("stream_") ||
            event.name.startsWith("audio_") || event.severity.rank >= Severity.ERROR.rank
    }

    /** What belongs in the list of things that went wrong, whether or not someone marked a bug. */
    fun isProblem(event: DiagnosticEvent): Boolean = event.name in PROBLEMS

    fun line(event: DiagnosticEvent): String = buildString {
        append(stamp(event.wallTimeMs)).append("  ").append(event.name.padEnd(NAME_WIDTH))
        for ((key, value) in event.fields) {
            if (key == "fg" || value.isEmpty()) continue
            append(' ').append(key).append('=')
            if (value.any(Char::isWhitespace)) append('"').append(value).append('"') else append(value)
        }
    }

    private const val NAME_WIDTH = 18
    private val STORY = setOf(
        "touch", "key", "screen", "window", "message", "screenshot", "bug", "lifecycle", "config", "stall", "suspected_anr",
        "crash", "previous_exit", "process_start", "session", "settings_change", "connection", "low_memory", "image_error", "media_load_error",
    )
    val PROBLEMS = setOf(
        "player_error", "audio_sink_error", "audio_codec_error", "stream_failed", "crash", "suspected_anr", "low_memory",
    )
}

/** Turns every marked bug into one folder that explains it by itself. */
internal object BugArchive {
    /** [evidence] holds `segments`, `logs` and `bugs`; [pictures] is where the screenshots are. */
    fun write(evidence: File, pictures: File, events: (File) -> Sequence<DiagnosticEvent>, target: File): List<BugMark> {
        val marks = BugMarks(File(evidence, BugMarks.DIRECTORY))
        val bugs = marks.all().map { Folder(it, File(target, folderName(it)).apply { mkdirs() }) }
        if (bugs.isEmpty()) return emptyList()
        try {
            events(evidence).forEach { event ->
                if (Timeline.tells(event)) bugs.forEach { bug -> if (event.wallTimeMs in bug.span) bug.story.appendLine(Timeline.line(event)) }
            }
            logFiles(File(evidence, "logs")).forEach { file ->
                readLog(file) { lines -> lines.forEach { line -> bugs.forEach { it.takeLogLine(line) } } }
            }
        } finally {
            bugs.forEach(Folder::close)
        }
        bugs.forEach { bug ->
            marks.folder(bug.mark.id).listFiles().orEmpty().filter { it.name != BugMarks.NOTE }
                .forEach { it.copyTo(File(bug.directory, it.name), overwrite = true) }
            pictures.listFiles().orEmpty().filter { pictureTime(it) in bug.span }.sortedBy { it.name }.takeLast(MAX_PICTURES)
                .forEach { it.copyTo(File(bug.directory, "pictures/${it.name}"), overwrite = true) }
            File(bug.directory, "bug.md").writeText(describe(bug.mark))
        }
        return bugs.map { it.mark }
    }

    fun folderName(mark: BugMark): String =
        Timeline.stamp(mark.id).take(19).replace(' ', '_').replace(":", "-") + "-" + mark.kind.name.lowercase(Locale.US)

    fun pictureTime(file: File): Long = file.name.substringBefore('-').toLongOrNull() ?: 0L

    private fun describe(mark: BugMark): String = buildString {
        appendLine("# ${mark.kind.label}")
        appendLine()
        appendLine(mark.note.ifBlank { "No note was written." })
        appendLine()
        appendLine("- Marked: ${Timeline.stamp(mark.id)} UTC, on screen `${mark.screen}`")
        appendLine("- It happened: ${mark.time.label.lowercase(Locale.US)}")
        appendLine("- Build: ${mark.build}")
        appendLine()
        appendLine("In this folder: `screen.webp` and `screen.txt` show the app when it was marked, `state.txt` the player, queue and settings,")
        appendLine("`timeline.txt` what was tapped, shown, played and fetched before it, `log.txt` the full app log, `pictures/` what was on screen.")
    }

    private class Folder(val mark: BugMark, val directory: File) {
        val span = mark.id - mark.time.beforeMs..mark.id + AFTER_MS
        val story = File(directory, "timeline.txt").bufferedWriter()
        private val log = File(directory, "log.txt").bufferedWriter()
        private val from = Timeline.stamp(span.first)
        private val to = Timeline.stamp(span.last)

        fun takeLogLine(line: String) {
            val at = stampOf(line)
            if (at.isNotEmpty() && at >= from && at <= to) {
                log.write(line)
                log.newLine()
            }
        }

        fun close() {
            story.close()
            log.close()
        }
    }

    private const val AFTER_MS = 60_000L
    private const val MAX_PICTURES = 80
}

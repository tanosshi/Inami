package com.tanos.inami.feature.shell.settings

import java.util.Calendar

/** One line of `logcat -v time`: "12-30 14:02:11.482 W/AudioTrack( 812): message". */
internal data class LogLine(val time: String, val tag: String, val level: Char?, val message: String, val epochMs: Long?) {
    val isProblem: Boolean get() = level == 'E' || level == 'W' || level == 'F'

    fun mentions(words: String): Boolean =
        words.isBlank() || message.contains(words, ignoreCase = true) || tag.contains(words, ignoreCase = true)
}

private val LinePattern = Regex("""^(\d{2})-(\d{2}) (\d{2}):(\d{2}):(\d{2})\.(\d{3}) ([VDIWEF])/(.*?)(?:\(\s*\d+\))?: ?(.*)$""")

/** Lines in another shape, such as logcat's section marks, stay readable as a bare message. */
internal fun parseLogLine(line: String, calendar: Calendar = Calendar.getInstance()): LogLine {
    val parts = LinePattern.matchEntire(line)?.groupValues ?: return LogLine("", "", null, line, null)
    val now = System.currentTimeMillis()
    calendar.timeInMillis = now
    calendar.set(calendar.get(Calendar.YEAR), parts[1].toInt() - 1, parts[2].toInt(), parts[3].toInt(), parts[4].toInt(), parts[5].toInt())
    calendar.set(Calendar.MILLISECOND, parts[6].toInt())
    // The log has no year: a December line read in January belongs to the year before.
    if (calendar.timeInMillis > now + DAY_MS) calendar.add(Calendar.YEAR, -1)
    return LogLine(
        time = "${parts[3]}:${parts[4]}:${parts[5]}",
        tag = parts[8].trim(),
        level = parts[7].single(),
        message = parts[9],
        epochMs = calendar.timeInMillis,
    )
}

internal data class LogMatches(val all: List<LogLine>, val problems: List<LogLine>)

internal fun List<LogLine>.matching(words: String, sinceEpochMs: Long?): LogMatches {
    val needle = words.trim()
    val all = filter { it.mentions(needle) && (sinceEpochMs == null || it.epochMs == null || it.epochMs >= sinceEpochMs) }
    return LogMatches(all, all.filter(LogLine::isProblem))
}

private const val DAY_MS = 86_400_000L

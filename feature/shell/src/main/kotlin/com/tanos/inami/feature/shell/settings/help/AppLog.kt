package com.tanos.inami.feature.shell.settings.help

import android.os.Process
import com.tanos.inami.common.diagnostics.CrashReport
import com.tanos.inami.common.ProviderDiagnostics
import com.tanos.inami.common.InamiConstants
import java.net.URLEncoder

/** What this run of the app wrote to Android's log. Blocking; call off the main thread. */
internal fun readAppLog(): List<String> =
    ProcessBuilder("logcat", "-d", "-v", "time", "--pid=${Process.myPid()}")
        .redirectErrorStream(true)
        .start()
        .inputStream.bufferedReader()
        .useLines { lines -> lines.filterNot { line -> NoisePatterns.any(line::contains) }.toList() }

private val NoisePatterns = listOf("setRequestedFrameRate")

/** Everything a report can hold, already without sign-ins, account names, full links and e-mail addresses. */
internal data class ReportParts(
    val device: String,
    val crashes: List<CrashReport>,
    val log: List<String>,
)

internal fun String.withoutPrivateBits(): String =
    ProviderDiagnostics.redact(this).replace(EMail, "<e-mail>").replace(AccountName, "$1<name>")

private val AccountName = Regex("""(?i)\b(user(?:_?name)?\s*[:=]\s*)[^,\s;)]+""")
private val EMail = Regex("""[\w.+-]+@[\w-]+(\.[\w-]+)+""")

/**
 * The report as text. With a [limit] the newest crash and the end of the log win, because that is where a problem
 * usually shows.
 */
internal fun reportText(
    description: String,
    parts: ReportParts,
    withCrashes: Boolean,
    withLog: Boolean,
    limit: Int = Int.MAX_VALUE,
): String = buildString {
    append(parts.device).append('\n')
    if (description.isNotBlank()) append('\n').append(description.trim()).append('\n')
    if (withCrashes) {
        for (crash in parts.crashes) {
            val block = "\n--- ${crash.kind.label}: ${crash.summary} ---\n${crash.text}\n"
            val room = minOf(limit - length, if (limit == Int.MAX_VALUE) Int.MAX_VALUE else limit / 2)
            if (room < MIN_BLOCK) break
            append(block.take(room))
        }
    }
    if (withLog && parts.log.isNotEmpty()) {
        val header = "\n--- App log ---\n"
        var room = limit - length - header.length
        val kept = parts.log.asReversed().takeWhile { line ->
            room -= line.length + 1
            room >= 0
        }
        if (kept.isNotEmpty()) {
            append(header)
            kept.asReversed().forEach { append(it).append('\n') }
        }
    }
}.trimEnd().take(limit)

private const val MIN_BLOCK = 200

/** GitHub's "new issue" page with the description filled in. Its address has a length limit, so the report itself is pasted. */
internal fun issueUrl(description: String, device: String): String {
    val title = description.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(TITLE_LENGTH).orEmpty()
    var text = description.trim()
    while (true) {
        val body = "$text\n\n$device\n\nReport (Inami copied it, paste it here):\n\n"
        val url = "${InamiConstants.REPOSITORY_URL}/issues/new?title=${title.encoded()}&body=${body.encoded()}"
        if (url.length <= URL_LIMIT || text.isEmpty()) return url
        text = text.take(text.length * 3 / 4)
    }
}

private fun String.encoded(): String = URLEncoder.encode(this, "UTF-8").replace("+", "%20")

private const val TITLE_LENGTH = 80
private const val URL_LIMIT = 6_000

package com.tanos.inami.diagnostics

import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

internal object AdaptiveEvidence {
    private const val STATE_FILE = "adaptive_state.json"
    private const val SETTINGS_FILE = "inami_settings.preferences_pb"

    fun collect(staging: File, filesDir: File?, databasesDir: File?, withSettings: Boolean = true) {
        if (filesDir == null) return
        val adaptiveDir = File(staging, "adaptive").apply { mkdirs() }
        val stateFile = File(filesDir, STATE_FILE).takeIf { it.isFile }
            ?: File(filesDir, "$STATE_FILE.bak").takeIf { it.isFile }
        val raw = stateFile?.let { runCatching { it.readText(StandardCharsets.UTF_8) }.getOrNull() }
        if (!raw.isNullOrBlank()) {
            val parsed = runCatching { JSONObject(raw) }.getOrNull()
            if (parsed != null) {
                File(adaptiveDir, STATE_FILE).writeText(raw, StandardCharsets.UTF_8)
                runCatching { summary(parsed) }.getOrNull()?.let {
                    File(adaptiveDir, "adaptive_summary.md").writeText(it, StandardCharsets.UTF_8)
                }
            } else {
                File(adaptiveDir, "$STATE_FILE.raw.txt").writeText(raw, StandardCharsets.UTF_8)
            }
        } else {
            File(adaptiveDir, "adaptive_summary.md").writeText(
                "# Adaptive Inami\n\nNo $STATE_FILE was found in the app files directory.\n",
                StandardCharsets.UTF_8,
            )
        }
        copyDatabase(staging, databasesDir)
        if (!withSettings) return
        val settings = File(filesDir, "datastore/$SETTINGS_FILE")
        if (settings.isFile) runCatching { copyFile(settings, File(adaptiveDir, SETTINGS_FILE)) }
    }

    private fun copyDatabase(staging: File, databasesDir: File?) {
        if (databasesDir == null) return
        val target = File(staging, "database").apply { mkdirs() }
        listOf("inami.db", "inami.db-wal", "inami.db-shm").forEach { name ->
            val source = File(databasesDir, name)
            if (source.isFile) runCatching { copyFile(source, File(target, name)) }
        }
    }

    private fun copyFile(source: File, target: File) {
        target.parentFile?.mkdirs()
        source.inputStream().use { input ->
            target.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
        }
    }

    private fun summary(root: JSONObject): String = buildString {
        appendLine("# Adaptive Inami (\"Adapt Inami to me\") state")
        appendLine()
        appendLine("Exported: ${DiagnosticJson.isoTime(System.currentTimeMillis())}")
        appendLine()
        appendLine("## Flags")
        appendLine()
        appendLine("- enabled: ${root.optBoolean("enabled", true)}")
        appendLine("- healthVersion: ${root.optInt("healthVersion", 0)}")
        appendLine("- evaluatedAt: ${time(root.optLong("evaluatedAtMs", 0L))}")
        appendLine("- seenUpTo: ${time(root.optLong("seenUpToMs", 0L))}")
        appendLine()

        val changes = root.optJSONArray("changes")
        appendLine("## Changes (${changes?.length() ?: 0})")
        appendLine()
        if (changes == null || changes.length() == 0) {
            appendLine("No changes recorded.")
        } else {
            for (i in 0 until changes.length()) {
                val change = changes.optJSONObject(i) ?: continue
                val reverted = if (change.optBoolean("reverted", false)) " · REVERTED" else ""
                appendLine("- ${time(change.optLong("atMs", 0L))} · ${change.optString("kind")} · ${change.optString("title")}$reverted")
                appendLine("  - subject: ${change.optString("subject")}")
                appendLine("  - id: ${change.optString("id")}")
                appendLine("  - detail: ${change.optString("detail")}")
            }
        }
        appendLine()

        val tuning = root.optJSONObject("tuning")
        appendLine("## Tuning")
        appendLine()
        if (tuning == null) {
            appendLine("No tuning recorded.")
        } else {
            appendLine(
                "- earlyStreamPreload: ${tuning.optBoolean("earlyStreamPreload", false)} " +
                    "(since ${time(tuning.optLong("earlyStreamPreloadSinceMs", 0L))})",
            )
            appendLine(
                "- warmStreamCache: ${tuning.optBoolean("warmStreamCache", false)} " +
                    "(since ${time(tuning.optLong("warmStreamCacheSinceMs", 0L))})",
            )
        }
        appendLine()

        val sources = root.optJSONObject("sources")
        appendLine("## Source health (${sources?.length() ?: 0})")
        appendLine()
        if (sources == null || sources.length() == 0) {
            appendLine("No source outcomes recorded.")
        } else {
            val keys = sources.keys().asSequence().sorted().toList()
            appendLine("| Source | Status | Recent (U/E/F) | Attempts | Useful | Empty | Pinned | Since |")
            appendLine("|---|---|---|---|---|---|---|---|")
            for (key in keys) {
                val health = sources.optJSONObject(key) ?: continue
                val recent = health.optString("recent")
                appendLine(
                    "| $key | ${health.optString("status", "HEALTHY")} | " +
                        "${recent.count { it == 'U' }}/${recent.count { it == 'E' }}/${recent.count { it == 'F' }} | " +
                        "${health.optInt("attemptsSinceStatus", 0)} | ${health.optInt("usefulSinceStatus", 0)} | " +
                        "${health.optInt("emptySinceStatus", 0)} | ${health.optBoolean("pinned", false)} | " +
                        "${time(health.optLong("statusSinceMs", 0L))} |",
                )
            }
            appendLine()
            appendLine("Raw outcome strings (newest last):")
            for (key in keys) {
                val recent = sources.optJSONObject(key)?.optString("recent").orEmpty()
                appendLine("- `$key`: `${recent.ifEmpty { "(empty)" }}`")
            }
        }
        appendLine()

        val suggestions = root.optJSONArray("suggestions")
        appendLine("## Suggestions (${suggestions?.length() ?: 0})")
        appendLine()
        if (suggestions == null || suggestions.length() == 0) {
            appendLine("No suggestions offered.")
        } else {
            for (i in 0 until suggestions.length()) {
                val suggestion = suggestions.optJSONObject(i) ?: continue
                appendLine("- ${suggestion.optString("kind")} · ${suggestion.optString("title")} (value ${suggestion.optInt("value", 0)})")
                appendLine("  - action: ${suggestion.optString("actionLabel")}")
                appendLine("  - detail: ${suggestion.optString("detail")}")
            }
        }
        appendLine()

        val declined = root.optJSONObject("declinedUntil")
        appendLine("## Declined until (${declined?.length() ?: 0})")
        appendLine()
        if (declined == null || declined.length() == 0) {
            appendLine("Nothing declined.")
        } else {
            val keys = declined.keys().asSequence().sorted().toList()
            for (key in keys) appendLine("- $key → ${time(declined.optLong(key, 0L))}")
        }
        appendLine()

        val habits = root.optJSONArray("habits")
        appendLine("## Weekly habits (${habits?.length() ?: 0})")
        appendLine()
        if (habits == null || habits.length() == 0) {
            appendLine("No weekly habits found.")
        } else {
            for (i in 0 until habits.length()) {
                val habit = habits.optJSONObject(i) ?: continue
                appendLine(
                    "- ${habit.optString("name")} (playlist ${habit.optLong("playlistId", 0L)}) · " +
                        "weekday ${habit.optInt("weekday", 0)} · ${habit.optString("part")} · " +
                        "${habit.optInt("hits", 0)}/${habit.optInt("chances", 0)} · other ${habit.optInt("otherPercent", 0)}%",
                )
            }
        }
        appendLine()

        val snoozed = root.optJSONObject("habitSnoozedOn")
        appendLine("## Habit snoozed on (${snoozed?.length() ?: 0})")
        appendLine()
        if (snoozed == null || snoozed.length() == 0) {
            appendLine("No snoozed habits.")
        } else {
            val keys = snoozed.keys().asSequence().sorted().toList()
            for (key in keys) appendLine("- $key → epoch day ${snoozed.optLong(key, 0L)}")
        }
        appendLine()

        val rough = root.optJSONArray("roughHours")
        appendLine("## Rough hours")
        appendLine()
        if (rough == null || rough.length() == 0) {
            appendLine("No rough hours recorded.")
        } else {
            val hours = (0 until rough.length()).mapNotNull { rough.optInt(it, -1).takeIf { hour -> hour in 0..23 } }
            appendLine("- hours: ${hours.joinToString(", ")}")
        }
        appendLine()

        val shortcuts = root.optJSONArray("shortcuts")
        appendLine("## Shortcuts")
        appendLine()
        if (shortcuts == null || shortcuts.length() == 0) {
            appendLine("No shortcuts recorded.")
        } else {
            for (i in 0 until shortcuts.length()) appendLine("- ${shortcuts.optString(i)}")
        }
        appendLine()

        val warm = root.optJSONObject("lastCacheWarm")
        appendLine("## Last cache warm")
        appendLine()
        if (warm == null) {
            appendLine("No cache warm run yet.")
        } else {
            appendLine("- at: ${time(warm.optLong("atMs", 0L))} · songs: ${warm.optInt("songs", 0)} · bytes: ${warm.optLong("bytes", 0L)}")
        }
    }

    private fun time(ms: Long): String = if (ms > 0L) DiagnosticJson.isoTime(ms) else "—"
}

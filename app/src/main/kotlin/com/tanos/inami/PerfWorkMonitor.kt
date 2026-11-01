package com.tanos.inami

import android.content.Context
import android.os.SystemClock
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.UUID

/** Logs a `work` line for every WorkManager state change, with run time once a job leaves RUNNING. Perf builds only. */
internal object PerfWorkMonitor {
    private class Seen(val state: WorkInfo.State, val runningSinceMs: Long)

    fun attach(context: Context, scope: CoroutineScope) {
        if (!PerfDiagnostics.enabled) return
        val query = WorkQuery.fromStates(WorkInfo.State.values().toList())
        scope.launch {
            val seen = HashMap<UUID, Seen>()
            var first = true
            WorkManager.getInstance(context).getWorkInfosFlow(query).distinctUntilChanged().collect { infos ->
                val now = SystemClock.elapsedRealtime()
                for (info in infos) {
                    val previous = seen[info.id]
                    if (previous?.state == info.state) continue
                    val runningSince = when {
                        info.state == WorkInfo.State.RUNNING -> now
                        else -> previous?.runningSinceMs ?: 0L
                    }
                    seen[info.id] = Seen(info.state, runningSince)
                    if (first) continue
                    PerfDiagnostics.event("work") {
                        val ran = if (info.state.isFinished && runningSince > 0L) " ranMs=${now - runningSince}" else ""
                        "worker=${PerfDiagnostics.quote(workerName(info))} state=${info.state} " +
                            "from=${previous?.state ?: "NEW"} attempt=${info.runAttemptCount}$ran " +
                            "screen=${PerfDiagnostics.quote(PerfDiagnostics.currentScreen)}"
                    }
                }
                if (seen.size > MAX_TRACKED) seen.entries.removeAll { it.value.state.isFinished }
                first = false
            }
        }
    }

    private fun workerName(info: WorkInfo): String =
        info.tags.firstOrNull { '.' in it }?.substringAfterLast('.') ?: info.tags.firstOrNull() ?: info.id.toString()

    private const val MAX_TRACKED = 500
}

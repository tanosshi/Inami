package com.tanos.inami.feature.shell.settings.help

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.diagnostics.CrashReport
import com.tanos.inami.common.diagnostics.CrashReports
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** The open report. [parts] is null while Inami still collects them. */
internal data class ReportState(
    val parts: ReportParts? = null,
    val withCrashes: Boolean = true,
    val withLog: Boolean = true,
    /** The report as it goes out, one entry per line. */
    val preview: List<String> = emptyList(),
    val busy: Boolean = false,
    val problem: String? = null,
)

@HiltViewModel
internal class ReportProblemViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val saved: SavedStateHandle,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {
    /** Null while the report is closed. */
    private val _report = MutableStateFlow<ReportState?>(null)
    val report: StateFlow<ReportState?> = _report.asStateFlow()

    val description: StateFlow<String> = saved.getStateFlow(DESCRIPTION, "")

    private val _latestCrash = MutableStateFlow<CrashReport?>(null)
    val latestCrash: StateFlow<CrashReport?> = _latestCrash.asStateFlow()

    private var collecting: Job? = null

    init {
        if (saved.get<Boolean>(OPEN) == true) open()
    }

    fun refreshCrashes() {
        viewModelScope.launch {
            _latestCrash.value = withContext(ioDispatcher) { CrashReports.list(context).firstOrNull() }
        }
    }

    fun open() {
        if (_report.value != null) return
        saved[OPEN] = true
        _report.value = ReportState()
        collecting = viewModelScope.launch {
            val parts = withContext(ioDispatcher) {
                ReportParts(
                    device = CrashReports.deviceInfo(context),
                    crashes = CrashReports.list(context).take(CRASHES).map {
                        it.copy(summary = it.summary.withoutPrivateBits(), text = it.text.withoutPrivateBits())
                    },
                    log = runCatching { readAppLog().takeLast(LOG_LINES).map(String::withoutPrivateBits) }.getOrDefault(emptyList()),
                )
            }
            change { it.copy(parts = parts, withCrashes = parts.crashes.isNotEmpty(), withLog = parts.log.isNotEmpty()) }
        }
    }

    fun close() {
        collecting?.cancel()
        saved[OPEN] = false
        _report.value = null
    }

    fun describe(text: String) {
        saved[DESCRIPTION] = text.take(DESCRIPTION_LENGTH)
    }

    fun includeCrashes(include: Boolean) = change { it.copy(withCrashes = include) }

    fun includeLog(include: Boolean) = change { it.copy(withLog = include) }

    /** Copies the report and opens a new issue; it is posted only when the person does so on GitHub. */
    fun openGitHub() {
        val state = _report.value ?: return
        val parts = state.parts ?: return
        viewModelScope.launch {
            val text = withContext(ioDispatcher) {
                reportText(description.value, parts, state.withCrashes, state.withLog, limit = CLIPBOARD_LENGTH)
            }
            val opened = try {
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Inami report", "```\n$text\n```"))
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, issueUrl(description.value, parts.device).toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
            change { it.copy(problem = if (opened) null else "No browser is installed. Share the report as a file instead.") }
        }
    }

    fun share() {
        val state = _report.value ?: return
        val parts = state.parts ?: return
        if (state.busy) return
        change { it.copy(busy = true, problem = null) }
        viewModelScope.launch {
            val problem = try {
                val uri = withContext(ioDispatcher) {
                    val folder = File(context.cacheDir, FOLDER).apply { mkdirs() }
                    folder.listFiles()?.forEach(File::delete)
                    val file = File(folder, "inami-report.txt")
                    file.writeText(reportText(description.value, parts, state.withCrashes, state.withLog))
                    FileProvider.getUriForFile(context, "${context.packageName}.shell.files", file)
                }
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Inami report")
                    clipData = ClipData.newRawUri("Inami report", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "Share the report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                "The report couldn't be written. Free some space and try again."
            }
            change { it.copy(busy = false, problem = problem) }
        }
    }

    private fun change(transform: (ReportState) -> ReportState) = _report.update { state ->
        state?.let(transform)?.let { next ->
            val parts = next.parts
            val same = parts == state.parts && next.withCrashes == state.withCrashes && next.withLog == state.withLog
            if (parts == null || same) next else next.copy(preview = reportText("", parts, next.withCrashes, next.withLog).lines())
        }
    }

    private companion object {
        const val OPEN = "report_open"
        const val DESCRIPTION = "report_description"
        const val DESCRIPTION_LENGTH = 2_000
        const val FOLDER = "reports"
        const val CRASHES = 3
        const val LOG_LINES = 4_000

        /** GitHub refuses issue texts over 65,536 characters. */
        const val CLIPBOARD_LENGTH = 60_000
    }
}

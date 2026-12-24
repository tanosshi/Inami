package com.tanos.inami.feature.shell.settings

import android.net.Uri
import com.tanos.inami.common.userMessage

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.diagnostics.CrashReport
import com.tanos.inami.common.diagnostics.CrashReports
import com.tanos.inami.feature.shell.settings.help.readAppLog
import com.tanos.inami.feature.shell.settings.help.withoutPrivateBits
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** How saving the log to a file went. */
sealed interface LogSave {
    data class Done(val lines: Int) : LogSave
    data object Failed : LogSave
}

@HiltViewModel
class LogViewerViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ViewModel() {

    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _crashReports = MutableStateFlow<List<CrashReport>>(emptyList())
    val crashReports: StateFlow<List<CrashReport>> = _crashReports.asStateFlow()

    private val _saved = MutableStateFlow<LogSave?>(null)
    val saved: StateFlow<LogSave?> = _saved.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            withContext(Dispatchers.IO) {
                _crashReports.value = CrashReports.list(context)
                _lines.value = runCatching(::readAppLog).getOrElse { listOf(it.userMessage ?: "Could not read device logs.") }
            }
            _loading.value = false
        }
    }

    fun deleteCrashReport(id: String) {
        _crashReports.update { reports -> reports.filterNot { it.id == id } }
        viewModelScope.launch(Dispatchers.IO) { CrashReports.delete(context, id) }
    }

    fun clearCrashReports() {
        _crashReports.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) { CrashReports.clear(context) }
    }

    fun clear() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { Runtime.getRuntime().exec(arrayOf("logcat", "-c")).waitFor() }
            }
            refresh()
        }
    }

    /** Sign-ins, keys and links are taken out, because a saved log usually ends up with someone else. */
    fun save(target: Uri) {
        val lines = _lines.value
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = checkNotNull(context.contentResolver.openOutputStream(target, "wt"))
                    stream.bufferedWriter().use { out -> lines.forEach { out.appendLine(it.withoutPrivateBits()) } }
                }.isSuccess
            }
            _saved.value = if (saved) LogSave.Done(lines.size) else LogSave.Failed
        }
    }
}

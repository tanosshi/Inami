package com.tanos.inami.feature.shell.settings

import com.tanos.inami.common.userMessage

import android.content.Context
import android.os.Process
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.diagnostics.CrashReport
import com.tanos.inami.common.diagnostics.CrashReports
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import javax.inject.Inject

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

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            withContext(Dispatchers.IO) {
                _crashReports.value = CrashReports.list(context)
                _lines.value = readLogcat()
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

    private fun readLogcat(): List<String> = runCatching {
        val process = Runtime.getRuntime().exec(
            arrayOf("logcat", "-d", "-v", "time", "--pid=" + Process.myPid()),
        )
        BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
            reader.readLines().filterNot { line -> NOISE_PATTERNS.any { line.contains(it) } }
        }
    }.getOrElse { error ->
        listOf(error.userMessage ?: "Could not read device logs.")
    }

    private companion object {
        val NOISE_PATTERNS = listOf("setRequestedFrameRate")
    }
}

package com.tanos.inami.feature.shell.settings

import com.tanos.inami.common.userMessage

import android.os.Process
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import javax.inject.Inject

@HiltViewModel
class LogViewerViewModel @Inject constructor() : ViewModel() {

    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            _lines.value = withContext(Dispatchers.IO) { readLogcat() }
            _loading.value = false
        }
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

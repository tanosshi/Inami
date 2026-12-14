package com.tanos.inami.diagnostics

import android.app.Application
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ProfiledDiagnostics {
    @Volatile
    private var runtime: ProfiledRuntime? = null

    @Volatile
    var available: Boolean = false
        private set

    private val emptySnapshot = MutableStateFlow(ProfiledSnapshot())
    private val _screenOpen = MutableStateFlow(false)
    val screenOpen: StateFlow<Boolean> = _screenOpen.asStateFlow()

    val snapshot: StateFlow<ProfiledSnapshot>
        get() = runtime?.snapshot ?: emptySnapshot

    fun install(application: Application) {
        if (available) return
        val created = ProfiledRuntime(application)
        runtime = created
        available = true
        created.install()
    }

    fun markRunning() {
        runtime?.markRunning()
    }

    fun openScreen() {
        _screenOpen.value = true
    }

    fun closeScreen() {
        _screenOpen.value = false
    }

    fun snapshotNow(): ProfiledSnapshot = runtime?.snapshotNow() ?: ProfiledSnapshot()

    fun start() = runtime?.start()

    fun stop() = runtime?.stop()

    fun startNewSession() = runtime?.startNewSession()

    fun clear() = runtime?.clear()

    fun export() = runtime?.export()

    fun setVerbosity(verbosity: DiagnosticVerbosity) = runtime?.setVerbosity(verbosity)

    fun setCategory(category: DiagnosticCategory, enabled: Boolean) = runtime?.setCategory(category, enabled)

    fun setBudget(bytes: Long) = runtime?.setBudget(bytes)

    fun refresh() = runtime?.refreshStorage()

    fun requestRefresh() = runtime?.requestStorageRefresh()
}

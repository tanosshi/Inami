package com.tanos.inami.diagnostics

import android.app.Application
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException

/** [testing] is the testers build: it records by itself, and also the app log, taps, pictures and marked bugs. */
data class DiagnosticOptions(
    val testing: Boolean = false,
    val buildType: String = "",
    val gitCommit: String = "",
)

enum class BugStep { COLLECTING, READY, SAVING, FAILED }

/** A bug that was just marked and still needs a word about what went wrong. */
data class BugDraft(val id: Long, val screen: String, val step: BugStep = BugStep.COLLECTING)

object ProfiledDiagnostics {
    @Volatile
    private var runtime: ProfiledRuntime? = null

    @Volatile
    var available: Boolean = false
        private set

    private val emptySnapshot = MutableStateFlow(ProfiledSnapshot())
    private val noDraft = MutableStateFlow<BugDraft?>(null)
    private val _screenOpen = MutableStateFlow(false)
    val screenOpen: StateFlow<Boolean> = _screenOpen.asStateFlow()

    val snapshot: StateFlow<ProfiledSnapshot>
        get() = runtime?.snapshot ?: emptySnapshot

    fun install(application: Application, options: DiagnosticOptions = DiagnosticOptions()) {
        if (available) return
        val created = ProfiledRuntime(application, options)
        runtime = created
        available = true
        created.install()
    }

    val testing: Boolean
        get() = available && runtime?.testing == true

    val draft: StateFlow<BugDraft?>
        get() = runtime?.draft ?: noDraft

    fun startBug() = runtime?.startBug()

    /** [closing] means nobody is looking at the sheet any more, so a failure is told in a message. */
    fun saveBug(kind: BugKind, time: BugTime, note: String, closing: Boolean = false) = runtime?.saveBug(kind, time, note, closing)

    /** Any thread but the main one. */
    fun writeBugs(target: File) {
        (runtime ?: throw IOException("The recorder isn't running yet")).writeBugs(target)
    }

    fun dropBug() = runtime?.dropBug()

    fun deleteBug(id: Long) = runtime?.deleteBug(id)

    fun provideState(name: String, read: () -> String) = runtime?.provideState(name, read)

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

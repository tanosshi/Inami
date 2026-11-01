package com.tanos.inami.common.diagnostics

/** The testers release: a minified full build with [PerfDiagnostics] on and the Performance lab in Diagnostics. */
object TestersBuild {
    @Volatile
    var enabled: Boolean = false
        private set

    fun enable() {
        enabled = true
    }
}

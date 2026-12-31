package com.tanos.inami.diagnostics

import android.content.Context

data class DiagnosticSettings(
    val verbosity: DiagnosticVerbosity = DiagnosticVerbosity.STANDARD,
    val categories: Set<DiagnosticCategory> = DiagnosticCategory.ALL,
    val budgetBytes: Long = ProfiledSnapshot.DEFAULT_BUDGET_BYTES,
    val collectionEnabled: Boolean = false,
    val activeSessionId: String? = null,
)

class DiagnosticSettingsStore(context: Context, private val defaults: DiagnosticSettings = DiagnosticSettings()) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Volatile
    var current: DiagnosticSettings = load()
        private set

    fun load(): DiagnosticSettings {
        val storedCategories = prefs.getString(KEY_CATEGORIES, null)
        val categories = if (storedCategories == null) {
            DiagnosticCategory.ALL
        } else {
            storedCategories.split(',')
                .mapNotNull(DiagnosticCategory::fromId)
                .toSet()
                .ifEmpty { DiagnosticCategory.ALL }
        }
        return DiagnosticSettings(
            verbosity = prefs.getString(KEY_VERBOSITY, null)?.let(DiagnosticVerbosity::fromId) ?: defaults.verbosity,
            categories = categories,
            budgetBytes = prefs.getLong(KEY_BUDGET, defaults.budgetBytes)
                .coerceIn(ProfiledSnapshot.MIN_BUDGET_BYTES, ProfiledSnapshot.MAX_BUDGET_BYTES),
            collectionEnabled = prefs.getBoolean(KEY_ENABLED, false),
            activeSessionId = prefs.getString(KEY_SESSION, null)?.takeIf { it.isNotBlank() },
        )
    }

    fun setVerbosity(verbosity: DiagnosticVerbosity) {
        prefs.edit().putString(KEY_VERBOSITY, verbosity.id).apply()
        current = current.copy(verbosity = verbosity)
    }

    fun setCategories(categories: Set<DiagnosticCategory>) {
        val effective = categories.ifEmpty { setOf(DiagnosticCategory.SESSION, DiagnosticCategory.ERRORS) }
        prefs.edit().putString(KEY_CATEGORIES, effective.joinToString(",") { it.id }).apply()
        current = current.copy(categories = effective)
    }

    fun setBudget(bytes: Long) {
        val bounded = bytes.coerceIn(ProfiledSnapshot.MIN_BUDGET_BYTES, ProfiledSnapshot.MAX_BUDGET_BYTES)
        prefs.edit().putLong(KEY_BUDGET, bounded).apply()
        current = current.copy(budgetBytes = bounded)
    }

    fun setCollectionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
        current = current.copy(collectionEnabled = enabled)
    }

    fun setActiveSession(sessionId: String?) {
        prefs.edit().putString(KEY_SESSION, sessionId).apply()
        current = current.copy(activeSessionId = sessionId)
    }

    fun lastHandledExitWall(): Long = prefs.getLong(KEY_HANDLED_EXIT, 0)

    fun setLastHandledExitWall(wall: Long) {
        prefs.edit().putLong(KEY_HANDLED_EXIT, wall).apply()
    }

    private companion object {
        const val PREFS = "profiled_diagnostics"
        const val KEY_VERBOSITY = "verbosity"
        const val KEY_CATEGORIES = "categories"
        const val KEY_BUDGET = "budget"
        const val KEY_ENABLED = "enabled"
        const val KEY_SESSION = "session"
        const val KEY_HANDLED_EXIT = "handled_exit_wall"
    }
}

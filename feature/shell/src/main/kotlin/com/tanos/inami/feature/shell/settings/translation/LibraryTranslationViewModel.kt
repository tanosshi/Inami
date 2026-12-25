package com.tanos.inami.feature.shell.settings.translation

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryTranslationPlan
import com.tanos.inami.data.LibraryTranslationPlanner
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.TranslationBatchController
import com.tanos.inami.data.TranslationBatchStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** "Translate my whole library": the songs that are here now, and every new one after that. */
@HiltViewModel
internal class LibraryTranslationViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val controller: TranslationBatchController,
    private val settings: SettingsRepository,
    private val planner: LibraryTranslationPlanner,
) : ViewModel() {
    val status: StateFlow<TranslationBatchStatus> = controller.status

    private val _plan = MutableStateFlow<LibraryTranslationPlan?>(null)

    /** Set while the user is asked whether that much work and data is fine. */
    val plan: StateFlow<LibraryTranslationPlan?> = _plan.asStateFlow()

    private var planning: Job? = null

    fun ask() {
        if (planning?.isActive == true) return
        planning = viewModelScope.launch {
            val plan = planner.plan()
            if (plan.songs == 0) turnOn(startNow = false) else _plan.value = plan
        }
    }

    fun dismiss() {
        _plan.value = null
    }

    fun confirm() {
        _plan.value = null
        turnOn(startNow = true)
    }

    fun turnOff() {
        planning?.cancel()
        _plan.value = null
        controller.stop(context)
        viewModelScope.launch { settings.setAutoSaveTranslations(false) }
    }

    fun start() = controller.start(context)

    fun resume() = controller.resume(context)

    private fun turnOn(startNow: Boolean) {
        if (startNow) controller.start(context)
        viewModelScope.launch { settings.setAutoSaveTranslations(true) }
    }
}

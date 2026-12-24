package com.tanos.inami.provider.soulseek.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.SoulseekPickerState
import com.tanos.inami.model.SoulseekSearchItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SoulseekPickerViewModel @Inject constructor(
    private val controller: SoulseekDownloadController,
    settings: SettingsRepository,
) : ViewModel() {
    val picker: StateFlow<SoulseekPickerState?> = controller.picker
    val status: StateFlow<String?> = controller.status

    val canUseYouTube: StateFlow<Boolean> = settings.observeSettings()
        .map { it.streamingEnabled }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private var search: Job? = null

    fun research(query: String) {
        if (query.isBlank()) return
        search?.cancel()
        search = viewModelScope.launch { controller.research(query.trim()) }
    }

    fun pick(item: SoulseekSearchItem) {
        viewModelScope.launch { controller.pick(item) }
    }

    fun useYtDlp() {
        viewModelScope.launch { controller.useYtDlp() }
    }

    fun dismiss() = controller.dismiss()

    fun consumeStatus() = controller.consumeStatus()
}

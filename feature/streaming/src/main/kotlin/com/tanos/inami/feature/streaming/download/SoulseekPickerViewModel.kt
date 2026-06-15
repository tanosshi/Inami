package com.tanos.inami.feature.streaming.download

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.SoulseekPickerState
import com.tanos.inami.model.SoulseekSearchItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SoulseekPickerViewModel @Inject constructor(
    private val controller: SoulseekDownloadController,
) : ViewModel() {
    val picker: StateFlow<SoulseekPickerState?> = controller.picker
    val status: StateFlow<String?> = controller.status

    fun research(query: String) {
        viewModelScope.launch { controller.research(query) }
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

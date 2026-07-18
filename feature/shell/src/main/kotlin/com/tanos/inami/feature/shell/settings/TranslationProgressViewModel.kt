package com.tanos.inami.feature.shell.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import com.tanos.inami.data.TranslationBatchController
import com.tanos.inami.data.TranslationBatchItem
import com.tanos.inami.data.TranslationBatchStatus
import com.tanos.inami.data.TranslationLogEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class TranslationProgressViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val controller: TranslationBatchController,
) : ViewModel() {
    val status: StateFlow<TranslationBatchStatus> = controller.status
    val items: StateFlow<List<TranslationBatchItem>> = controller.items
    val logs: StateFlow<List<TranslationLogEntry>> = controller.logs

    fun stop() = controller.stop(context)

    fun resume() = controller.resume(context)
}

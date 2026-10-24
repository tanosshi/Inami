package com.tanos.inami.feature.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.SoulseekUploaderFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Optional
import javax.inject.Inject
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.flow.MutableStateFlow

data class HiddenUploader(val name: String, val ignoredUntilMs: Long?)

/** Hides Soulseek uploaders for an hour or for good, from the stream error and from the Soulseek settings. */
@HiltViewModel
class SoulseekUploadersViewModel @Inject constructor(
    private val filter: SoulseekUploaderFilter,
    controller: Optional<SoulseekDownloadController>,
) : ViewModel() {

    /** Uploader of the Soulseek song that just failed to stream. */
    val failedUploader: StateFlow<String?> = controller.getOrNull()?.failedUploader ?: MutableStateFlow(null)

    /** Blocked uploaders first, then those ignored for now, each sorted by name. */
    val hiddenUploaders: StateFlow<List<HiddenUploader>> = combine(filter.lists, filter.hidden) { lists, active ->
        val blocked = lists.blocked.sortedBy { it.lowercase() }.map { HiddenUploader(it, ignoredUntilMs = null) }
        val ignored = lists.ignoredUntil
            .filter { (name, _) -> name.lowercase() in active && lists.blocked.none { it.equals(name, ignoreCase = true) } }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
            .map { (name, until) -> HiddenUploader(name, until) }
        blocked + ignored
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun ignoreForAnHour(username: String) {
        viewModelScope.launch { filter.ignoreForAnHour(username) }
    }

    fun block(username: String) {
        viewModelScope.launch { filter.block(username) }
    }

    fun show(uploader: HiddenUploader) {
        viewModelScope.launch {
            if (uploader.ignoredUntilMs == null) filter.unblock(uploader.name) else filter.stopIgnoring(uploader.name)
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

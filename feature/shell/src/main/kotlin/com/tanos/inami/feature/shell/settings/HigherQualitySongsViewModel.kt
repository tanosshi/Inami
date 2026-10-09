package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryUpgradeBlocker
import com.tanos.inami.data.LibraryUpgradeController
import com.tanos.inami.data.LibraryUpgradeItem
import com.tanos.inami.data.LibraryUpgradePhase
import com.tanos.inami.data.LibraryUpgradeState
import com.tanos.inami.data.LibraryUpgradeStatus
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.audioFormat
import com.tanos.inami.data.isUpgradable
import com.tanos.inami.data.isWorking
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class UpgradeFilter(val label: String) {
    ALL("All"),
    PENDING("To upgrade"),
    UPGRADED("Upgraded"),
    ISSUES("Needs attention"),
}

data class FormatShare(val format: String, val count: Int)

data class HigherQualityUiState(
    val upgrade: LibraryUpgradeState = LibraryUpgradeState(),
    val blocker: LibraryUpgradeBlocker? = null,
    val filter: UpgradeFilter = UpgradeFilter.ALL,
    val visible: List<LibraryUpgradeItem> = emptyList(),
    val counts: Map<UpgradeFilter, Int> = emptyMap(),
    val formats: List<FormatShare> = emptyList(),
    val pendingCount: Int = 0,
    val selectedCount: Int = 0,
    val current: LibraryUpgradeItem? = null,
) {
    val running: Boolean
        get() = upgrade.phase == LibraryUpgradePhase.UPGRADING || upgrade.phase == LibraryUpgradePhase.CANCELLING

    val canStart: Boolean
        get() = upgrade.phase == LibraryUpgradePhase.READY && selectedCount > 0 && blocker == null
}

@HiltViewModel
class HigherQualitySongsViewModel @Inject constructor(
    private val controller: LibraryUpgradeController,
    settingsRepository: SettingsRepository,
) : ViewModel() {
    private val filter = MutableStateFlow(UpgradeFilter.ALL)

    private val blocker = settingsRepository.observeSettings()
        .map { controller.blocker(it) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    val state: StateFlow<HigherQualityUiState> =
        combine(controller.state, blocker, filter) { upgrade, blocker, filter ->
            upgrade.toUiState(blocker, filter)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HigherQualityUiState())

    init {
        if (controller.state.value.phase == LibraryUpgradePhase.IDLE) controller.scan()
    }

    fun scan() = controller.scan()

    fun start() = controller.start()

    fun cancel() = controller.cancel()

    fun toggle(songId: Long) = controller.toggle(songId)

    fun selectAll() = controller.selectAll()

    fun clearSelection() = controller.clearSelection()

    fun dismiss(songId: Long) = controller.dismiss(songId)

    fun retryIssues() = controller.retryIssues()

    fun dismissSummary() = controller.dismissLastRun()

    fun setFilter(value: UpgradeFilter) {
        filter.value = value
    }
}

internal fun LibraryUpgradeState.toUiState(
    blocker: LibraryUpgradeBlocker?,
    filter: UpgradeFilter,
): HigherQualityUiState {
    val counts = UpgradeFilter.entries.associateWith { option -> items.count { it.matches(option) } }
    val pending = items.filter { it.status.isUpgradable || it.status.isWorking }
    return HigherQualityUiState(
        upgrade = this,
        blocker = blocker,
        filter = filter,
        visible = items.filter { it.matches(filter) },
        counts = counts,
        formats = pending.groupingBy { it.song.audioFormat() }
            .eachCount()
            .map { (format, count) -> FormatShare(format, count) }
            .sortedByDescending(FormatShare::count),
        pendingCount = pending.size,
        selectedCount = items.count { it.song.id in selectedIds && it.status.isUpgradable },
        current = currentId?.let { id -> items.firstOrNull { it.song.id == id } },
    )
}

private fun LibraryUpgradeItem.matches(filter: UpgradeFilter): Boolean = when (filter) {
    UpgradeFilter.ALL -> true
    UpgradeFilter.PENDING -> status is LibraryUpgradeStatus.Waiting || status.isWorking
    UpgradeFilter.UPGRADED -> status is LibraryUpgradeStatus.Upgraded
    UpgradeFilter.ISSUES -> status is LibraryUpgradeStatus.NotFound || status is LibraryUpgradeStatus.Failed
}

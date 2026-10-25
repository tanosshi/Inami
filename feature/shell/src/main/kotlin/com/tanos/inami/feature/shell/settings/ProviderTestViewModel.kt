package com.tanos.inami.feature.shell.settings

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.ProviderTestResult
import com.tanos.inami.data.metadata.ProviderTestStatus
import com.tanos.inami.data.metadata.providerTestKey
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.MetadataEnricherOption
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class ProviderTestItem(val key: String, val label: String)

@Immutable
data class ProviderTestSection(val title: String, val icon: ImageVector, val items: List<ProviderTestItem>)

@Immutable
data class ProviderTestUiState(
    val sections: List<ProviderTestSection> = emptyList(),
    val results: Map<String, ProviderTestResult> = emptyMap(),
    val running: Boolean = false,
    val offline: Boolean = false,
) {
    val total: Int get() = sections.sumOf { it.items.size }
    val completed: Int get() = results.size
    val finished: Boolean get() = !running && total > 0 && completed == total

    fun count(status: ProviderTestStatus): Int = results.values.count { it.status == status }
}

/** Groups the selected providers the same way the enricher screen shows them. */
internal fun providerTestSections(
    options: Set<MetadataEnricherOption>,
    customProviders: List<CustomMetadataProvider>,
    labels: Map<MetadataEnricherOption, String>,
): List<ProviderTestSection> = enricherGroups(labels).mapNotNull { group ->
    val items = group.options.filter { (option, _) -> option in options }
        .map { (option, label) -> ProviderTestItem(providerTestKey(option), label) } +
        customProviders.filter { it.enabled && it.category == group.customProviderCategory }
            .map { ProviderTestItem(providerTestKey(it), it.name) }
    items.takeIf { it.isNotEmpty() }?.let { ProviderTestSection(group.title, group.icon, it) }
}

@HiltViewModel
class ProviderTestViewModel @Inject constructor(
    private val metadataFetcher: MetadataFetcher,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ProviderTestUiState())
    val state: StateFlow<ProviderTestUiState> = _state.asStateFlow()

    private var job: Job? = null
    private var runId = 0
    private var lastInput: Pair<Set<MetadataEnricherOption>, List<CustomMetadataProvider>>? = null

    init {
        viewModelScope.launch {
            settingsRepository.observeSettings()
                .map { it.networking.offlineMode }
                .distinctUntilChanged()
                .collect { offline -> _state.update { it.copy(offline = offline) } }
        }
    }

    /** Starts a run for a new selection; reopening with the same selection keeps the existing results. */
    fun open(options: Set<MetadataEnricherOption>, customProviders: List<CustomMetadataProvider>) {
        val input = options to customProviders.filter { it.enabled }
        if (input == lastInput && (_state.value.running || _state.value.completed > 0)) return
        run(input.first, input.second)
    }

    fun retest() {
        val (options, customProviders) = lastInput ?: return
        run(options, customProviders)
    }

    private fun run(options: Set<MetadataEnricherOption>, customProviders: List<CustomMetadataProvider>) {
        job?.cancel()
        lastInput = options to customProviders
        val sections = providerTestSections(options, customProviders, metadataFetcher.optionLabels)
        _state.update { it.copy(sections = sections, results = emptyMap(), running = sections.isNotEmpty()) }
        if (sections.isEmpty()) return
        val id = ++runId
        job = viewModelScope.launch {
            try {
                metadataFetcher.testProviders(options, customProviders).collect { result ->
                    _state.update { it.copy(results = it.results + (result.key to result)) }
                }
            } finally {
                if (id == runId) _state.update { it.copy(running = false) }
            }
        }
    }
}

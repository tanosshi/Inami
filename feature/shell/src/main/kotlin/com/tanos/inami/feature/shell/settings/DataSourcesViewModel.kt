package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.model.InstalledPlugin
import com.tanos.inami.model.PluginType
import com.tanos.inami.model.RetainedCredit
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

/** Installed source plugins, and the credits of uninstalled ones whose data is still in the library. */
internal data class SourceCredits(
    val installed: List<InstalledPlugin> = emptyList(),
    val retained: List<RetainedCredit> = emptyList(),
)

@HiltViewModel
internal class DataSourcesViewModel @Inject constructor(repository: PluginRepository) : ViewModel() {
    val credits: StateFlow<SourceCredits> = repository.catalog
        .onStart { repository.loadInstalled() }
        .map { catalog ->
            SourceCredits(
                installed = catalog.installed.filter { it.type == PluginType.SOURCE },
                retained = catalog.retainedCredits,
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SourceCredits())
}

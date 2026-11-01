package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.AvailablePlugin
import com.tanos.inami.data.PluginCatalog
import com.tanos.inami.data.PluginLinkInbox
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.model.InstalledPlugin
import com.tanos.inami.model.PluginRepositorySource
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class PluginsUiState(
    val busyIds: Set<String> = emptySet(),
    val message: String? = null,
    val addingRepository: Boolean = false,
    val addError: String? = null,
    /** A repository link opened from outside, waiting for the user to confirm it. */
    val incomingRepository: String? = null,
    /** Bumped on every successful add so the dialog can close. */
    val addedCount: Int = 0,
    val checkingLink: Boolean = false,
    val linkError: String? = null,
    /** A plugin downloaded from a link, waiting for the user to confirm its install. */
    val linkPreview: AvailablePlugin? = null,
)

@HiltViewModel
internal class PluginsViewModel @Inject constructor(
    private val repository: PluginRepository,
    private val inbox: PluginLinkInbox,
) : ViewModel() {
    val catalog: StateFlow<PluginCatalog> = repository.catalog
    val canAddRepositories: Boolean = repository.canAddRepositories

    private val _state = MutableStateFlow(PluginsUiState())
    val state: StateFlow<PluginsUiState> = _state.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            inbox.pending.collect { url ->
                if (url != null && canAddRepositories) _state.update { it.copy(incomingRepository = url) }
                if (url != null) inbox.consume()
            }
        }
    }

    fun refresh() {
        viewModelScope.launch { repository.refresh() }
    }

    fun install(plugin: AvailablePlugin) = runFor(key(plugin)) {
        repository.install(plugin).fold(
            onSuccess = { "${it.name} ${if (plugin.installed == null) "installed" else "updated"}" },
            onFailure = { error -> "Couldn't install ${plugin.entry.name}" + error.message?.let { ": $it" }.orEmpty() },
        )
    }

    fun updateAll() {
        catalog.value.updates.forEach(::install)
    }

    fun uninstall(installed: InstalledPlugin) = runFor("${installed.repositoryUrl}/${installed.id}") {
        repository.uninstall(installed)
        "${installed.name} removed"
    }

    fun applyTheme(installed: InstalledPlugin) = runFor("${installed.repositoryUrl}/${installed.id}") {
        repository.applyTheme(installed)
        "Now using ${installed.name}"
    }

    fun addRepository(url: String) {
        if (_state.value.addingRepository) return
        _state.update { it.copy(addingRepository = true, addError = null) }
        viewModelScope.launch {
            repository.addRepository(url).fold(
                onSuccess = { source ->
                    _state.update {
                        it.copy(addingRepository = false, incomingRepository = null, addedCount = it.addedCount + 1, message = "Added ${source.name}")
                    }
                },
                onFailure = { error ->
                    _state.update { it.copy(addingRepository = false, addError = error.message ?: "Couldn't add that repository") }
                },
            )
        }
    }

    fun previewLink(url: String) {
        if (_state.value.checkingLink) return
        _state.update { it.copy(checkingLink = true, linkError = null) }
        viewModelScope.launch {
            repository.previewLink(url).fold(
                onSuccess = { plugin -> _state.update { it.copy(checkingLink = false, linkPreview = plugin) } },
                onFailure = { error -> _state.update { it.copy(checkingLink = false, linkError = error.message ?: "Couldn't read that plugin") } },
            )
        }
    }

    fun installLinked() {
        val plugin = _state.value.linkPreview ?: return
        _state.update { it.copy(linkPreview = null) }
        install(plugin)
    }

    fun dismissLink() = _state.update { it.copy(linkError = null, linkPreview = null) }

    fun dismissAdd() = _state.update { it.copy(addError = null, incomingRepository = null) }

    fun removeRepository(source: PluginRepositorySource) {
        viewModelScope.launch { repository.removeRepository(source) }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun key(plugin: AvailablePlugin): String = "${plugin.repository.url}/${plugin.entry.id}"

    private fun runFor(key: String, block: suspend () -> String) {
        if (key in _state.value.busyIds) return
        _state.update { it.copy(busyIds = it.busyIds + key) }
        viewModelScope.launch {
            val message = block()
            _state.update { it.copy(busyIds = it.busyIds - key, message = message) }
        }
    }
}

package com.tanos.inami.feature.shell.settings

import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FeatureRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.AvailablePlugin
import com.tanos.inami.data.PluginCatalog
import com.tanos.inami.data.PluginLinkInbox
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.data.RepositoryState
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.model.MetadataEnricherOption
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
    /** Repositories whose "Download everything" is running. */
    val bulkRepositories: Set<String> = emptySet(),
)

@HiltViewModel
internal class PluginsViewModel @Inject constructor(
    private val repository: PluginRepository,
    private val inbox: PluginLinkInbox,
    private val settings: SettingsRepository,
    metadataFetcher: MetadataFetcher,
) : ViewModel() {
    val catalog: StateFlow<PluginCatalog> = repository.catalog
    val canAddRepositories: Boolean = repository.canAddRepositories
    val optionLabels: Map<MetadataEnricherOption, String> = metadataFetcher.optionLabels

    private val _state = MutableStateFlow(PluginsUiState())
    val state: StateFlow<PluginsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { repository.refreshIfNeeded() }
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
            onFailure = { error -> "Couldn't install ${plugin.entry.name}" + error.message?.let { ". $it" }.orEmpty() },
        )
    }

    /** An update that contacts another server than before waits for its own OK, where the server is shown. */
    fun updateAll() {
        val (known, moved) = catalog.value.updates.partition { it.newHosts.isEmpty() }
        installSequentially(known, bulkKey = null)
        if (known.isEmpty() && moved.isNotEmpty()) {
            val waiting = "${moved.joinToString { it.entry.name }} will use a new server. Tap Update there to see it."
            _state.update { it.copy(message = waiting) }
        }
    }

    fun downloadEverything(repository: RepositoryState) {
        if (repository.source.url in _state.value.bulkRepositories) return
        installSequentially(pendingIn(repository), bulkKey = repository.source.url)
    }

    // One at a time: metadata installs rewrite the shared provider list, so parallel installs could drop each other.
    private fun installSequentially(plugins: List<AvailablePlugin>, bulkKey: String?) {
        val queue = plugins.filter { key(it) !in _state.value.busyIds }
        if (queue.isEmpty()) return
        val keys = queue.mapTo(hashSetOf(), ::key)
        _state.update { it.copy(busyIds = it.busyIds + keys, bulkRepositories = it.bulkRepositories + listOfNotNull(bulkKey)) }
        viewModelScope.launch {
            var failed = 0
            queue.forEach { plugin ->
                if (repository.install(plugin).isFailure) failed++
                _state.update { it.copy(busyIds = it.busyIds - key(plugin)) }
            }
            val done = queue.size - failed
            val message = when {
                queue.size == 1 && failed == 0 -> "${queue.single().entry.name} ${if (queue.single().installed == null) "installed" else "updated"}"
                failed == 0 -> "$done plugins ready"
                done == 0 -> "Couldn't install ${if (queue.size == 1) queue.single().entry.name else "any plugins"}"
                else -> "$done of ${queue.size} plugins ready"
            }
            _state.update { it.copy(bulkRepositories = it.bulkRepositories - listOfNotNull(bulkKey).toSet(), message = message) }
        }
    }

    fun pendingIn(repository: RepositoryState): List<AvailablePlugin> =
        repository.plugins.filter { it.compatible && (it.installed == null || it.updatable) }

    /** Features that work now and would go quiet without [installed]. */
    fun stopsWithout(installed: InstalledPlugin): Flow<List<FeatureId>> = settings.observeSettings()
        .map { before -> FeatureRules.losesItsSource(before, before.without(installed)) }
        .distinctUntilChanged()

    /** Removes [installed], or calls [onNeeded] when something would stop working. */
    fun uninstallUnlessNeeded(installed: InstalledPlugin, onNeeded: () -> Unit) {
        viewModelScope.launch { if (stopsWithout(installed).first().isEmpty()) uninstall(installed) else onNeeded() }
    }

    private fun AppSettings.without(plugin: InstalledPlugin): AppSettings {
        val rest = catalog.value.installed.filterNot { it.repositoryUrl == plugin.repositoryUrl && it.id == plugin.id }
        val source = plugin.source ?: return copy(customMetadataProviders = customMetadataProviders.filterNot { it.id == plugin.targetId })
        return copy(
            metadataEnricherOptions = metadataEnricherOptions -
                (source.options.toSet() - rest.flatMapTo(hashSetOf()) { it.source?.options.orEmpty() }),
            translationProvidersEnabled = translationProvidersEnabled -
                (source.translations.toSet() - rest.flatMapTo(hashSetOf()) { it.source?.translations.orEmpty() }),
        )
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

package com.tanos.inami.feature.shell.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PluginRepository
import com.tanos.inami.model.InstalledPlugin
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
internal data class PluginThemeAccent(val key: String, val name: String, val seed: Long, val plugin: InstalledPlugin)

/** Installed theme plugins, offered next to the built-in accents. */
@HiltViewModel
internal class PluginThemesViewModel @Inject constructor(private val repository: PluginRepository) : ViewModel() {
    val themes: StateFlow<List<PluginThemeAccent>> = repository.catalog
        .onStart { repository.loadInstalled() }
        .map { catalog -> catalog.installed }
        .distinctUntilChanged()
        .map { installed ->
            installed.mapNotNull { plugin ->
                val seed = plugin.theme?.seedColor?.let(::parseSeed) ?: return@mapNotNull null
                PluginThemeAccent("${plugin.repositoryUrl}/${plugin.id}", plugin.name, seed, plugin)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun apply(accent: PluginThemeAccent) {
        viewModelScope.launch { repository.applyTheme(accent.plugin) }
    }

    private fun parseSeed(value: String): Long? {
        val hex = value.trim().removePrefix("#")
        if (hex.length != 6) return null
        return hex.toLongOrNull(16)?.takeIf { it >= 0 }?.let { 0xFF000000L or it }
    }
}

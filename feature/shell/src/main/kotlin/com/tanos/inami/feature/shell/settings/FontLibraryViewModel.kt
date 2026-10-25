package com.tanos.inami.feature.shell.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.FontImportResult
import com.tanos.inami.data.FontLibraryRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.CustomFont
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal sealed interface FontImportState {
    data object Idle : FontImportState
    data class Working(val label: String) : FontImportState
    data class Choose(val candidates: List<CustomFont>) : FontImportState
    data class Applied(val name: String) : FontImportState
    data class Failed(val message: String) : FontImportState
}

internal sealed interface SystemFontsState {
    data object Loading : SystemFontsState
    data class Loaded(val fonts: List<CustomFont>) : SystemFontsState
}

@HiltViewModel
internal class FontLibraryViewModel @Inject constructor(
    private val repository: FontLibraryRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    val importedFonts: StateFlow<List<CustomFont>> = repository.importedFonts

    val appliedFont: StateFlow<CustomFont?> = settingsRepository.observeSettings()
        .map { it.customFont.takeIf { _ -> it.appFont == AppFont.CUSTOM } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _importState = MutableStateFlow<FontImportState>(FontImportState.Idle)
    val importState: StateFlow<FontImportState> = _importState.asStateFlow()

    private val _systemFonts = MutableStateFlow<SystemFontsState>(SystemFontsState.Loading)
    val systemFonts: StateFlow<SystemFontsState> = _systemFonts.asStateFlow()

    private var importJob: Job? = null
    private var systemJob: Job? = null

    init {
        viewModelScope.launch { repository.refresh() }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        runImport(if (uris.size == 1) "Reading the font" else "Reading ${uris.size} files") { repository.importFiles(uris) }
    }

    fun importLink(link: String) {
        if (link.isBlank()) return
        runImport("Downloading the font") { repository.importFromLink(link) }
    }

    fun choose(candidate: CustomFont) {
        runImport("Adding ${candidate.name}") { FontImportResult.Added(repository.keep(candidate)) }
    }

    fun cancelChoice() {
        _importState.value = FontImportState.Idle
        viewModelScope.launch { repository.discardPending() }
    }

    fun dismissMessage() {
        val state = _importState.value
        if (state is FontImportState.Failed || state is FontImportState.Applied) _importState.value = FontImportState.Idle
    }

    fun loadSystemFonts() {
        if (systemJob?.isActive == true || _systemFonts.value is SystemFontsState.Loaded) return
        systemJob = viewModelScope.launch { _systemFonts.value = SystemFontsState.Loaded(repository.systemFonts()) }
    }

    fun apply(font: CustomFont) {
        viewModelScope.launch {
            settingsRepository.applyCustomFont(font)
            _importState.value = FontImportState.Applied(font.name)
        }
    }

    fun delete(font: CustomFont) {
        viewModelScope.launch {
            val settings = settingsRepository.observeSettings().first()
            if (settings.customFont?.id == font.id) settingsRepository.applyCustomFont(null)
            repository.delete(font)
        }
    }

    private fun runImport(label: String, block: suspend () -> FontImportResult) {
        importJob?.cancel()
        _importState.value = FontImportState.Working(label)
        importJob = viewModelScope.launch {
            val result = try {
                block()
            } catch (error: IOException) {
                FontImportResult.Failed("Couldn't save the font: ${error.message ?: "storage error"}")
            }
            _importState.value = when (result) {
                is FontImportResult.Added -> {
                    settingsRepository.applyCustomFont(result.font)
                    FontImportState.Applied(result.font.name)
                }
                is FontImportResult.Choose -> FontImportState.Choose(result.candidates)
                is FontImportResult.Failed -> FontImportState.Failed(result.message)
            }
        }
    }
}

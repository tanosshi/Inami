package com.tanos.inami.feature.shell.settings

sealed interface LyricsExportUiState {
    data object Idle : LyricsExportUiState
    data object Exporting : LyricsExportUiState
    data class Success(val message: String) : LyricsExportUiState
    data class Failed(val message: String) : LyricsExportUiState
}

data class SoulseekSettingsUiState(
    val connectedUsername: String? = null,
    val isLoggingIn: Boolean = false,
    val status: String? = null,
)

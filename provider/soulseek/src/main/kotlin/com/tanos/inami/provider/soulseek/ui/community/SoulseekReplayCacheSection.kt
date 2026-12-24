package com.tanos.inami.provider.soulseek.ui.community

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.provider.soulseek.data.SoulseekReplayCache
import com.tanos.inami.provider.soulseek.share.SoulseekShareSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class ClearPhase { IDLE, CLEARING, CLEARED }

internal data class ReplayCacheUiState(
    val limitMb: Int = SoulseekReplayCache.DEFAULT_MB,
    val usedBytes: Long? = null,
    val clear: ClearPhase = ClearPhase.IDLE,
)

@HiltViewModel
internal class SoulseekReplayCacheViewModel @Inject constructor(
    private val cache: SoulseekReplayCache,
    private val settings: SoulseekShareSettings,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val used = MutableStateFlow<Long?>(null)
    private val clearPhase = MutableStateFlow(ClearPhase.IDLE)

    val state: StateFlow<ReplayCacheUiState> = combine(settings.config, used, clearPhase) { config, bytes, phase ->
        ReplayCacheUiState(config.replayCacheMb, bytes, phase)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReplayCacheUiState(settings.config.value.replayCacheMb))

    fun refresh() {
        viewModelScope.launch { used.value = withContext(ioDispatcher) { cache.sizeBytes() } }
    }

    fun setLimit(mb: Int) {
        if (mb == settings.config.value.replayCacheMb) return
        settings.update { it.copy(replayCacheMb = mb) }
        viewModelScope.launch {
            used.value = withContext(ioDispatcher) {
                if (mb == 0) cache.clear() else cache.trim()
                cache.sizeBytes()
            }
        }
    }

    fun clear() {
        if (clearPhase.value == ClearPhase.CLEARING) return
        clearPhase.value = ClearPhase.CLEARING
        viewModelScope.launch {
            used.value = withContext(ioDispatcher) {
                cache.clear()
                cache.sizeBytes()
            }
            clearPhase.value = ClearPhase.CLEARED
            delay(CLEARED_SHOWN_MS)
            clearPhase.value = ClearPhase.IDLE
        }
    }

    private companion object {
        const val CLEARED_SHOWN_MS = 2_000L
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReplayCacheSection(viewModel: SoulseekReplayCacheViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    LaunchedEffect(Unit) { viewModel.refresh() }
    SettingsSubheader("Played songs")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RowTexts(
            "Keep played songs",
            if (state.limitMb == 0) {
                "Off: every play streams from a peer again"
            } else {
                "Replays come from this phone instead of a peer"
            },
        )
        InamiConnectedChoiceGroup(
            options = SoulseekReplayCache.SIZE_OPTIONS_MB,
            selected = state.limitMb.takeIf { it in SoulseekReplayCache.SIZE_OPTIONS_MB } ?: SoulseekReplayCache.DEFAULT_MB,
            onSelect = { mb ->
                haptic.quickClick()
                viewModel.setLimit(mb)
            },
            label = { mb -> if (mb == 0) "Off" else if (mb >= 1024) "${mb / 1024} GB" else "$mb MB" },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    val used = state.usedBytes
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        RowTexts(
            "Space used",
            when {
                used == null -> "Measuring"
                used == 0L -> "Nothing kept yet"
                else -> formatBytes(used)
            },
            Modifier.weight(1f),
        )
        FilledTonalButton(
            onClick = {
                haptic.quickClick()
                viewModel.clear()
            },
            enabled = state.clear == ClearPhase.CLEARING || (used ?: 0L) > 0L,
            shapes = ButtonDefaults.shapes(),
        ) {
            AnimatedContent(targetState = state.clear, transitionSpec = motion.crossfade(), label = "replayClear") { phase ->
                when (phase) {
                    ClearPhase.CLEARING -> LoadingIndicator(color = LocalContentColor.current, modifier = Modifier.size(24.dp))
                    ClearPhase.CLEARED -> Icon(Icons.Rounded.CheckCircle, contentDescription = "Cleared")
                    ClearPhase.IDLE -> Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                }
            }
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text(if (state.clear == ClearPhase.CLEARED) "Cleared" else "Clear")
        }
    }
}

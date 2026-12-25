package com.tanos.inami.provider.youtube

import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.model.FeatureId
import com.tanos.inami.data.toggle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.shell.setup.OuterCorners
import com.tanos.inami.feature.shell.setup.SetupChoiceCard
import com.tanos.inami.feature.shell.setup.SetupFeatureLine
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.ProviderUi
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
internal class YouTubeEngineViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    val enabled: StateFlow<Boolean> = settingsRepository.observeSettings()
        .map { it.streamingEnabled }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setStreamingEnabled(enabled) }
    }
}

internal class YouTubeUi @Inject constructor() : ProviderUi {
    override val providerId = ProviderIds.YOUTUBE
    override val order = 10
    override val hasSetupCard = true

    @Composable
    override fun AccountLoginSheet(onDismiss: () -> Unit, onLoggedIn: (String) -> Unit) {
        YouTubeMusicLoginSheet(onDismiss = onDismiss, onUseLogin = onLoggedIn)
    }

    @Composable
    override fun SetupCard(index: Int, count: Int) {
        val viewModel: YouTubeEngineViewModel = hiltViewModel()
        val enabled by viewModel.enabled.collectAsStateWithLifecycle()
        val motion = InamiMotion.current
        val health = LocalFeatureHealth.current
        SetupChoiceCard(
            corners = OuterCorners.stacked(index, count),
            selected = enabled,
            icon = Icons.Rounded.SmartDisplay,
            title = "YouTube Music",
            description = "The biggest catalog, with music videos and live versions.",
            onClick = { health.toggle(FeatureId.YOUTUBE, !enabled) { viewModel.setEnabled(!enabled) } },
            extra = {
                SetupFeatureLine(Icons.Rounded.Search, "Searching YouTube", "Songs, albums and artists in one search")
                SetupFeatureLine(Icons.Rounded.PlayArrow, "Streaming", "Play anything without downloading it first")
                SetupFeatureLine(Icons.Rounded.Download, "Downloads", "Save songs to your library as MP3")
                AnimatedVisibility(
                    visible = enabled,
                    enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                    exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("The streaming engine is built in and ready", style = MaterialTheme.typography.labelLarge)
                    }
                }
            },
        )
    }
}

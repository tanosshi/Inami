package com.tanos.inami.feature.shell.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.health.FeatureLine
import com.tanos.inami.designsystem.health.FeatureLineContent
import com.tanos.inami.designsystem.health.FeatureLineText
import com.tanos.inami.designsystem.health.rememberOpenNeeds
import com.tanos.inami.model.FeatureId
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The missing step of [id] as its own segment under the row it belongs to. */
@Composable
internal fun SettingsFeatureLine(id: FeatureId) {
    FeatureLine(id, settingsLineSurface())
}

@Composable
private fun settingsLineSurface(): Modifier = Modifier.settingsCardSurface(
    surface = rememberSettingsCardSurface(),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    standaloneShape = RectangleShape,
)

@HiltViewModel
internal class OfflineNoticeViewModel @Inject constructor(private val settings: SettingsRepository) : ViewModel() {
    val offline: StateFlow<Boolean> = settings.observeSettings()
        .map { it.networking.offlineMode }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun turnOff() {
        viewModelScope.launch {
            settings.setNetworking(settings.observeSettings().first().networking.copy(offlineMode = false))
        }
    }
}

/** First thing on every page whose switches do nothing while offline mode is on. */
@Composable
internal fun OfflineNotice(viewModel: OfflineNoticeViewModel = hiltViewModel()) {
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    if (offline) {
        FeatureLineContent(
            text = FeatureLineText("Offline mode is on, so nothing here goes online", "Turn off"),
            modifier = settingsLineSurface(),
            paused = true,
        ) {
            haptic.toggleSwitch()
            viewModel.turnOff()
        }
    }
}

internal val OnlinePages: Set<SettingsCategory> = setOf(
    SettingsCategory.PROVIDERS,
    SettingsCategory.DOWNLOADS,
    SettingsCategory.LYRICS,
    SettingsCategory.METADATA,
    SettingsCategory.LAST_FM,
    SettingsCategory.YOUTUBE_MUSIC,
    SettingsCategory.SPOTIFY,
    SettingsCategory.SOULSEEK,
    SettingsCategory.CROSS_SYNCING,
)

private val CategoryFeatures: Map<SettingsCategory, List<FeatureId>> = mapOf(
    SettingsCategory.DOWNLOADS to listOf(
        FeatureId.LIKE_DOWNLOADS,
        FeatureId.DOWNLOADS,
        FeatureId.RESOLVED_DOWNLOADS,
        FeatureId.YOUTUBE_PLAYLIST_DOWNLOADS,
        FeatureId.YOUTUBE_LIKE_DOWNLOADS,
    ),
    SettingsCategory.PLAYER to listOf(FeatureId.COMMENTS, FeatureId.LAST_FM_LOVE),
    SettingsCategory.LYRICS to listOf(FeatureId.ONLINE_LYRICS, FeatureId.FLOATING_LYRICS),
    SettingsCategory.METADATA to listOf(FeatureId.AUTO_SONG_INFO),
    SettingsCategory.TRANSLATION to listOf(FeatureId.AUTO_TRANSLATE),
    SettingsCategory.NOTIFICATIONS to listOf(FeatureId.NOTIFICATIONS),
)

/** The sentence a directory row shows instead of its usual one while a feature on that page lacks something. */
@Composable
internal fun rememberCategoryProblem(category: SettingsCategory): String? {
    val features = CategoryFeatures[category] ?: return null
    val open by rememberOpenNeeds(features)
    return open.firstOrNull()?.second?.sentence
}

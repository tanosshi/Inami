package com.tanos.inami.feature.shell.settings.accounts

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.timeAgo
import com.tanos.inami.data.AiMusicBlocklist
import com.tanos.inami.data.AiMusicListPhase
import com.tanos.inami.data.AiMusicListState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsExplainer
import com.tanos.inami.feature.shell.settings.SettingsRevealedRows
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.siteName
import com.tanos.inami.feature.shell.settings.songinfo.CheckRow
import com.tanos.inami.model.AiMusicList
import com.tanos.inami.model.AiMusicSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.NumberFormat
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
internal class AiMusicViewModel @Inject constructor(private val blocklist: AiMusicBlocklist) : ViewModel() {
    val lists: StateFlow<Map<AiMusicList, AiMusicListState>> = blocklist.lists

    fun retry(list: AiMusicList) = blocklist.retry(list)
}

/** The switch, and while it is on the lists it goes by with the state of each. */
@Composable
internal fun AiMusicSettingsRows(
    settings: AiMusicSettings,
    offlineMode: Boolean,
    onChange: (AiMusicSettings) -> Unit,
    viewModel: AiMusicViewModel = hiltViewModel(),
) {
    val states by viewModel.lists.collectAsStateWithLifecycle()
    SwitchRow(
        title = stringResource(R.string.settings_ai_hide),
        subtitle = stringResource(R.string.settings_ai_hide_description),
        checked = settings.enabled,
        // Turned on with every list unticked, the switch would do nothing.
        onCheckedChange = { on ->
            onChange(settings.copy(enabled = on, lists = settings.lists.ifEmpty { AiMusicList.entries.toSet() }))
        },
    )
    SettingsRevealedRows(visible = settings.enabled) {
        SettingsSubheader(stringResource(R.string.settings_ai_lists))
        AiMusicList.entries.forEach { list ->
            val chosen = list in settings.lists
            val state = states[list].takeIf { chosen }
            CheckRow(
                title = list.siteName,
                subtitle = list.statusLine(state, chosen, offlineMode),
                checked = chosen,
                onToggle = { onChange(settings.copy(lists = if (chosen) settings.lists - list else settings.lists + list)) },
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                trailing = { ListProgress(state?.phase ?: AiMusicListPhase.IDLE, onRetry = { viewModel.retry(list) }) },
            )
        }
        SettingsExplainer(
            stringResource(if (settings.lists.isEmpty()) R.string.settings_ai_no_list else R.string.settings_ai_explainer),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ListProgress(phase: AiMusicListPhase, onRetry: () -> Unit) {
    val haptic = LocalHapticController.current
    AnimatedContent(phase, transitionSpec = InamiMotion.current.crossfade(), label = "aiMusicList") { shown ->
        when (shown) {
            AiMusicListPhase.DOWNLOADING -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                LoadingIndicator(Modifier.size(32.dp))
            }
            AiMusicListPhase.FAILED -> FilledTonalButton(
                onClick = { haptic.quickClick(); onRetry() },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.widthIn(max = 140.dp),
            ) { Text(stringResource(R.string.settings_ai_try_again)) }
            AiMusicListPhase.IDLE, AiMusicListPhase.WAITING_FOR_CONNECTION -> Unit
        }
    }
}

@Composable
private fun AiMusicList.statusLine(state: AiMusicListState?, chosen: Boolean, offlineMode: Boolean): String {
    val artists = state?.artists?.let { NumberFormat.getIntegerInstance().format(it) }
    return when {
        bundled -> stringResource(R.string.settings_ai_included, artists ?: BUNDLED_ARTISTS)
        !chosen -> stringResource(R.string.settings_ai_downloads_when_chosen)
        state?.phase == AiMusicListPhase.FAILED ->
            if (artists == null) stringResource(R.string.settings_ai_failed) else stringResource(R.string.settings_ai_failed_keeps, artists)
        state?.phase == AiMusicListPhase.DOWNLOADING ->
            if (artists == null) stringResource(R.string.settings_ai_downloading) else stringResource(R.string.settings_ai_updating, artists)
        artists != null -> stringResource(R.string.settings_ai_updated, artists, timeAgo(state.updatedAtMs ?: 0L))
        offlineMode -> stringResource(R.string.settings_ai_offline_mode)
        else -> stringResource(R.string.settings_ai_waiting)
    }
}

private const val BUNDLED_ARTISTS = "496"

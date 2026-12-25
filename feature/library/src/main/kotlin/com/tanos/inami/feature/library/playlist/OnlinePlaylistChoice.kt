package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.model.OnlineService

enum class OnlinePlaylistDecision { SYNC, COPY }

@Immutable
data class OnlinePlaylistChoiceUi(
    val running: OnlinePlaylistDecision? = null,
    val error: String? = null,
)

/** Asks what an online playlist of the account should be in Inami: the same playlist, or a copy that goes its own way. */
@Composable
internal fun OnlinePlaylistChoice(
    service: OnlineService,
    ui: OnlinePlaylistChoiceUi,
    followOnly: Boolean,
    syncOn: Boolean,
    onDecide: (OnlinePlaylistDecision) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val motion = InamiMotion.current
    val shownError = rememberLastShown(ui.error)
    RevealColumn(modifier.fillMaxWidth(), spacing = SegmentedListDefaults.Gap) {
        Text(
            "What should this playlist be in Inami?",
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 9.dp).semantics { heading() },
        )
        ChoiceRow(
            index = 0,
            icon = Icons.Rounded.Sync,
            title = "Keep it in sync",
            description = if (!syncOn) {
                "Playlist sync is off in the settings. This starts when you turn it on."
            } else if (followOnly) {
                "Songs added on ${service.label} show up here. This one can't be edited from Inami."
            } else {
                "What you change here also changes on ${service.label}, and the other way round."
            },
            highlighted = true,
            enabled = enabled && ui.running == null,
            running = ui.running == OnlinePlaylistDecision.SYNC,
            onClick = { onDecide(OnlinePlaylistDecision.SYNC) },
        )
        ChoiceRow(
            index = 1,
            icon = Icons.Rounded.PhoneAndroid,
            title = "Make a local copy",
            description = "It becomes a normal playlist on this phone. The one on ${service.label} stays as it is.",
            highlighted = false,
            enabled = enabled && ui.running == null,
            running = ui.running == OnlinePlaylistDecision.COPY,
            onClick = { onDecide(OnlinePlaylistDecision.COPY) },
        )
        AnimatedVisibility(
            visible = ui.error != null,
            enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
            exit = shrinkVertically(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
        ) {
            Text(
                shownError.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .padding(horizontal = 4.dp, vertical = 9.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChoiceRow(
    index: Int,
    icon: ImageVector,
    title: String,
    description: String,
    highlighted: Boolean,
    enabled: Boolean,
    running: Boolean,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        index = index,
        count = 2,
        enabled = enabled,
        containerColor = if (highlighted) colors.primaryContainer else colors.surfaceContainerHigh,
        onClick = {
            haptic.quickClick()
            onClick()
        },
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            if (running) {
                LoadingIndicator(Modifier.size(40.dp).semantics { contentDescription = "Working on it" })
            } else {
                Icon(icon, contentDescription = null, tint = if (highlighted) colors.onPrimaryContainer else colors.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = if (highlighted) colors.onPrimaryContainer else colors.onSurface,
            )
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = if (highlighted) colors.onPrimaryContainer else colors.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OnlinePlaylistChoiceSheet(
    title: String,
    service: OnlineService,
    ui: OnlinePlaylistChoiceUi,
    followOnly: Boolean,
    syncOn: Boolean,
    onDecide: (OnlinePlaylistDecision) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            OnlinePlaylistChoice(service, ui, followOnly, syncOn, onDecide)
        }
    }
}

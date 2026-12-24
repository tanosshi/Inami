package com.tanos.inami.designsystem.health

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.needs
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Every switched-on feature of [ids] that lacks something, one entry per missing thing. */
@Composable
fun rememberOpenNeeds(ids: List<FeatureId> = FeatureId.entries): State<List<Pair<FeatureId, FeatureLineText>>> {
    val health = LocalFeatureHealth.current
    val open = remember(health, ids) {
        combine(ids.map(health::status)) { statuses ->
            ids.zip(statuses.toList())
                .mapNotNull { (id, status) -> status.needs.firstOrNull()?.let { id to it } }
                .distinctBy { (_, need) -> need }
                .map { (id, need) -> id to need.line(id) }
        }.distinctUntilChanged()
    }
    return open.collectAsStateWithLifecycle(emptyList())
}

/** For the moments when several things can be missing at once: the end of setup and a restored backup. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OpenNeeds(modifier: Modifier = Modifier) {
    val health = LocalFeatureHealth.current
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val open by rememberOpenNeeds()
    var shown by remember { mutableStateOf(open) }
    if (open.isNotEmpty()) shown = open
    AnimatedVisibility(
        visible = open.isNotEmpty(),
        modifier = modifier,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            Text(
                text = if (shown.size == 1) "1 thing still needs you" else "${shown.size} things still need you",
                style = MaterialTheme.typography.titleMediumEmphasized,
                modifier = Modifier.padding(start = 8.dp, bottom = 8.dp).semantics { heading() },
            )
            shown.forEachIndexed { index, (id, line) ->
                SegmentedListItem(
                    index = index,
                    count = shown.size,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(id.sentenceStart, style = MaterialTheme.typography.titleSmallEmphasized)
                        Text(
                            line.sentence,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(
                        onClick = { haptic.quickClick(); health.fix(id) },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(line.action) }
                }
            }
        }
    }
}

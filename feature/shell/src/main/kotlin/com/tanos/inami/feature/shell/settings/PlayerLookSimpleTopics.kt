@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R

@Composable
internal fun LookTopic(
    choices: List<LookChoice>,
    chosenKey: String,
    thumbs: Map<String, LookStill>,
    compact: Boolean,
    onSelect: (LookChoice) -> Unit,
) {
    val chosen = choices.firstOrNull { it.key == chosenKey }
    Column(Modifier.fillMaxSize()) {
        LookGrid(choices, chosenKey, thumbs, onSelect = onSelect, modifier = Modifier.fillMaxWidth().weight(1f))
        Text(
            chosen?.caption() ?: stringResource(R.string.settings_pick_a_look_to_start_from),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (compact) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp),
        )
    }
}

private fun LookChoice.caption(): String = when (kind) {
    LookKind.BUILT_IN -> preset?.description.orEmpty()
    LookKind.SAVED -> "Saved by you. Save again to keep new changes in it."
    LookKind.CUSTOM -> "Your own mix, kept while you try the others."
}

@Composable
internal fun AdvancedHint(onOpenAdvanced: () -> Unit) {
    val haptic = LocalHapticController.current
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextButton(
            onClick = {
                haptic.quickClick()
                onOpenAdvanced()
            },
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.settings_fine_tune_every_part_in_advanced))
        }
    }
}

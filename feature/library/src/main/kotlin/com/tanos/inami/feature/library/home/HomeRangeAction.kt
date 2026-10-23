package com.tanos.inami.feature.library.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.HomeRange

/** Top bar button, shown on the Home tab only, that points every Home section at one range for a while. */
@Composable
fun HomeRangeAction(visible: Boolean, viewModel: HomeRangeViewModel = hiltViewModel()) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.fastEffects()) + expandHorizontally(motion.fastSpatial(), expandFrom = Alignment.End),
        exit = fadeOut(motion.fastEffects()) + shrinkHorizontally(motion.fastSpatial(), shrinkTowards = Alignment.End),
    ) {
        val range by viewModel.range.collectAsStateWithLifecycle()
        val haptic = LocalHapticController.current
        var open by remember { mutableStateOf(false) }
        val tint by animateColorAsState(
            if (range != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            motion.effects(),
            label = "homeRangeTint",
        )
        Box {
            IconButton(onClick = {
                haptic.sectionOpen()
                open = true
            }) {
                Box(Modifier.size(24.dp)) {
                    Icon(
                        Icons.Rounded.DateRange,
                        contentDescription = range?.let { "Home shows ${it.label}" } ?: "Pick a time range for Home",
                        tint = tint,
                        modifier = Modifier.fillMaxSize(),
                    )
                    AnimatedVisibility(
                        visible = range != null,
                        enter = scaleIn(motion.fastSpatial()),
                        exit = scaleOut(motion.fastSpatial()),
                        modifier = Modifier.align(Alignment.TopEnd),
                    ) {
                        Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                    }
                }
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                HomeRangeMenuItem(
                    label = "Each section's own range",
                    icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                    selected = range == null,
                    onClick = {
                        haptic.quickClick()
                        viewModel.set(null)
                        open = false
                    },
                )
                HorizontalDivider()
                HomeRange.entries.forEach { option ->
                    HomeRangeMenuItem(
                        label = option.label,
                        icon = null,
                        selected = range == option,
                        onClick = {
                            haptic.quickClick()
                            viewModel.set(option)
                            open = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeRangeMenuItem(label: String, icon: (@Composable () -> Unit)?, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        onClick = onClick,
        leadingIcon = icon,
        trailingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary) }
        } else {
            null
        },
    )
}

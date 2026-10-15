package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup

/** What the hero card says about where audio goes right now. */
internal data class OutputSummary(
    val icon: ImageVector,
    val overline: String,
    val title: String,
    val headline: String,
    val supporting: String,
    val badges: List<String>,
    /** Highest-fidelity state (direct, bit-perfect or resample-free) takes the primary accent. */
    val emphasized: Boolean,
    val mood: BadgeMood,
    val active: Boolean,
)

internal fun outputIcon(kind: OutputIconKind): ImageVector = when (kind) {
    OutputIconKind.USB -> Icons.Rounded.Usb
    OutputIconKind.BLUETOOTH -> Icons.Rounded.Bluetooth
    OutputIconKind.WIRED -> Icons.Rounded.Headphones
    OutputIconKind.SPEAKER -> Icons.Rounded.Speaker
    OutputIconKind.OTHER -> Icons.Rounded.GraphicEq
}

internal enum class OutputIconKind { USB, BLUETOOTH, WIRED, SPEAKER, OTHER }

/**
 * The screen's single hero moment: a contained, colour-rich summary of the live signal path. The
 * cookie-shaped badge is decorative, so it may use an abstract shape; the text container stays a
 * calm rounded rectangle.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun OutputHeroCard(summary: OutputSummary, level: () -> Float) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (summary.emphasized) colors.primaryContainer else colors.secondaryContainer,
        motion.effects(),
        label = "outputHeroContainer",
    )
    val content by animateColorAsState(
        if (summary.emphasized) colors.onPrimaryContainer else colors.onSecondaryContainer,
        motion.effects(),
        label = "outputHeroContent",
    )
    val badge by animateColorAsState(
        if (summary.emphasized) colors.primary else colors.secondary,
        motion.effects(),
        label = "outputHeroBadge",
    )
    val onBadge = if (summary.emphasized) colors.onPrimary else colors.onSecondary
    Surface(
        modifier = Modifier
            .settingsRole(SettingsItemRole.PLAIN)
            .fillMaxWidth()
            .animateContentSize(motion.spatial()),
        shape = RoundedCornerShape(28.dp),
        color = container,
        contentColor = content,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                MorphingOutputBadge(
                    icon = summary.icon,
                    mood = summary.mood,
                    active = summary.active,
                    container = badge,
                    iconTint = onBadge,
                    level = level,
                )
                Column(Modifier.weight(1f)) {
                    Text(summary.overline, style = MaterialTheme.typography.labelLarge)
                    Text(
                        summary.title,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        maxLines = 2,
                    )
                }
            }
            AnimatedContent(
                targetState = summary.headline to summary.supporting,
                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.effects()) },
                label = "outputHeroPath",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            ) { (headline, supporting) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(headline, style = MaterialTheme.typography.headlineSmallEmphasized)
                    Text(supporting, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (summary.badges.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    summary.badges.forEach { label ->
                        Surface(shape = CircleShape, color = badge, contentColor = onBadge) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun <T> ChoiceRow(
    title: String,
    subtitle: String?,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    disabledReason: (T) -> String? = { null },
) {
    val haptic = LocalHapticController.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SettingsRowIcon(title = title)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                subtitle?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        InamiConnectedChoiceGroup(
            options = options,
            selected = selected,
            onSelect = {
                haptic.quickClick()
                onSelect(it)
            },
            label = label,
            modifier = Modifier.fillMaxWidth(),
            disabledReason = disabledReason,
        )
        DisabledReasons(options, label, disabledReason)
    }
}

/** Wrapping chip choice for option sets too long for one connected group (sample rates). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ChipChoiceRow(
    title: String,
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    subtitle: String? = null,
    disabledReason: (T) -> String? = { null },
) {
    val haptic = LocalHapticController.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SettingsRowIcon(title = title)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                subtitle?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                val reason = disabledReason(option)
                FilterChip(
                    selected = option == selected,
                    enabled = reason == null,
                    onClick = {
                        haptic.quickClick()
                        onSelect(option)
                    },
                    label = { Text(label(option)) },
                    modifier = Modifier.semantics {
                        if (reason != null) stateDescription = "Unavailable: $reason"
                    },
                )
            }
        }
        DisabledReasons(options, label, disabledReason)
    }
}

@Composable
private fun <T> DisabledReasons(options: List<T>, label: (T) -> String, disabledReason: (T) -> String?) {
    val reasons = options.mapNotNull { option -> disabledReason(option)?.let { label(option) to it } }
    if (reasons.isEmpty()) return
    val grouped = reasons.groupBy({ it.second }, { it.first })
    Text(
        grouped.entries.joinToString("\n") { (reason, labels) ->
            if (reasons.size == 1 || grouped.size > 1) "${labels.joinToString()}: $reason" else reason
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clearAndSetSemantics { },
    )
}

@Composable
internal fun DiagnosticLine(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(0.42f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = valueColor, modifier = Modifier.weight(0.58f))
    }
}

internal fun Int.kHzLabel(): String {
    val khz = this / 1_000.0
    return if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else "$khz kHz"
}

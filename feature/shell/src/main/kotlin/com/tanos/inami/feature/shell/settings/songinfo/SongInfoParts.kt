package com.tanos.inami.feature.shell.settings.songinfo

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.settings.SettingsRowText
import com.tanos.inami.feature.shell.settings.rememberSettingsCardSurface
import com.tanos.inami.feature.shell.settings.settingsCardSurface
import com.tanos.inami.model.Song

@Composable
internal fun BigNumber(number: Int, text: String) {
    val motion = InamiMotion.current
    Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
        AnimatedContent(
            targetState = number,
            transitionSpec = motion.crossfade(),
            label = "songInfoCount",
        ) { shown -> Text(shown.grouped(), style = MaterialTheme.typography.displaySmallEmphasized.tabularFigures()) }
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Without an [icon] something is going on by itself. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StateHeader(icon: ImageVector?, title: String, detail: String?, failed: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon == null) {
            LoadingIndicator(Modifier.size(56.dp))
        } else {
            Box(
                Modifier.size(56.dp).background(
                    if (failed) colors.errorContainer else colors.secondaryContainer,
                    (if (failed) MaterialShapes.SoftBurst else MaterialShapes.Cookie9Sided).toShape(),
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = if (failed) colors.onErrorContainer else colors.onSecondaryContainer)
            }
        }
        Column(
            Modifier.weight(1f).semantics(mergeDescendants = true) {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
            if (detail != null) {
                // Tabular figures also widen the spaces, so only text that counts along gets them.
                val style = MaterialTheme.typography.bodyMedium
                Text(detail, style = if (icon == null) style.tabularFigures() else style, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun CardActions(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
internal fun PrimaryButton(label: String, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    Button(onClick = { haptic.quickClick(); onClick() }, shapes = ButtonDefaults.shapes()) { Text(label) }
}

@Composable
internal fun TonalButton(label: String, onClick: () -> Unit, icon: ImageVector? = null) {
    val haptic = LocalHapticController.current
    FilledTonalButton(onClick = { haptic.quickClick(); onClick() }, shapes = ButtonDefaults.shapes()) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Text(label, Modifier.padding(start = if (icon != null) ButtonDefaults.IconSpacing else 0.dp))
    }
}

@Composable
internal fun QuietButton(label: String, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    TextButton(onClick = { haptic.quickClick(); onClick() }, shapes = ButtonDefaults.shapes()) { Text(label) }
}

@Composable
internal fun SongCover(song: Song) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(44.dp).clip(cardShapes.medium).background(colors.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = colors.onSurfaceVariant)
        if (song.artworkUri != null) {
            AsyncImage(song.artworkUri, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

/** A row of a multiple choice list. The whole row is the target; [trailing] sits behind the text. */
@Composable
internal fun CheckRow(
    title: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    lifted: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    val haptic = LocalHapticController.current
    val surface = rememberSettingsCardSurface()
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, if (lifted) colors.surfaceContainerHighest else colors.surfaceContainer, RectangleShape)
            .toggleable(
                value = checked,
                interactionSource = surface.interactionSource,
                indication = LocalIndication.current,
                role = Role.Checkbox,
            ) {
                haptic.toggleSwitch()
                onToggle()
            }
            .padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(vertical = 12.dp))
        SettingsRowText(title = title, subtitle = subtitle, modifier = Modifier.weight(1f))
        trailing()
    }
}

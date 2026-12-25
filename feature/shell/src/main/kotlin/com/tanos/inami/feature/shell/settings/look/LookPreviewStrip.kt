package com.tanos.inami.feature.shell.settings.look

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.player.PlayerAppearanceViewModel
import com.tanos.inami.feature.shell.R

/** What the choices below do to a player, a button and a card, drawn with the theme that is on right now. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LookPreviewStrip(appearance: PlayerAppearanceViewModel = hiltViewModel()) {
    val artwork by appearance.sampleArtworkUri.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = "Preview of the colours, font and corners" },
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.padding(start = 4.dp, end = 8.dp, top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(88.dp).background(colors.primaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.settings_aa), style = MaterialTheme.typography.displaySmallEmphasized, color = colors.onPrimaryContainer)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.settings_your_music_your_look), style = MaterialTheme.typography.titleLargeEmphasized)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SamplePill(stringResource(R.string.settings_play), Icons.Rounded.PlayArrow, colors.primary, colors.onPrimary, CircleShape)
                        SamplePill(stringResource(R.string.settings_mix), Icons.Rounded.Shuffle, colors.secondaryContainer, colors.onSecondaryContainer, MaterialTheme.shapes.medium)
                    }
                }
            }
            MiniPlayerSample(artwork)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MiniPlayerSample(artwork: String?) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                model = artwork,
                contentDescription = null,
                modifier = Modifier.size(48.dp).clip(MaterialTheme.shapes.small),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_a_song_you_like), style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                LinearWavyProgressIndicator(progress = { SAMPLE_PROGRESS }, modifier = Modifier.fillMaxWidth(), waveSpeed = 0.dp)
            }
            Icon(Icons.Rounded.Favorite, contentDescription = null, tint = colors.tertiary, modifier = Modifier.size(24.dp))
            Box(Modifier.size(40.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = colors.onPrimary)
            }
        }
    }
}

@Composable
private fun SamplePill(label: String, icon: ImageVector, container: Color, content: Color, shape: Shape) {
    Row(
        Modifier.background(container, shape).heightIn(min = 36.dp).padding(start = 12.dp, end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.labelLargeEmphasized, color = content, maxLines = 1)
    }
}

private const val SAMPLE_PROGRESS = 0.4f

package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.model.UiPreset

private data class UiPresetMeta(
    val preset: UiPreset,
    val title: String,
    val description: String,
    val accent: Color,
    val onAccent: Color,
    val bottomNav: Boolean,
)

private val PRESET_META = listOf(
    UiPresetMeta(
        preset = UiPreset.DEFAULT,
        title = "Default theme",
        description = "Top-tab navigation with swipeable pages, your color presets and tabs.",
        accent = Color(0xFF6750A4),
        onAccent = Color.White,
        bottomNav = false,
    ),
    UiPresetMeta(
        preset = UiPreset.SPOTIFY,
        title = "Spotify",
        description = "Black surfaces, green accent, bottom navigation and a tile-grid Home.",
        accent = Color(0xFF1DB954),
        onAccent = Color.Black,
        bottomNav = true,
    ),
    UiPresetMeta(
        preset = UiPreset.YOUTUBE_MUSIC,
        title = "YouTube Music",
        description = "Dark red-accented look with Home / Samples / Explore / Library below.",
        accent = Color(0xFFFF0033),
        onAccent = Color.White,
        bottomNav = true,
    ),
    UiPresetMeta(
        preset = UiPreset.SAMSUNG_MUSIC,
        title = "Samsung Music",
        description = "One UI feel — big title, large selected tab, rounded sheet and pill player.",
        accent = Color(0xFF7C7C84),
        onAccent = Color.White,
        bottomNav = true,
    ),
)

@Composable
private fun PresetPreviewSwatch(meta: UiPresetMeta) {
    Box(
        modifier = Modifier
            .size(60.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(meta.accent),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            verticalArrangement = if (meta.bottomNav) Arrangement.Bottom else Arrangement.Top,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(meta.onAccent.copy(alpha = 0.9f)),
            )
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .fillMaxWidth(0.45f)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(meta.onAccent.copy(alpha = 0.5f)),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .align(if (meta.bottomNav) Alignment.TopCenter else Alignment.BottomCenter),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(meta.onAccent.copy(alpha = 0.7f)),
                )
            }
        }
    }
}

@Composable
fun UiPresetRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .padding(contentPadding)
            .padding(16.dp)
            .scrollTopFade(listState),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = "Pick how the whole app looks. Each preset changes the navigation, the player " +
                    "bar, the colors and the screen layouts.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(PRESET_META, key = { it.preset.name }) { meta ->
            val isSelected = settings.uiPreset == meta.preset
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isSelected) {
                            Modifier.border(
                                width = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(16.dp),
                            )
                        } else {
                            Modifier
                        },
                    ),
                shape = RoundedCornerShape(16.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                onClick = { viewModel.setUiPreset(meta.preset) },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    PresetPreviewSwatch(meta)
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = meta.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                        Text(
                            text = meta.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.ProgressBarStyle

private val PLAYER_LAYOUTS = DefaultPlayerLayout.entries

data class PlayerPreviewOptions(
    val showBack: Boolean,
    val showSleepTimer: Boolean,
    val showLyrics: Boolean,
    val showQueue: Boolean,
    val showShuffle: Boolean,
    val showRepeat: Boolean,
    val showLike: Boolean,
    val showComments: Boolean,
    val showBottomPrefAutoArtworkFallback: Boolean,
)

@Composable
fun PlayerPresetRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onApplied: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    PlayerPresetScreen(
        settings = settings,
        onApply = { layout, options ->
            viewModel.applyPlayerCustomization(layout, options)
            onApplied()
        },
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

@Composable
fun PlayerPresetScreen(
    settings: AppSettings,
    onApply: (DefaultPlayerLayout, PlayerPreviewOptions) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val initialPage = PLAYER_LAYOUTS.indexOf(settings.defaultPlayerLayout).coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = initialPage) { PLAYER_LAYOUTS.size }
    val selectedLayout = PLAYER_LAYOUTS[pagerState.currentPage]
    var options by remember(settings) {
        mutableStateOf(
            PlayerPreviewOptions(
                showBack = settings.playerTopShowBack,
                showSleepTimer = settings.playerTopShowSleepTimer,
                showLyrics = settings.playerTopShowLyrics && settings.playerShowLyrics,
                showQueue = settings.playerTopShowQueue,
                showShuffle = settings.playerShowShuffle,
                showRepeat = settings.playerShowRepeat,
                showLike = settings.playerShowLike,
                showComments = settings.playerCommentButtonEnabled,
                showBottomPrefAutoArtworkFallback = settings.playerBottomPrefAutoArtworkFallback,
            ),
        )
    }
    var customizationLayout by remember { mutableStateOf<DefaultPlayerLayout?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(horizontal = 28.dp),
            pageSpacing = 14.dp,
            verticalAlignment = Alignment.CenterVertically,
        ) { page ->
            val layout = PLAYER_LAYOUTS[page]
            PlayerLayoutPreview(
                layout = layout,
                options = options,
                onLongPress = { customizationLayout = layout },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }

        Row(
            modifier = Modifier.padding(top = 10.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            PLAYER_LAYOUTS.indices.forEach { page ->
                Box(
                    modifier = Modifier
                        .size(if (page == pagerState.currentPage) 9.dp else 7.dp)
                        .clip(CircleShape)
                        .background(
                            if (page == pagerState.currentPage) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                        ),
                )
            }
        }

        Text(
            text = "Tap or hold the preview to customize",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Button(
            onClick = {
                onApply(selectedLayout, options)
            },
            modifier = Modifier.padding(bottom = 24.dp).height(52.dp),
            shape = RoundedCornerShape(26.dp),
            contentPadding = PaddingValues(horizontal = 36.dp),
        ) {
            Text("Apply ${selectedLayout.label}")
        }
    }

    customizationLayout?.let { heldLayout ->
        PlayerCustomizationDialog(
            layout = heldLayout,
            options = options,
            onOptionsChange = { options = it },
            onDismiss = { customizationLayout = null },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayerLayoutPreview(
    layout: DefaultPlayerLayout,
    options: PlayerPreviewOptions,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isBottomPref = layout == DefaultPlayerLayout.BOTTOM_PREF
    val showLyricsInPreview = isBottomPref

    Surface(
        modifier = modifier.combinedClickable(onClick = onLongPress, onLongClick = onLongPress),
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = layout.label,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = if (isBottomPref) "Lyrics first · centred controls" else "Artwork first · classic controls",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PlayerTopBarPreview(isBottomPref, options)
            Spacer(Modifier.height(8.dp))

            if (showLyricsInPreview) {
                LyricsPreview()
            } else {
                Box(
                    modifier = Modifier
                        .size(210.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                )
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = if (isBottomPref) "Duvet" else "The Disappearance",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = if (isBottomPref) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = if (isBottomPref) "bôa" else "Hatsune Miku",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = if (isBottomPref) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!isBottomPref && (options.showComments || options.showLike)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (options.showComments) {
                        Icon(
                            Icons.AutoMirrored.Filled.Comment,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.size(14.dp))
                    }
                    if (options.showLike) {
                        Icon(
                            Icons.Filled.FavoriteBorder,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            PlaybackProgressBar(
                progress = 0.38f,
                onProgressChange = {},
                onProgressChangeFinished = {},
                style = if (isBottomPref) ProgressBarStyle.SPLIT_MARKER else ProgressBarStyle.CAPSULE,
                activeColor = MaterialTheme.colorScheme.primary,
                inactiveColor = MaterialTheme.colorScheme.surfaceVariant,
                fluid = false,
                canvasHeight = if (isBottomPref) 44.dp else 36.dp,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("1:41", style = MaterialTheme.typography.labelSmall)
                Text("4:18", style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.height(10.dp))
            TransportPreview(isBottomPref = isBottomPref, options = options)
            if (isBottomPref) UtilityPreview(options)
        }
    }
}

@Composable
private fun LyricsPreview() {
    Column(
        modifier = Modifier.fillMaxWidth().height(210.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("And you don't seem to understand", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("A shame, you seemed an honest man", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "And all the fears you hold so dear",
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text("Will turn to whisper in your ear", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "And you know what they say might hurt you",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PlayerTopBarPreview(isBottomPref: Boolean, options: PlayerPreviewOptions) {
    Row(
        modifier = Modifier.fillMaxWidth().height(38.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (options.showBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(20.dp))
        } else {
            Spacer(Modifier.size(20.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!isBottomPref && options.showSleepTimer) {
                Icon(Icons.Filled.Bedtime, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            if (!isBottomPref && options.showLyrics) {
                Icon(Icons.Filled.Lyrics, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            if (!isBottomPref && options.showQueue) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun UtilityPreview(options: PlayerPreviewOptions) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        if (options.showShuffle) Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(19.dp))
        if (options.showLyrics) Icon(Icons.Filled.Lyrics, contentDescription = null, modifier = Modifier.size(19.dp))
        if (options.showSleepTimer) Icon(Icons.Filled.Bedtime, contentDescription = null, modifier = Modifier.size(19.dp))
        if (options.showQueue) Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, modifier = Modifier.size(19.dp))
        if (options.showComments) Icon(Icons.AutoMirrored.Filled.Comment, contentDescription = null, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun TransportPreview(isBottomPref: Boolean, options: PlayerPreviewOptions) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isBottomPref && options.showLike) {
            Icon(Icons.Filled.FavoriteBorder, contentDescription = null)
        } else if (options.showShuffle) {
            Icon(Icons.Filled.Shuffle, contentDescription = null)
        } else {
            Spacer(Modifier.size(24.dp))
        }
        Icon(Icons.Filled.SkipPrevious, contentDescription = null)
        Surface(
            modifier = Modifier.size(if (isBottomPref) 62.dp else 66.dp),
            shape = if (isBottomPref) RoundedCornerShape(19.dp) else CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(30.dp))
            }
        }
        Icon(Icons.Filled.SkipNext, contentDescription = null)
        if (options.showRepeat) {
            Icon(Icons.Filled.Repeat, contentDescription = null)
        } else {
            Spacer(Modifier.size(24.dp))
        }
    }
}

@Composable
private fun PlayerCustomizationDialog(
    layout: DefaultPlayerLayout,
    options: PlayerPreviewOptions,
    onOptionsChange: (PlayerPreviewOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Customize player") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                PreviewSwitch("Show back button", options.showBack) {
                    onOptionsChange(options.copy(showBack = it))
                }
                PreviewSwitch("Show sleep timer", options.showSleepTimer) {
                    onOptionsChange(options.copy(showSleepTimer = it))
                }
                PreviewSwitch("Show lyrics button", options.showLyrics) {
                    onOptionsChange(options.copy(showLyrics = it))
                }
                PreviewSwitch("Show queue button", options.showQueue) {
                    onOptionsChange(options.copy(showQueue = it))
                }
                PreviewSwitch("Show comments button", options.showComments) {
                    onOptionsChange(options.copy(showComments = it))
                }
                PreviewSwitch("Show shuffle button", options.showShuffle) {
                    onOptionsChange(options.copy(showShuffle = it))
                }
                PreviewSwitch("Show repeat button", options.showRepeat) {
                    onOptionsChange(options.copy(showRepeat = it))
                }
                PreviewSwitch("Show like button", options.showLike) {
                    onOptionsChange(options.copy(showLike = it))
                }
                if (layout == DefaultPlayerLayout.BOTTOM_PREF) {
                    PreviewSwitch("Auto artwork fallback", options.showBottomPrefAutoArtworkFallback) {
                        onOptionsChange(options.copy(showBottomPrefAutoArtworkFallback = it))
                    }
                }
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun PreviewSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private val DefaultPlayerLayout.label: String
    get() = when (this) {
        DefaultPlayerLayout.CLASSIC -> "Default"
        DefaultPlayerLayout.BOTTOM_PREF -> "Bottom Preferred"
    }

@Preview(showBackground = true)
@Composable
private fun PlayerLayoutPreview_Classic_Preview() {
    InamiTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            PlayerLayoutPreview(
                layout = DefaultPlayerLayout.CLASSIC,
                options = PlayerPreviewOptions(
                    showBack = true,
                    showSleepTimer = true,
                    showLyrics = true,
                    showQueue = true,
                    showShuffle = true,
                    showRepeat = true,
                    showLike = true,
                    showComments = true,
                    showBottomPrefAutoArtworkFallback = true,
                ),
                onLongPress = {}
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PlayerLayoutPreview_BottomPref_Preview() {
    InamiTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            PlayerLayoutPreview(
                layout = DefaultPlayerLayout.BOTTOM_PREF,
                options = PlayerPreviewOptions(
                    showBack = true,
                    showSleepTimer = true,
                    showLyrics = true,
                    showQueue = true,
                    showShuffle = true,
                    showRepeat = true,
                    showLike = true,
                    showComments = true,
                    showBottomPrefAutoArtworkFallback = true,
                ),
                onLongPress = {}
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PlayerPresetScreen_Preview() {
    InamiTheme {
        PlayerPresetScreen(
            settings = AppSettings(),
            onApply = { _, _ -> }
        )
    }
}

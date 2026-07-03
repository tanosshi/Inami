package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.feature.player.PlayerViewModel
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerTopBarStyle
import com.tanos.inami.model.PlayerCustomAction

private enum class PlayerLookSection(val title: String, val hint: String) {
    TOP_BAR("Top bar", "Back, actions and overflow"),
    ARTWORK("Album cover", "Artwork and lyrics behaviour"),
    TRACK_INFO("Track details", "Title, artist, comments and like"),
    PROGRESS("Progress bar", "Style and movement"),
    CONTROLS("Player controls", "Shuffle, transport and repeat"),
    BOTTOM("Bottom actions", "Layout and utility actions"),
}

@Composable
fun PlayerLookRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenProgressStyles: () -> Unit = {},
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
    var undoSnapshot by remember { mutableStateOf<AppSettings?>(null) }
    fun rememberUndo() { undoSnapshot = settings }
    PlayerLookScreen(
        settings = settings,
        songTitle = playerState.currentSong?.title ?: "The Disappearance",
        songArtist = playerState.currentSong?.artist ?: "Hatsune Miku",
        artworkUri = playerState.currentSong?.artworkUri,
        contentPadding = contentPadding,
        onOpenProgressStyles = onOpenProgressStyles,
        canUndo = undoSnapshot != null,
        onUndo = {
            undoSnapshot?.let(settingsViewModel::restorePlayerLook)
            undoSnapshot = null
        },
        onTopBarStyleChange = { rememberUndo(); settingsViewModel.setPlayerTopBarStyle(it) },
        onActionPositionChange = { action, position -> rememberUndo(); settingsViewModel.setPlayerActionPosition(action, position) },
        onMoveAction = { action, direction -> rememberUndo(); settingsViewModel.movePlayerAction(action, direction) },
        onArtworkTapLyricsChange = { rememberUndo(); settingsViewModel.setPlayerArtworkTapShowsLyrics(it) },
        onAlwaysLyricsChange = { rememberUndo(); settingsViewModel.setPlayerAlwaysShowLyrics(it) },
        onCenterTrackInfoChange = { rememberUndo(); settingsViewModel.setPlayerCenterTrackInfo(it) },
        onPlayCornerRadiusChange = { rememberUndo(); settingsViewModel.setPlayerPlayButtonCornerRadiusDp(it) },
        onPlayWideChange = { rememberUndo(); settingsViewModel.setPlayerPlayButtonWide(it) },
        onPlayAnimateRadiusChange = { rememberUndo(); settingsViewModel.setPlayerPlayButtonAnimateRadius(it) },
        onPlayPlayingRadiusChange = { rememberUndo(); settingsViewModel.setPlayerPlayButtonPlayingRadiusDp(it) },
        onOneLineLyricChange = { rememberUndo(); settingsViewModel.setPlayerShowOneLineLyric(it) },
        onFloatingCardChange = { rememberUndo(); settingsViewModel.setPlayerFloatingCard(it) },
        onShowSeparatorChange = { rememberUndo(); settingsViewModel.setPlayerShowSectionSeparator(it) },
        onLayoutChange = { rememberUndo(); settingsViewModel.setDefaultPlayerLayout(it) },
        onBackChange = { rememberUndo(); settingsViewModel.setPlayerTopShowBack(it) },
        onFallbackChange = { rememberUndo(); settingsViewModel.setPlayerBottomPrefAutoArtworkFallback(it) },
        modifier = modifier,
    )
}

@Composable
private fun PlayerLookScreen(
    settings: AppSettings,
    songTitle: String,
    songArtist: String,
    artworkUri: String?,
    onOpenProgressStyles: () -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onTopBarStyleChange: (PlayerTopBarStyle) -> Unit,
    onActionPositionChange: (PlayerCustomAction, PlayerActionPosition) -> Unit,
    onMoveAction: (PlayerCustomAction, Int) -> Unit,
    onArtworkTapLyricsChange: (Boolean) -> Unit,
    onAlwaysLyricsChange: (Boolean) -> Unit,
    onCenterTrackInfoChange: (Boolean) -> Unit,
    onPlayCornerRadiusChange: (Int) -> Unit,
    onPlayWideChange: (Boolean) -> Unit,
    onPlayAnimateRadiusChange: (Boolean) -> Unit,
    onPlayPlayingRadiusChange: (Int) -> Unit,
    onOneLineLyricChange: (Boolean) -> Unit,
    onFloatingCardChange: (Boolean) -> Unit,
    onShowSeparatorChange: (Boolean) -> Unit,
    onLayoutChange: (DefaultPlayerLayout) -> Unit,
    onBackChange: (Boolean) -> Unit,
    onFallbackChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    var selected by remember { mutableStateOf(PlayerLookSection.TOP_BAR) }
    var collapsed by remember { mutableStateOf(false) }
    var dragAmount by remember { mutableFloatStateOf(0f) }
    val sheetOffset by animateDpAsState(if (collapsed) 292.dp else 0.dp, label = "playerLookSheet")

    fun select(section: PlayerLookSection) {
        if (section == PlayerLookSection.PROGRESS) onOpenProgressStyles()
        else {
            selected = section
            collapsed = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(contentPadding)
            .background(MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Tap any part of the player to change it",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = onUndo, enabled = canUndo) { Text("Undo") }
            }
            PlayerLookPreview(
                settings = settings,
                songTitle = songTitle,
                songArtist = songArtist,
                artworkUri = artworkUri,
                selected = selected,
                onSelect = ::select,
                modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
            )
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(340.dp)
                .offset(y = sheetOffset)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .pointerInput(collapsed) {
                    detectVerticalDragGestures(
                        onDragStart = { dragAmount = 0f },
                        onVerticalDrag = { change, amount ->
                            change.consume()
                            dragAmount += amount
                        },
                        onDragEnd = {
                            collapsed = when {
                                dragAmount > 45f -> true
                                dragAmount < -35f -> false
                                else -> collapsed
                            }
                        },
                    )
                }
                .clickable(enabled = collapsed) { collapsed = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            shadowElevation = 12.dp,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .padding(top = 10.dp, bottom = 8.dp)
                        .width(42.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .45f)),
                )
                Text(
                    selected.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    selected.hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(top = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    when (selected) {
                        PlayerLookSection.TOP_BAR -> {
                            ChoiceRow(
                                title = "Top actions",
                                choices = listOf("Icons", "Three dots", "Collapsible"),
                                selected = when (settings.playerTopBarStyle) {
                                    PlayerTopBarStyle.ACTIONS -> 0
                                    PlayerTopBarStyle.OVERFLOW -> 1
                                    PlayerTopBarStyle.COLLAPSIBLE -> 2
                                },
                            ) {
                                onTopBarStyleChange(
                                    when (it) {
                                        0 -> PlayerTopBarStyle.ACTIONS
                                        1 -> PlayerTopBarStyle.OVERFLOW
                                        else -> PlayerTopBarStyle.COLLAPSIBLE
                                    },
                                )
                            }
                            LookSwitch("Back button", settings.playerTopShowBack, onBackChange)
                            Text("Actions placed in the top bar use this presentation.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        PlayerLookSection.ARTWORK -> {
                            LookSwitch("Show one-line lyric above title", settings.playerShowOneLineLyric, onOneLineLyricChange)
                            LookSwitch("Tap cover to show lyrics", settings.playerArtworkTapShowsLyrics, onArtworkTapLyricsChange)
                            LookSwitch("Always start with lyrics", settings.playerAlwaysShowLyrics, onAlwaysLyricsChange)
                            LookSwitch("Use artwork when lyrics are missing", settings.playerBottomPrefAutoArtworkFallback, onFallbackChange)
                        }
                        PlayerLookSection.TRACK_INFO -> {
                            LookSwitch("Center title and artist", settings.playerCenterTrackInfo, onCenterTrackInfoChange)
                            LookSwitch("Section separator", settings.playerShowSectionSeparator, onShowSeparatorChange)
                            ActionPlacementRow(PlayerCustomAction.LIKE, settings.playerLikePosition, onActionPositionChange, onMoveAction)
                            ActionPlacementRow(PlayerCustomAction.COMMENTS, settings.playerCommentsPosition, onActionPositionChange, onMoveAction)
                            ActionPlacementRow(PlayerCustomAction.LYRICS, settings.playerLyricsPosition, onActionPositionChange, onMoveAction)
                        }
                        PlayerLookSection.CONTROLS -> {
                            Text("Play button corner radius: ${settings.playerPlayButtonCornerRadiusDp} dp", style = MaterialTheme.typography.labelLarge)
                            Slider(
                                value = settings.playerPlayButtonCornerRadiusDp.toFloat(),
                                onValueChange = { onPlayCornerRadiusChange(it.toInt()) },
                                valueRange = 0f..36f,
                                steps = 35,
                            )
                            LookSwitch("Floating draggable card", settings.playerFloatingCard, onFloatingCardChange)
                            LookSwitch("Wide play button", settings.playerPlayButtonWide, onPlayWideChange)
                            LookSwitch("Animate radius when playing", settings.playerPlayButtonAnimateRadius, onPlayAnimateRadiusChange)
                            if (settings.playerPlayButtonAnimateRadius) {
                                Text("Playing corner radius: ${settings.playerPlayButtonPlayingRadiusDp} dp", style = MaterialTheme.typography.labelLarge)
                                Slider(
                                    value = settings.playerPlayButtonPlayingRadiusDp.toFloat(),
                                    onValueChange = { onPlayPlayingRadiusChange(it.toInt()) },
                                    valueRange = 0f..36f,
                                    steps = 35,
                                )
                            }
                            ActionPlacementRow(PlayerCustomAction.SHUFFLE, settings.playerShufflePosition, onActionPositionChange, onMoveAction)
                            ActionPlacementRow(PlayerCustomAction.REPEAT, settings.playerRepeatPosition, onActionPositionChange, onMoveAction)
                            ActionPlacementRow(PlayerCustomAction.LIKE, settings.playerLikePosition, onActionPositionChange, onMoveAction)
                        }
                        PlayerLookSection.BOTTOM -> {
                            ChoiceRow(
                                title = "Player layout",
                                choices = listOf("Classic", "Bottom preferred"),
                                selected = if (settings.defaultPlayerLayout == DefaultPlayerLayout.CLASSIC) 0 else 1,
                            ) { onLayoutChange(if (it == 0) DefaultPlayerLayout.CLASSIC else DefaultPlayerLayout.BOTTOM_PREF) }
                            Text("Place every action", style = MaterialTheme.typography.titleSmall)
                            PlayerCustomAction.entries.forEach { action ->
                                ActionPlacementRow(action, settings.positionOf(action), onActionPositionChange, onMoveAction)
                            }
                        }
                        PlayerLookSection.PROGRESS -> Unit
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun PlayerLookPreview(
    settings: AppSettings,
    songTitle: String,
    songArtist: String,
    artworkUri: String?,
    selected: PlayerLookSection,
    onSelect: (PlayerLookSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bottom = settings.defaultPlayerLayout == DefaultPlayerLayout.BOTTOM_PREF
    Surface(
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(26.dp)),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(horizontal = 17.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PreviewSection(PlayerLookSection.TOP_BAR, selected, onSelect) {
                Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (settings.playerTopShowBack) Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(20.dp))
                    Spacer(Modifier.weight(1f))
                    when (settings.playerTopBarStyle) {
                        PlayerTopBarStyle.OVERFLOW -> Icon(Icons.Filled.MoreHoriz, "More player actions")
                        PlayerTopBarStyle.COLLAPSIBLE -> Icon(Icons.Filled.ChevronLeft, "Expand player actions")
                        PlayerTopBarStyle.ACTIONS -> settings.actionsAt(PlayerActionPosition.TOP_BAR).forEach {
                            PreviewIcon(it.previewIcon())
                        }
                    }
                }
            }
            PreviewSection(PlayerLookSection.ARTWORK, selected, onSelect) {
                if (settings.playerAlwaysShowLyrics || bottom) {
                    Column(
                        Modifier.fillMaxWidth().height(155.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("And you don't seem to understand", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        Text("A shame, you seemed an honest man", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text("And all the fears you hold so dear", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        ArtworkImage(
                            model = artworkUri,
                            contentDescription = "Current album cover",
                            modifier = Modifier.size(155.dp).aspectRatio(1f),
                            shape = RoundedCornerShape(18.dp),
                        )
                    }
                }
            }
            PreviewSection(PlayerLookSection.TRACK_INFO, selected, onSelect) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    settings.actionsAt(PlayerActionPosition.TRACK_INFO_START).forEach { PreviewIcon(it.previewIcon()) }
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = if (settings.playerCenterTrackInfo) Alignment.CenterHorizontally else Alignment.Start,
                    ) {
                        Text(songTitle, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = if (settings.playerCenterTrackInfo) TextAlign.Center else TextAlign.Start)
                        Text(songArtist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, textAlign = if (settings.playerCenterTrackInfo) TextAlign.Center else TextAlign.Start)
                    }
                    settings.actionsAt(PlayerActionPosition.TRACK_INFO).forEach { PreviewIcon(it.previewIcon()) }
                }
                if (settings.playerShowSectionSeparator) HorizontalDivider(Modifier.padding(top = 5.dp))
            }
            PreviewSection(PlayerLookSection.PROGRESS, selected, onSelect) {
                PlaybackProgressBar(
                    progress = .38f,
                    onProgressChange = {},
                    onProgressChangeFinished = {},
                    style = settings.progressBarStyle,
                    activeColor = MaterialTheme.colorScheme.primary,
                    inactiveColor = MaterialTheme.colorScheme.surfaceVariant,
                    fluid = settings.fluidProgressEnabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("1:41", style = MaterialTheme.typography.labelSmall)
                    Text("4:18", style = MaterialTheme.typography.labelSmall)
                }
            }
            PreviewSection(PlayerLookSection.CONTROLS, selected, onSelect) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    settings.actionsAt(PlayerActionPosition.TRANSPORT_START).firstOrNull()?.let { PreviewIcon(it.previewIcon()) }
                    PreviewIcon(Icons.Filled.SkipPrevious)
                    val previewRadius = settings.playerPlayButtonCornerRadiusDp.coerceIn(0, 36) / 36f * 24f
                    Surface(Modifier.size(48.dp), shape = RoundedCornerShape(previewRadius.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Pause, null) }
                    }
                    PreviewIcon(Icons.Filled.SkipNext)
                    settings.actionsAt(PlayerActionPosition.TRANSPORT_END).firstOrNull()?.let { PreviewIcon(it.previewIcon()) }
                }
            }
            PreviewSection(PlayerLookSection.BOTTOM, selected, onSelect) {
                Row(Modifier.fillMaxWidth().height(30.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    val bottomActions = settings.actionsAt(PlayerActionPosition.BOTTOM)
                    if (bottomActions.isNotEmpty()) {
                        bottomActions.forEach { PreviewIcon(it.previewIcon()) }
                        Icon(Icons.Filled.MoreHoriz, null, Modifier.size(19.dp))
                    } else Text("Tap to choose the bottom-style layout", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PreviewSection(section: PlayerLookSection, selected: PlayerLookSection, onSelect: (PlayerLookSection) -> Unit, content: @Composable () -> Unit) {
    val color by animateColorAsState(if (selected == section) MaterialTheme.colorScheme.primary else Color.Transparent, label = "section")
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.5.dp, color, RoundedCornerShape(12.dp)).clickable { onSelect(section) }.padding(5.dp),
    ) { Column(Modifier.fillMaxWidth()) { content() } }
}

@Composable
private fun PreviewIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Icon(icon, null, Modifier.padding(horizontal = 4.dp).size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun LookSwitch(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onCheckedChange(!checked) }.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ChoiceRow(title: String, choices: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEachIndexed { index, label ->
                Surface(
                    modifier = Modifier.weight(1f).clickable { onSelect(index) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected == index) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                ) { Text(label, Modifier.padding(10.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

@Composable
private fun ActionPlacementRow(
    action: PlayerCustomAction,
    position: PlayerActionPosition,
    onPositionChange: (PlayerCustomAction, PlayerActionPosition) -> Unit,
    onMoveAction: (PlayerCustomAction, Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(action.label(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        IconButton(onClick = { onMoveAction(action, -1) }, enabled = position.supportsOrdering()) {
            Icon(Icons.Filled.ChevronLeft, contentDescription = "Move ${action.label()} left")
        }
        IconButton(onClick = { onMoveAction(action, 1) }, enabled = position.supportsOrdering()) {
            Icon(Icons.Filled.ChevronRight, contentDescription = "Move ${action.label()} right")
        }
        Box {
            OutlinedButton(onClick = { expanded = true }) { Text(position.label()) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                PlayerActionPosition.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label()) },
                        onClick = {
                            expanded = false
                            onPositionChange(action, option)
                        },
                    )
                }
            }
        }
    }
}

private fun PlayerActionPosition.supportsOrdering(): Boolean = when (this) {
    PlayerActionPosition.TOP_BAR,
    PlayerActionPosition.TRACK_INFO_START,
    PlayerActionPosition.TRACK_INFO,
    PlayerActionPosition.BOTTOM,
    -> true
    else -> false
}

private fun PlayerActionPosition.label(): String = when (this) {
    PlayerActionPosition.HIDDEN -> "Hidden"
    PlayerActionPosition.TOP_BAR -> "Top"
    PlayerActionPosition.TRACK_INFO_START -> "Left of title"
    PlayerActionPosition.TRACK_INFO -> "Right of title"
    PlayerActionPosition.TRANSPORT_START -> "Left control"
    PlayerActionPosition.TRANSPORT_END -> "Right control"
    PlayerActionPosition.BOTTOM -> "Bottom"
}

private fun PlayerCustomAction.label(): String = when (this) {
    PlayerCustomAction.LIKE -> "Like"
    PlayerCustomAction.SLEEP_TIMER -> "Sleep timer"
    PlayerCustomAction.LYRICS -> "Lyrics"
    PlayerCustomAction.QUEUE -> "Queue"
    PlayerCustomAction.SHUFFLE -> "Shuffle"
    PlayerCustomAction.REPEAT -> "Repeat"
    PlayerCustomAction.COMMENTS -> "Comments"
}

private fun PlayerCustomAction.previewIcon() = when (this) {
    PlayerCustomAction.LIKE -> Icons.Filled.FavoriteBorder
    PlayerCustomAction.SLEEP_TIMER -> Icons.Filled.Bedtime
    PlayerCustomAction.LYRICS -> Icons.Filled.Lyrics
    PlayerCustomAction.QUEUE -> Icons.AutoMirrored.Filled.QueueMusic
    PlayerCustomAction.SHUFFLE -> Icons.Filled.Shuffle
    PlayerCustomAction.REPEAT -> Icons.Filled.Repeat
    PlayerCustomAction.COMMENTS -> Icons.AutoMirrored.Filled.Comment
}

private fun AppSettings.positionOf(action: PlayerCustomAction): PlayerActionPosition = when (action) {
    PlayerCustomAction.LIKE -> playerLikePosition
    PlayerCustomAction.SLEEP_TIMER -> playerSleepTimerPosition
    PlayerCustomAction.LYRICS -> playerLyricsPosition
    PlayerCustomAction.QUEUE -> playerQueuePosition
    PlayerCustomAction.SHUFFLE -> playerShufflePosition
    PlayerCustomAction.REPEAT -> playerRepeatPosition
    PlayerCustomAction.COMMENTS -> playerCommentsPosition
}

private fun AppSettings.actionsAt(position: PlayerActionPosition): List<PlayerCustomAction> =
    playerActionOrder.filter { positionOf(it) == position && isActionEnabled(it) }

private fun AppSettings.isActionEnabled(action: PlayerCustomAction): Boolean = when (action) {
    PlayerCustomAction.LIKE -> playerShowLike
    PlayerCustomAction.SLEEP_TIMER -> playerTopShowSleepTimer
    PlayerCustomAction.LYRICS -> playerTopShowLyrics && playerShowLyrics
    PlayerCustomAction.QUEUE -> playerTopShowQueue
    PlayerCustomAction.SHUFFLE -> playerShowShuffle
    PlayerCustomAction.REPEAT -> playerShowRepeat
    PlayerCustomAction.COMMENTS -> playerCommentButtonEnabled
}

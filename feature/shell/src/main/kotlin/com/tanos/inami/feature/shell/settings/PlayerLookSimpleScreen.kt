@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Interests
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.connectedButtonShapes
import com.tanos.inami.designsystem.theme.partTopShape
import com.tanos.inami.feature.player.PlayerLookPreviewHost
import com.tanos.inami.feature.player.PreviewSong
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.PlayerLookPreset
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.SavedPlayerLook
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.toPlayerLook
import com.tanos.inami.model.withPlayerLook
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val WideBreakpoint = 600.dp
private val WidePanelMax = 480.dp
private const val WidePanelShare = 0.52f
private val ShortHeight = 700.dp

private val PreviewMinHeight = 160.dp
private val PreviewMaxWidth = 280.dp
private val WidePortraitPreviewMax = 460.dp
private val TopicContentHeight = 288.dp
private val ShortTopicContentHeight = 224.dp

private const val StillSettleMillis = 220L
private const val StillScale = 0.3f

internal const val CustomLookKey = "custom"

internal fun presetLookKey(preset: PlayerLookPreset): String = "preset:${preset.name}"

internal fun savedLookKey(saved: SavedPlayerLook): String = "saved:${saved.id}"

private fun ActiveLook.choiceKey(): String = preset?.let(::presetLookKey) ?: saved?.let(::savedLookKey) ?: CustomLookKey

internal enum class LookKind { CUSTOM, SAVED, BUILT_IN }

internal data class LookChoice(
    val key: String,
    val label: String,
    val kind: LookKind,
    val look: PlayerLookSnapshot,
    val preset: PlayerLookPreset? = null,
    val saved: SavedPlayerLook? = null,
)

/** A rendered still and the look it was drawn from; a null bitmap means the render failed. */
internal class LookStill(val look: PlayerLookSnapshot, val bitmap: ImageBitmap?)

internal enum class SimpleTopic { LOOK, COVER, STYLE, EXTRAS }

@Composable
internal fun PlayerLookSimpleScreen(
    look: PlayerLookSnapshot,
    active: ActiveLook,
    canUndo: Boolean,
    canRedo: Boolean,
    presets: List<PlayerLookPreset>,
    savedLooks: List<SavedPlayerLook>,
    customLook: PlayerLookSnapshot?,
    settings: AppSettings,
    song: PreviewSong?,
    onEdit: ((PlayerLookSnapshot) -> PlayerLookSnapshot) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onApplyPreset: (PlayerLookPreset) -> Unit,
    onApplySaved: (SavedPlayerLook) -> Unit,
    onApplyCustom: (PlayerLookSnapshot) -> Unit,
    onSaveCurrent: (String) -> Unit,
    onOpenAdvanced: () -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    initialTopic: Int = 0,
    onTopicChange: (Int) -> Unit = {},
) {
    val haptic = LocalHapticController.current
    var topic by rememberSaveable {
        mutableStateOf(SimpleTopic.entries[initialTopic.coerceIn(0, SimpleTopic.entries.lastIndex)])
    }
    var savePrompt by rememberSaveable { mutableStateOf(false) }
    var chosenKey by rememberSaveable { mutableStateOf(active.choiceKey()) }
    LaunchedEffect(active) { if (!active.isCustom) chosenKey = active.choiceKey() }

    val builtIn = remember(presets, settings) {
        presets.map { preset ->
            LookChoice(
                key = presetLookKey(preset),
                label = preset.title,
                kind = LookKind.BUILT_IN,
                look = preset.applyTo(settings).toPlayerLook(),
                preset = preset,
            )
        }
    }
    val saved = remember(savedLooks) {
        savedLooks.map { entry ->
            LookChoice(key = savedLookKey(entry), label = entry.name, kind = LookKind.SAVED, look = entry.look, saved = entry)
        }
    }
    val customChoice = (if (chosenKey == CustomLookKey) look else customLook)?.let {
        LookChoice(key = CustomLookKey, label = stringResource(R.string.settings_custom), kind = LookKind.CUSTOM, look = it)
    }
    val choices = remember(customChoice, saved, builtIn) { listOfNotNull(customChoice) + saved + builtIn }
    val chosen = choices.firstOrNull { it.key == chosenKey }
    val edited = chosen != null && chosen.kind != LookKind.CUSTOM && chosen.look != look
    val lookName = when {
        chosen == null -> active.name()
        chosen.kind == LookKind.CUSTOM -> stringResource(R.string.settings_custom_look)
        else -> chosen.label
    }

    fun selectLook(choice: LookChoice) {
        if (choice.key == chosenKey && choice.look == look) return
        haptic.pillTabSwitch()
        chosenKey = choice.key
        when (choice.kind) {
            LookKind.BUILT_IN -> choice.preset?.let(onApplyPreset)
            LookKind.SAVED -> choice.saved?.let(onApplySaved)
            LookKind.CUSTOM -> if (choice.look != look) onApplyCustom(choice.look)
        }
    }

    fun selectTopic(next: SimpleTopic) {
        if (next == topic) return
        topic = next
        onTopicChange(next.ordinal)
    }

    val thumbs = remember { mutableStateMapOf<String, LookStill>() }
    val latestChoices by rememberUpdatedState(choices)
    val pendingStill by remember {
        derivedStateOf { latestChoices.firstOrNull { thumbs[it.key]?.look != it.look } }
    }
    LaunchedEffect(choices) {
        val keys = choices.mapTo(HashSet()) { it.key }
        thumbs.keys.retainAll(keys)
    }
    val stillShape = playerReferenceSize()
    LaunchedEffect(song, stillShape) { thumbs.clear() }

    val vendor = look.uiPreset != UiPreset.DEFAULT
    val expressive = !vendor && look.playerStyle.isExpressive
    val lyricsFirst = !vendor && !expressive &&
        (look.defaultPlayerLayout == DefaultPlayerLayout.BOTTOM_PREF || look.playerAlwaysShowLyrics)
    val coverTopic = if (expressive) TopicLabel(stringResource(R.string.settings_layout), Icons.Rounded.Dashboard) else if (lyricsFirst) TopicLabel(stringResource(R.string.shell_lyrics), Icons.Rounded.Lyrics) else TopicLabel(stringResource(R.string.settings_cover), Icons.Rounded.Album)
    val topicLabels = remember(coverTopic) {
        listOf(
            TopicLabel("Look", Icons.Rounded.Palette),
            coverTopic,
            TopicLabel("Style", Icons.Rounded.Interests),
            TopicLabel("Extras", Icons.Rounded.ToggleOn),
        )
    }

    // The looks are previews themselves, so their tab takes the room of the large one.
    val motion = InamiMotion.current
    val expansion = remember { Animatable(if (topic == SimpleTopic.LOOK) 1f else 0f) }
    LaunchedEffect(topic) { expansion.animateTo(if (topic == SimpleTopic.LOOK) 1f else 0f, motion.spatial()) }
    val previewShown by remember {
        derivedStateOf { topic != SimpleTopic.LOOK || expansion.isRunning || expansion.value != 1f }
    }

    Box(modifier.fillMaxSize().padding(contentPadding)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val windowWidth = maxWidth
            val windowHeight = maxHeight
            val wide = windowWidth >= WideBreakpoint
            val short = windowHeight < ShortHeight
            val metrics = if (short) SimpleMetrics.Short else SimpleMetrics.Regular
            val landscapePlayer = playerReferenceSize().isLandscape
            val previewMaxWidth = when {
                landscapePlayer -> Dp.Unspecified
                wide -> WidePortraitPreviewMax
                else -> PreviewMaxWidth
            }
            val preview: @Composable (Modifier) -> Unit = { previewModifier ->
                Box(previewModifier, contentAlignment = Alignment.Center) {
                    if (song != null) {
                        LookPreview(
                            look = look,
                            settings = settings,
                            song = song,
                            modifier = Modifier.fillMaxHeight().widthIn(max = previewMaxWidth),
                        )
                    }
                }
            }
            val panel: @Composable (Modifier) -> Unit = { panelModifier ->
                SimplePanel(
                    topic = topic,
                    labels = topicLabels,
                    metrics = metrics,
                    saved = active.saved != null,
                    onTopic = ::selectTopic,
                    onSave = { savePrompt = true },
                    onDone = {
                        haptic.successPulse()
                        onDone()
                    },
                    modifier = panelModifier,
                ) { shown ->
                    when (shown) {
                        SimpleTopic.LOOK -> LookTopic(
                            choices = choices,
                            chosenKey = chosenKey,
                            thumbs = thumbs,
                            compact = short,
                            onSelect = ::selectLook,
                        )

                        SimpleTopic.COVER -> OptionGroups(
                            groups = coverGroups(look, song?.artworkUri, song?.palette, onEdit),
                            compact = short,
                        )

                        SimpleTopic.STYLE -> OptionGroups(
                            groups = styleGroups(look, onEdit),
                            compact = short,
                            footer = { AdvancedHint(onOpenAdvanced) },
                        )

                        SimpleTopic.EXTRAS -> ExtrasTopic(
                            look = look,
                            compact = short,
                            onEdit = onEdit,
                            onOpenAdvanced = onOpenAdvanced,
                        )
                    }
                }
            }

            Column(Modifier.fillMaxSize()) {
                SimpleTopBar(
                    lookName = lookName,
                    edited = edited,
                    canUndo = canUndo,
                    canRedo = canRedo,
                    height = metrics.topBarHeight,
                    onBack = onBack,
                    onUndo = {
                        haptic.quickClick()
                        onUndo()
                    },
                    onRedo = {
                        haptic.quickClick()
                        onRedo()
                    },
                    onAdvanced = {
                        haptic.quickClick()
                        onOpenAdvanced()
                    },
                )
                if (wide) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp, top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        preview(Modifier.weight(1f).fillMaxHeight())
                        Surface(
                            modifier = Modifier.width(minOf(WidePanelMax, windowWidth * WidePanelShare)).fillMaxHeight(),
                            shape = cardShape(32.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            panel(Modifier.fillMaxSize())
                        }
                    }
                } else {
                    val panelHeight = minOf(
                        metrics.panelHeight,
                        windowHeight - metrics.topBarHeight - PreviewMinHeight,
                    ).coerceAtLeast(metrics.panelChrome + 120.dp)
                    val fullHeight = windowHeight - metrics.topBarHeight
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        if (previewShown) {
                            preview(
                                Modifier
                                    .fillMaxWidth()
                                    .height((fullHeight - panelHeight).coerceAtLeast(0.dp))
                                    .padding(horizontal = 20.dp, vertical = 8.dp),
                            )
                        }
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .layout { measurable, constraints ->
                                    val height = lerp(panelHeight, fullHeight, expansion.value).roundToPx().coerceIn(0, constraints.maxHeight)
                                    val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                                    layout(placeable.width, height) { placeable.place(0, 0) }
                                },
                            shape = partTopShape(CornerPart.SHEET, 28.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            panel(Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }

        if (topic == SimpleTopic.LOOK && song != null) {
            pendingStill?.let { choice ->
                key(choice.key) {
                    Box(Modifier.size(1.dp)) {
                        LookStillRenderer(
                            choice = choice,
                            settings = settings,
                            song = song,
                            onRendered = { bitmap -> thumbs[choice.key] = LookStill(choice.look, bitmap) },
                        )
                    }
                }
            }
        }
    }

    if (savePrompt) {
        LookNameDialog(
            title = stringResource(R.string.settings_save_as_a_preset),
            intro = stringResource(R.string.settings_it_joins_your_looks_ready_to_come),
            icon = Icons.Rounded.BookmarkAdd,
            initial = active.saved?.name ?: if (edited || chosen?.kind == LookKind.CUSTOM) stringResource(R.string.settings_my_look) else lookName,
            takenNames = savedLooks.map { it.name },
            replaceAllowed = true,
            confirmLabel = stringResource(R.string.settings_save),
            onConfirm = { name ->
                haptic.successPulse()
                onSaveCurrent(name)
                savePrompt = false
            },
            onDismiss = { savePrompt = false },
        )
    }
}

internal data class TopicLabel(val label: String, val icon: ImageVector)

private data class SimpleMetrics(
    val topBarHeight: Dp,
    val switcherHeight: Dp,
    val buttonHeight: Dp,
    val contentHeight: Dp,
) {
    val panelChrome: Dp get() = switcherHeight + buttonHeight + 16.dp + 8.dp + 32.dp
    val panelHeight: Dp get() = panelChrome + contentHeight

    companion object {
        val Regular = SimpleMetrics(
            topBarHeight = 64.dp,
            switcherHeight = 48.dp,
            buttonHeight = ButtonDefaults.MediumContainerHeight,
            contentHeight = TopicContentHeight,
        )
        val Short = SimpleMetrics(
            topBarHeight = 56.dp,
            switcherHeight = 40.dp,
            buttonHeight = ButtonDefaults.MinHeight,
            contentHeight = ShortTopicContentHeight,
        )
    }
}

@Composable
private fun SimpleTopBar(
    lookName: String,
    edited: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    height: Dp,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onAdvanced: () -> Unit,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val overlineColor by animateColorAsState(
        if (edited) colors.tertiary else colors.onSurfaceVariant,
        motion.effects(),
        label = "simpleOverline",
    )
    Row(
        modifier = Modifier.fillMaxWidth().height(height).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_back_to_the_editor_choice))
        }
        Column(
            modifier = Modifier.weight(1f).padding(start = 4.dp, end = 4.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                if (edited) stringResource(R.string.settings_simple_look_edited) else stringResource(R.string.settings_simple_look),
                style = MaterialTheme.typography.labelMedium,
                color = overlineColor,
                maxLines = 1,
            )
            AnimatedContent(
                targetState = lookName,
                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                label = "simpleLookName",
            ) { name ->
                Text(
                    name,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onUndo, enabled = canUndo, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.settings_undo))
        }
        IconButton(onClick = onRedo, enabled = canRedo, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = stringResource(R.string.settings_redo))
        }
        FilledTonalIconButton(onClick = onAdvanced, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.settings_open_the_advanced_editor))
        }
    }
}

@Composable
private fun SimplePanel(
    topic: SimpleTopic,
    labels: List<TopicLabel>,
    metrics: SimpleMetrics,
    saved: Boolean,
    onTopic: (SimpleTopic) -> Unit,
    onSave: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (SimpleTopic) -> Unit,
) {
    val motion = InamiMotion.current
    Column(modifier) {
        TopicSwitcher(
            selected = topic,
            labels = labels,
            height = metrics.switcherHeight,
            onSelect = onTopic,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
        )
        Box(Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp)) {
            AnimatedContent(
                targetState = topic,
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    val enter = slideInHorizontally(motion.spatial<IntOffset>()) { width -> if (forward) width / 5 else -width / 5 } +
                        fadeIn(motion.effects())
                    val exit = slideOutHorizontally(motion.fastSpatial<IntOffset>()) { width -> if (forward) -width / 5 else width / 5 } +
                        fadeOut(motion.fastEffects())
                    // The panel animates its own height; a second size animation lags behind it and spills over the tabs.
                    enter togetherWith exit using null
                },
                label = "simpleTopic",
                modifier = Modifier.fillMaxSize(),
            ) { shown -> content(shown) }
        }
        SimpleFooter(
            saved = saved,
            height = metrics.buttonHeight,
            onSave = onSave,
            onDone = onDone,
        )
    }
}

/**
 * A connected button group switches the open topic. The selected button squares off, fills, and shows its icon,
 * so the choice never rests on colour alone.
 */
@Composable
private fun TopicSwitcher(
    selected: SimpleTopic,
    labels: List<TopicLabel>,
    height: Dp,
    onSelect: (SimpleTopic) -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val labelSize = MaterialTheme.typography.labelLarge.fontSize
    Row(
        modifier = modifier.fillMaxWidth().widthIn(max = 560.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        SimpleTopic.entries.forEachIndexed { index, topic ->
            val checked = topic == selected
            val entry = labels[index]
            ToggleButton(
                checked = checked,
                onCheckedChange = {
                    if (!checked) {
                        haptic.pillTabSwitch()
                        onSelect(topic)
                    }
                },
                shapes = connectedButtonShapes(index, SimpleTopic.entries.lastIndex),
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = height)
                    .semantics {
                        role = Role.Tab
                        this.selected = checked
                    },
            ) {
                AnimatedVisibility(
                    visible = checked,
                    enter = expandHorizontally(motion.fastSpatial()) + fadeIn(motion.fastEffects()),
                    exit = shrinkHorizontally(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
                ) {
                    Row {
                        Icon(entry.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                }
                Text(
                    entry.label,
                    style = if (checked) {
                        MaterialTheme.typography.labelLargeEmphasized
                    } else {
                        MaterialTheme.typography.labelLarge
                    },
                    maxLines = 1,
                    softWrap = false,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = labelSize),
                )
            }
        }
    }
}

@Composable
private fun SimpleFooter(
    saved: Boolean,
    height: Dp,
    onSave: () -> Unit,
    onDone: () -> Unit,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalButton(
            onClick = {
                haptic.quickClick()
                onSave()
            },
            enabled = !saved,
            shapes = buttonShapesFor(height),
            contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
            modifier = Modifier.weight(1f).heightIn(min = height),
        ) {
            AnimatedContent(
                targetState = saved,
                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                label = "simpleSaved",
            ) { isSaved ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (isSaved) Icons.Rounded.Check else Icons.Rounded.BookmarkAdd,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)),
                    )
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(
                        if (isSaved) stringResource(R.string.settings_saved) else stringResource(R.string.settings_save_look),
                        style = ButtonDefaults.textStyleFor(height),
                        maxLines = 1,
                    )
                }
            }
        }
        Button(
            onClick = onDone,
            shapes = buttonShapesFor(height),
            contentPadding = ButtonDefaults.contentPaddingFor(height),
            modifier = Modifier.weight(1f).heightIn(min = height),
        ) {
            Text(stringResource(R.string.shell_done), style = ButtonDefaults.textStyleFor(height), maxLines = 1)
        }
    }
}

@Composable
internal fun LookPreview(
    look: PlayerLookSnapshot,
    settings: AppSettings,
    song: PreviewSong,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
) {
    PreviewFrame(
        look = look,
        settings = settings.withPlayerLook(look),
        song = song,
        playing = playing,
        outline = null,
        zoom = false,
        onTarget = {},
        modifier = modifier,
    )
}

@Composable
private fun LookStillContent(
    look: PlayerLookSnapshot,
    settings: AppSettings,
    song: PreviewSong,
    reference: DpSize,
) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        if (look.uiPreset == UiPreset.DEFAULT) {
            PlayerLookPreviewHost(
                look = look,
                song = song,
                playing = true,
                onTarget = {},
                availableHeightDp = reference.height.value,
                landscape = reference.isLandscape,
                animationSpeed = settings.animationSpeed,
                ambienceInPlayer = settings.ambienceInPlayer,
                progressBarStateStyles = settings.progressBarStateStyles,
            )
        } else {
            VendorPlayerPreview(
                settings = settings.withPlayerLook(look),
                song = song,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Renders one look from the real player into a bitmap, one look at a time, so the grid shows real stills
 * without composing every player at once.
 */
@Composable
private fun LookStillRenderer(
    choice: LookChoice,
    settings: AppSettings,
    song: PreviewSong,
    onRendered: (ImageBitmap?) -> Unit,
) {
    val layer = rememberGraphicsLayer()
    val reference = playerReferenceSize()
    Box(
        modifier = Modifier
            .requiredSize(reference)
            .graphicsLayer { alpha = 0f }
            .drawWithContent {
                // Recorded at tile scale: a full-size still per look costs ~10 MB, this one about 1 MB.
                val stillSize = IntSize(
                    (size.width * StillScale).roundToInt().coerceAtLeast(1),
                    (size.height * StillScale).roundToInt().coerceAtLeast(1),
                )
                layer.record(stillSize) {
                    scale(StillScale, StillScale, pivot = Offset.Zero) { this@drawWithContent.drawContent() }
                }
                drawLayer(layer)
            },
    ) {
        LookStillContent(look = choice.look, settings = settings, song = song, reference = reference)
    }
    LaunchedEffect(choice.key, choice.look, song, reference) {
        withFrameNanos {}
        delay(StillSettleMillis)
        withFrameNanos {}
        onRendered(layer.toImageBitmapOrNull())
    }
}

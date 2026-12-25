package com.tanos.inami.feature.widget.studio

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.feature.widget.data.WidgetStudioState
import com.tanos.inami.feature.widget.glance.WidgetReceivers
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetFamily
import com.tanos.inami.feature.widget.model.WidgetPresets
import com.tanos.inami.feature.widget.model.WidgetStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LayoutChooserScreen(
    viewModel: WidgetStudioViewModel,
    appWidgetId: Int,
    studio: WidgetStudioState,
    snapshot: NowPlayingSnapshot,
    onDone: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val widgetFamily = remember(appWidgetId) { WidgetReceivers.familyOf(context, appWidgetId) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val applying by viewModel.applying.collectAsStateWithLifecycle()
    val previewSnapshot = snapshot.takeIf { it.hasMedia } ?: viewModel.previewSnapshot()
    val all = remember(studio.presets) { studio.presets + WidgetPresets.all }
    val current = studio.instances[appWidgetId]
    val selectedId = picked ?: current?.let { applied -> all.firstOrNull { it.sameLook(applied) }?.id }
    val selected = all.firstOrNull { it.id == selectedId }

    Scaffold(
        topBar = { InamiTopBar(title = "Pick a look", subtitle = "For your ${widgetFamily.label.lowercase()} widget") },
        bottomBar = {
            ChooserBar(
                appliedName = selected?.displayName() ?: current?.displayName(),
                applying = applying,
                onCustomize = { viewModel.customizeWidget(appWidgetId) },
                onDone = {
                    haptic.successPulse()
                    viewModel.finishChooser(onDone)
                },
            )
        },
    ) { padding ->
        LookGrid(
            looks = all,
            own = widgetFamily,
            selectedId = selectedId,
            snapshot = previewSnapshot,
            viewModel = viewModel,
            contentPadding = PaddingValues(
                start = PagePadding,
                end = PagePadding,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
        ) { style ->
            picked = style.id
            viewModel.applyToWidget(appWidgetId, style)
        }
    }
}

/** Every look as a card, one size at a time, starting with the size the widget has. */
@Composable
internal fun LookGrid(
    looks: List<WidgetStyle>,
    own: WidgetFamily,
    selectedId: String?,
    snapshot: NowPlayingSnapshot,
    viewModel: WidgetStudioViewModel,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onPick: (WidgetStyle) -> Unit,
) {
    val haptic = LocalHapticController.current
    var family by rememberSaveable { mutableStateOf(own) }
    val shownLooks = remember(looks, family) { looks.filter { it.layout.family == family } }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(LOOK_MIN_WIDTH),
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "filter", span = { GridItemSpan(maxLineSpan) }) {
            FamilyFilter(family, own) { chosen ->
                haptic.quickClick()
                family = chosen
            }
        }
        item(key = "caption", span = { GridItemSpan(maxLineSpan) }) {
            AnimatedContent(family, transitionSpec = InamiMotion.current.crossfade(), label = "caption") { shown ->
                Text(
                    if (shown == own) "Made for this widget" else "Made for ${shown.label.lowercase()} widgets, rearranged to fit yours",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp),
                )
            }
        }
        items(shownLooks, key = { it.id }, span = { style -> GridItemSpan(if (style.layout.family == WidgetFamily.SQUARE) 1 else maxLineSpan) }) { style ->
            LookCard(style, snapshot, viewModel, selected = style.id == selectedId, modifier = Modifier.animateItem()) {
                haptic.quickClick()
                onPick(style)
            }
        }
    }
}

/** Connected button group: one size at a time, so the grid never mixes shapes the widget can't take. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FamilyFilter(selected: WidgetFamily, own: WidgetFamily, onSelect: (WidgetFamily) -> Unit) {
    val families = WidgetFamily.entries
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        families.forEachIndexed { index, family ->
            ToggleButton(
                checked = family == selected,
                onCheckedChange = { onSelect(family) },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    families.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                modifier = Modifier
                    .weight(1f)
                    .semantics { if (family == own) contentDescription = "${family.label}, this widget's size" },
            ) {
                Text(family.label, maxLines = 1, style = if (family == own) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LookCard(
    style: WidgetStyle,
    snapshot: NowPlayingSnapshot,
    viewModel: WidgetStudioViewModel,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        when {
            pressed -> PRESSED_CORNER
            selected -> SELECTED_CORNER
            else -> RESTING_CORNER
        },
        motion.spatial(),
        label = "corner",
    )
    val anchorCorner by animateDpAsState(if (selected && !pressed) ANCHOR_CORNER else corner, motion.spatial(), label = "anchor")
    val container by animateColorAsState(if (selected) colors.secondaryContainer else colors.surfaceContainer, motion.effects(), label = "container")
    val content by animateColorAsState(if (selected) colors.onSecondaryContainer else colors.onSurface, motion.effects(), label = "content")
    Surface(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(topStart = corner, topEnd = corner, bottomEnd = anchorCorner, bottomStart = corner),
        color = container,
        contentColor = content,
        interactionSource = interaction,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(CARD_PADDING)) {
            WidgetPreview(style, snapshot, style.layout.family.typicalSize(), viewModel.artwork, Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(
                        style.displayName(),
                        style = if (selected) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        style.layout.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                AnimatedVisibility(
                    visible = selected,
                    enter = scaleIn(motion.fastSpatial()) + fadeIn(motion.fastEffects()),
                    exit = scaleOut(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
                ) {
                    Box(
                        Modifier
                            .padding(start = 8.dp)
                            .size(32.dp)
                            .semantics { contentDescription = "On your widget" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(shape = CircleShape, color = colors.primary, modifier = Modifier.size(32.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChooserBar(appliedName: String?, applying: Boolean, onCustomize: () -> Unit, onDone: () -> Unit) {
    val motion = InamiMotion.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp)) {
            AnimatedContent(appliedName, transitionSpec = motion.crossfade(), label = "applied") { name ->
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        if (name == null) "Nothing picked yet" else "On your widget",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        name ?: "Tap a look to try it on your home screen",
                        style = if (name == null) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onCustomize, modifier = Modifier.weight(1f).height(BAR_BUTTON_HEIGHT), shapes = ButtonDefaults.shapes()) {
                    Text("Customize")
                }
                Button(
                    onClick = onDone,
                    modifier = Modifier.weight(1f).height(BAR_BUTTON_HEIGHT),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    AnimatedContent(applying, transitionSpec = motion.crossfade(), label = "done") { busy ->
                        if (busy) {
                            LoadingIndicator(Modifier.size(28.dp).semantics { contentDescription = "Saving your pick" })
                        } else {
                            Text("Done", style = MaterialTheme.typography.labelLargeEmphasized)
                        }
                    }
                }
            }
        }
    }
}

internal fun WidgetStyle.sameLook(other: WidgetStyle): Boolean =
    copy(id = "", name = "", updatedAt = 0L) == other.copy(id = "", name = "", updatedAt = 0L)

private val LOOK_MIN_WIDTH = 150.dp
private val CARD_PADDING = 12.dp
private val RESTING_CORNER = 20.dp
private val SELECTED_CORNER = 32.dp
private val PRESSED_CORNER = 12.dp
private val ANCHOR_CORNER = 8.dp
private val BAR_BUTTON_HEIGHT = 56.dp

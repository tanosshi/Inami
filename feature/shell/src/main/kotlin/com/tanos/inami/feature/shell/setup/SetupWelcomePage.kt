package com.tanos.inami.feature.shell.setup

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.graphics.shapes.RoundedPolygon
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.delayedBy
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardCorner
import com.tanos.inami.feature.shell.R
import com.tanos.inami.provider.ui.LocalProviders
import java.time.LocalTime
import kotlinx.coroutines.launch

/** What the welcome page can show on its stage. Which of the two last ones is there depends on the build. */
private enum class WelcomeSight(
    val icon: ImageVector,
    val shape: RoundedPolygon,
    @StringRes val title: Int,
    @StringRes val caption: Int,
) {
    LYRICS(Icons.Rounded.Lyrics, MaterialShapes.Cookie4Sided, R.string.setup_welcome_lyrics, R.string.setup_welcome_lyrics_caption),
    EQUALIZER(Icons.Rounded.Equalizer, MaterialShapes.Sunny, R.string.setup_welcome_equalizer, R.string.setup_welcome_equalizer_caption),
    HEADPHONES(Icons.Rounded.Headphones, MaterialShapes.Clover4Leaf, R.string.setup_welcome_usb, R.string.setup_welcome_usb_caption),
    ONLINE(Icons.Rounded.TravelExplore, MaterialShapes.Cookie7Sided, R.string.setup_welcome_online, R.string.setup_welcome_online_caption),
    LIBRARY(Icons.Rounded.LibraryMusic, MaterialShapes.Cookie7Sided, R.string.setup_welcome_library, R.string.setup_welcome_library_caption),
}

private val MinCollage = 232.dp
private val MinCollageSideways = 184.dp
private val MaxCollage = 512.dp
private val CollageGap = 8.dp

/** Height the words need at the standard font size, so the collage gets what is left. */
private val WordsHeight = 264.dp

@Composable
internal fun SetupWelcomePage(modifier: Modifier = Modifier) {
    val lastSight = if (LocalProviders.current.hasProviders) WelcomeSight.ONLINE else WelcomeSight.LIBRARY
    var sight by rememberSaveable { mutableStateOf<WelcomeSight?>(null) }
    val scrollState = rememberScrollState()
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val pageHeight = maxHeight
        if (maxWidth > maxHeight) {
            Row(
                modifier = Modifier
                    .widthIn(max = MaxCollage + SetupContentMaxWidth)
                    .fillMaxWidth()
                    .setupScrollEdges(scrollState)
                    .verticalScroll(scrollState)
                    .heightIn(min = pageHeight)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WelcomeCollage(sight, lastSight, (pageHeight - 24.dp).coerceIn(MinCollageSideways, MaxCollage)) { sight = it }
                WelcomeWords(sight, Modifier.weight(1f))
            }
        } else {
            val words = WordsHeight * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val collage = minOf(maxWidth - 48.dp, pageHeight - words).coerceIn(MinCollage, MaxCollage)
            Column(
                modifier = Modifier
                    .widthIn(max = SetupContentMaxWidth)
                    .fillMaxWidth()
                    .setupScrollEdges(scrollState)
                    .verticalScroll(scrollState)
                    .heightIn(min = pageHeight)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                // On a tall tablet the two would drift apart.
                verticalArrangement = if (pageHeight - words - collage > 160.dp) {
                    Arrangement.spacedBy(40.dp, Alignment.CenterVertically)
                } else {
                    Arrangement.SpaceBetween
                },
            ) {
                WelcomeCollage(sight, lastSight, collage) { sight = it }
                WelcomeWords(sight, Modifier.fillMaxWidth().padding(top = 20.dp))
            }
        }
    }
}

/**
 * A stage of three by three cells, with four shapes around it that each put one thing Inami does on it.
 * Tapping the shown one again, or the stage after the last one, brings the greeting back.
 */
@Composable
private fun WelcomeCollage(
    sight: WelcomeSight?,
    lastSight: WelcomeSight,
    size: Dp,
    onShow: (WelcomeSight?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val cell = (size - CollageGap * 3) / 4
    val step = cell + CollageGap
    val entrance = rememberCollageEntrance(pieces = 5)
    fun toggle(picked: WelcomeSight) {
        haptic.pillTabSwitch()
        onShow(picked.takeIf { it != sight })
    }

    Box(Modifier.size(size).selectableGroup()) {
        WelcomeStage(
            sight = sight,
            onNext = {
                haptic.pillTabSwitch()
                onShow(
                    when (sight) {
                        null -> WelcomeSight.LYRICS
                        WelcomeSight.LYRICS -> WelcomeSight.EQUALIZER
                        WelcomeSight.EQUALIZER -> WelcomeSight.HEADPHONES
                        WelcomeSight.HEADPHONES -> lastSight
                        else -> null
                    },
                )
            },
            modifier = Modifier.size(step * 3 - CollageGap).popIn(entrance[0]),
        )
        WelcomeTile(
            sight = WelcomeSight.EQUALIZER,
            selected = sight == WelcomeSight.EQUALIZER,
            corner = cell / 2,
            selectedCorner = cardCorner(20.dp),
            container = colors.tertiaryContainer,
            content = colors.onTertiaryContainer,
            onClick = { toggle(WelcomeSight.EQUALIZER) },
            modifier = Modifier.offset(x = step * 3).size(cell, step * 2 - CollageGap).popIn(entrance[1]),
        )
        WelcomeTile(
            sight = WelcomeSight.HEADPHONES,
            selected = sight == WelcomeSight.HEADPHONES,
            corner = cardCorner(20.dp),
            selectedCorner = cell / 2,
            container = colors.secondaryContainer,
            content = colors.onSecondaryContainer,
            onClick = { toggle(WelcomeSight.HEADPHONES) },
            modifier = Modifier.offset(x = step * 3, y = step * 2).size(cell).popIn(entrance[2]),
        )
        WelcomeTile(
            sight = WelcomeSight.LYRICS,
            selected = sight == WelcomeSight.LYRICS,
            corner = cell / 2,
            selectedCorner = cardCorner(20.dp),
            container = colors.secondaryContainer,
            content = colors.onSecondaryContainer,
            onClick = { toggle(WelcomeSight.LYRICS) },
            modifier = Modifier.offset(y = step * 3).size(cell).popIn(entrance[3]),
        )
        WelcomeTile(
            sight = lastSight,
            selected = sight == lastSight,
            corner = cell / 2,
            selectedCorner = cardCorner(20.dp),
            container = colors.surfaceContainerHighest,
            content = colors.onSurface,
            onClick = { toggle(lastSight) },
            showTitle = true,
            modifier = Modifier.offset(x = step, y = step * 3).size(step * 3 - CollageGap, cell).popIn(entrance[4]),
        )
    }
}

@Composable
private fun WelcomeStage(sight: WelcomeSight?, onNext: () -> Unit, modifier: Modifier = Modifier) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (sight == null) colors.primaryContainer else colors.primary,
        motion.effects(),
        label = "stageContainer",
    )
    val shape = sight?.shape ?: MaterialShapes.Cookie12Sided
    val slot = remember { MorphSlot(shape) }
    LaunchedEffect(shape) {
        if (slot.to === shape) return@LaunchedEffect
        slot.from = slot.to
        slot.to = shape
        if (motion.enabled) {
            slot.progress.snapTo(0f)
            slot.progress.animateTo(1f, motion.spatial())
        } else {
            slot.progress.snapTo(1f)
        }
    }
    Box(
        modifier
            .drawBehind { drawPath(slot.path(size.minDimension), container) }
            .clickable(interactionSource = null, indication = null, onClick = onNext)
            // The shapes around it offer the same things by name.
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = sight,
            transitionSpec = {
                (scaleIn(motion.spatial(), initialScale = 0.6f) + fadeIn(motion.effects())) togetherWith
                    (scaleOut(motion.fastSpatial(), targetScale = 0.6f) + fadeOut(motion.fastEffects()))
            },
            contentAlignment = Alignment.Center,
            label = "stageIcon",
        ) { shown ->
            BoxWithConstraints(contentAlignment = Alignment.Center) {
                val iconSize = minOf(maxWidth, maxHeight) * 0.44f
                if (shown == null) {
                    Icon(painterResource(R.drawable.ic_inami_note), null, Modifier.size(iconSize), tint = colors.onPrimaryContainer)
                } else {
                    Icon(shown.icon, null, Modifier.size(iconSize), tint = colors.onPrimary)
                }
            }
        }
    }
}

@Composable
private fun WelcomeTile(
    sight: WelcomeSight,
    selected: Boolean,
    corner: Dp,
    selectedCorner: Dp,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showTitle: Boolean = false,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val title = stringResource(sight.title)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val radius = animateDpAsState(
        targetValue = when {
            pressed -> (corner + selectedCorner) / 2
            selected -> selectedCorner
            else -> corner
        },
        animationSpec = motion.fastSpatial(),
        label = "tileCorner",
    )
    val background by animateColorAsState(if (selected) colors.primary else container, motion.effects(), label = "tileContainer")
    val tint by animateColorAsState(if (selected) colors.onPrimary else content, motion.effects(), label = "tileContent")
    Row(
        modifier = modifier
            .graphicsLayer {
                shape = RoundedCornerShape(radius.value.coerceAtLeast(0.dp))
                clip = true
            }
            .background(background)
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = ripple(),
                role = Role.RadioButton,
                onClick = onClick,
            )
            .semantics { if (!showTitle) contentDescription = title }
            .padding(horizontal = if (showTitle) 12.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(sight.icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
        if (showTitle) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun WelcomeWords(sight: WelcomeSight?, modifier: Modifier = Modifier) {
    val greeting = remember {
        when (LocalTime.now().hour) {
            in 5..11 -> R.string.setup_good_morning
            in 12..17 -> R.string.setup_good_afternoon
            in 18..22 -> R.string.setup_good_evening
            else -> R.string.setup_hello_night_owl
        }
    }
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(modifier) {
        Text(stringResource(greeting), style = type.titleMediumEmphasized, color = colors.primary)
        Spacer(Modifier.height(4.dp))
        Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
            Text(stringResource(R.string.setup_welcome_to), style = type.headlineLarge)
            Text(stringResource(R.string.setup_welcome_inami), style = type.displayLargeEmphasized, maxLines = 1)
        }
        Spacer(Modifier.height(8.dp))
        AnimatedContent(
            targetState = sight?.caption ?: R.string.setup_welcome_caption,
            transitionSpec = motion.crossfade(),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            label = "welcomeCaption",
        ) { caption ->
            // As tall for every caption, or the page would move under the finger.
            Text(
                text = stringResource(caption),
                style = type.bodyLarge,
                color = colors.onSurfaceVariant,
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** One value from 0 to 1 per piece, each a little later than the one before. It plays only the first time the page is seen. */
@Composable
private fun rememberCollageEntrance(pieces: Int): List<Animatable<Float, *>> {
    val motion = InamiMotion.current
    var played by rememberSaveable { mutableStateOf(false) }
    val values = remember { List(pieces) { Animatable(if (played || !motion.enabled) 1f else 0f) } }
    LaunchedEffect(Unit) {
        played = true
        values.forEachIndexed { index, value ->
            if (value.value < 1f) launch { value.animateTo(1f, motion.spatial<Float>().delayedBy(ENTRANCE_START_MS + index * ENTRANCE_STEP_MS)) }
        }
    }
    return values
}

private fun Modifier.popIn(progress: Animatable<Float, *>): Modifier = graphicsLayer {
    val value = progress.value.coerceAtLeast(0f)
    scaleX = value
    scaleY = value
}

private const val ENTRANCE_START_MS = 80
private const val ENTRANCE_STEP_MS = 60

package com.tanos.inami.feature.shell.settings

import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.ResolvedThemePreset
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.ColorSource
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val ThemeModeSearchTitle = "Theme mode"
internal const val AccentColorSearchTitle = "Accent colour"

private val ThemeModeOptions = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)
private val AccentTileShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(20.dp)
private const val AccentGridColumns = 4
private const val HueTickDegrees = 15

private fun themeModeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> "System"
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
}

private fun themeModeIcon(mode: ThemeMode): ImageVector = when (mode) {
    ThemeMode.SYSTEM -> Icons.Filled.BrightnessAuto
    ThemeMode.LIGHT -> Icons.Filled.LightMode
    ThemeMode.DARK -> Icons.Filled.DarkMode
}

private fun themeModeDescription(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> "Follows your device's light and dark schedule."
    ThemeMode.LIGHT -> "Always uses bright surfaces."
    ThemeMode.DARK -> "Always uses dark surfaces, easier on the eyes at night."
}


@Composable
private fun PickerHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconContainer: Color,
    iconTint: Color,
) {
    val motion = InamiMotion.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AnimatedContent(
            targetState = icon,
            transitionSpec = {
                (fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial(), initialScale = 0.6f)) togetherWith
                    (fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.6f))
            },
            label = "pickerHeaderIcon",
        ) { target ->
            SettingsIconTile(target, iconContainer, iconTint)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun ThemeModeSelector(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(searchTargetModifier(ThemeModeSearchTitle)),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PickerHeader(
            icon = themeModeIcon(selected),
            title = ThemeModeSearchTitle,
            subtitle = themeModeDescription(selected),
            iconContainer = MaterialTheme.colorScheme.primaryContainer,
            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        InamiConnectedChoiceGroup(
            options = ThemeModeOptions,
            selected = selected,
            onSelect = onSelect,
            label = ::themeModeLabel,
            icon = ::themeModeIcon,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private class AccentTile(
    val key: String,
    val label: String,
    val presetId: ThemePresetId?,
    val palette: List<Color>,
    val pluginTheme: PluginThemeAccent? = null,
    val wallpaper: Boolean = false,
)

private fun ColorScheme.previewPalette(): List<Color> =
    listOf(primary, secondary, tertiary, primaryContainer)

private fun wallpaperPalette(dark: Boolean, context: Context): List<Color>? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).previewPalette()
    } else {
        null
    }

/** Without the wallpaper's colours this preset is Inami's own palette. */
private val ResolvedThemePreset.accentName: String get() = if (id == ThemePresetId.DYNAMIC) "Inami" else name

/**
 * The colours to pick from. While the album cover leads they show whenever nothing plays, so the wallpaper is one of them;
 * while the wallpaper leads, picking one takes over from it.
 */
@Composable
internal fun AccentPaletteGrid(
    source: ColorSource,
    restingSource: ColorSource,
    selectedPreset: ThemePresetId,
    customSeed: Long?,
    onSelectPreset: (ThemePresetId) -> Unit,
    onCustomSeedChange: (Long?) -> Unit,
    onSelectWallpaper: () -> Unit,
    pluginThemes: List<PluginThemeAccent> = emptyList(),
    onSelectPluginTheme: (PluginThemeAccent) -> Unit = {},
) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var showCustomSheet by rememberSaveable { mutableStateOf(false) }
    val presetTiles = remember(isDark, context) {
        ThemePresets.all.map { preset ->
            AccentTile(
                key = preset.id.name,
                label = preset.accentName,
                presetId = preset.id,
                palette = (if (isDark) preset.darkScheme else preset.lightScheme).previewPalette(),
            )
        }
    }
    val ownColour = restingSource == ColorSource.MY_COLOR
    val wallpaperTile = remember(isDark, context, source) {
        if (source != ColorSource.ALBUM_COVER) return@remember null
        wallpaperPalette(isDark, context)?.let { palette ->
            AccentTile(key = "wallpaper", label = "Wallpaper", presetId = null, palette = palette, wallpaper = true)
        }
    }
    val customPalette = remember(customSeed, isDark) {
        customSeed?.let { ThemePresets.schemeFromSeed(it, dark = isDark).previewPalette() }
    }
    val pluginTiles = remember(pluginThemes, isDark) {
        pluginThemes.map { accent ->
            AccentTile(
                key = accent.key,
                label = accent.name,
                presetId = null,
                palette = ThemePresets.schemeFromSeed(accent.seed, dark = isDark).previewPalette(),
                pluginTheme = accent,
            )
        }
    }
    val activePlugin = customSeed?.let { seed -> pluginThemes.firstOrNull { it.seed == seed } }
    val tiles = listOfNotNull(wallpaperTile) + presetTiles + pluginTiles + AccentTile(
        key = "custom",
        label = stringResource(R.string.settings_custom),
        presetId = null,
        palette = customPalette.orEmpty(),
    )
    val selectedLabel = if (activePlugin != null) {
        activePlugin.name
    } else if (customSeed != null) {
        stringResource(R.string.settings_custom_2, formatHex(customSeed))
    } else {
        presetTiles.firstOrNull { it.presetId == selectedPreset }?.label ?: stringResource(R.string.shell_inami)
    }
    val hint = when (source) {
        ColorSource.MY_COLOR -> selectedLabel
        ColorSource.WALLPAPER -> stringResource(R.string.settings_pick_one_to_use_it_instead_of)
        ColorSource.ALBUM_COVER -> stringResource(R.string.settings_while_nothing_plays, if (ownColour) selectedLabel else "Wallpaper")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(searchTargetModifier(AccentColorSearchTitle)),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PickerHeader(
            icon = Icons.Filled.Palette,
            title = AccentColorSearchTitle,
            subtitle = hint,
            iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
            iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
        )
        Column(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            tiles.chunked(AccentGridColumns).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    row.forEach { tile ->
                        val presetId = tile.presetId
                        val pluginTheme = tile.pluginTheme
                        val selected = if (tile.wallpaper) {
                            !ownColour
                        } else if (!ownColour) {
                            false
                        } else if (pluginTheme != null) {
                            activePlugin?.key == pluginTheme.key
                        } else if (presetId == null) {
                            customSeed != null && activePlugin == null
                        } else {
                            customSeed == null && presetId == selectedPreset
                        }
                        AccentTileButton(
                            label = tile.label,
                            selected = selected,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                haptic.quickClick()
                                if (tile.wallpaper) {
                                    if (!selected) onSelectWallpaper()
                                } else if (pluginTheme != null) {
                                    if (!selected) onSelectPluginTheme(pluginTheme)
                                } else if (presetId == null) {
                                    showCustomSheet = true
                                } else if (!selected) {
                                    onSelectPreset(presetId)
                                }
                            },
                        ) {
                            if (tile.palette.isNotEmpty()) {
                                PalettePreview(tile.palette)
                                when {
                                    tile.wallpaper -> TileBadge(Icons.Filled.Wallpaper)
                                    pluginTheme != null -> TileBadge(Icons.Filled.Extension)
                                    presetId == null -> TileBadge(Icons.Filled.Edit)
                                }
                            } else {
                                CustomGradientFill()
                            }
                        }
                    }
                    repeat(AccentGridColumns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    if (showCustomSheet) {
        CustomAccentSheet(
            initialColor = customSeed?.let { Color(it.toInt()) } ?: MaterialTheme.colorScheme.primary,
            isDark = isDark,
            canRemove = customSeed != null,
            onDismiss = { showCustomSheet = false },
            onApply = { seed ->
                haptic.successPulse()
                showCustomSheet = false
                onCustomSeedChange(seed)
            },
            onRemove = {
                haptic.quickClick()
                showCustomSheet = false
                onCustomSeedChange(null)
            },
        )
    }
}

@Composable
private fun AccentTileButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val motion = InamiMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = when {
            pressed -> 0.94f
            selected -> 1.04f
            else -> 1f
        },
        animationSpec = motion.fastSpatial(),
        label = "accentTileScale",
    )
    val elevation = animateDpAsState(
        targetValue = if (selected) 8.dp else 2.dp,
        animationSpec = motion.spatial(),
        label = "accentTileElevation",
    )
    val ringColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = motion.effects(),
        label = "accentTileRing",
    )
    val tileShape = AccentTileShape
    Column(
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    shadowElevation = elevation.value.toPx()
                    shape = tileShape
                    clip = true
                }
                .selectable(
                    selected = selected,
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.RadioButton,
                    onClick = onClick,
                )
                .semantics { contentDescription = label }
                .border(2.5.dp, ringColor, AccentTileShape),
            contentAlignment = Alignment.Center,
        ) {
            content()
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                enter = fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial()),
                exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial()),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .background(MaterialTheme.colorScheme.primary, badgeShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun PalettePreview(palette: List<Color>) {
    Canvas(Modifier.fillMaxSize()) {
        val half = Size(size.width / 2f, size.height / 2f)
        palette.take(4).forEachIndexed { index, color ->
            drawRect(
                color = color,
                topLeft = Offset((index % 2) * half.width, (index / 2) * half.height),
                size = half,
            )
        }
    }
}

private val RainbowStops = List(13) { index -> Color.hsv(index * 30f % 360f, 0.85f, 0.9f) }

@Composable
private fun CustomGradientFill() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.sweepGradient(RainbowStops)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.Colorize,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun BoxScope.TileBadge(icon: ImageVector) {
    Box(
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(6.dp)
            .size(20.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, badgeShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(12.dp),
        )
    }
}

private fun formatHex(argb: Long): String = "#%06X".format(argb.toInt() and 0xFFFFFF)

private fun Color.toSeed(): Long = toArgb().toLong() and 0xFFFFFFFFL

private fun Color.toHsl(): FloatArray {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val lightness = (max + min) / 2f
    val delta = max - min
    if (delta == 0f) return floatArrayOf(0f, 0f, lightness)
    val saturation = delta / (1f - abs(2f * lightness - 1f))
    val hue = when (max) {
        red -> 60f * (((green - blue) / delta) % 6f)
        green -> 60f * (((blue - red) / delta) + 2f)
        else -> 60f * (((red - green) / delta) + 4f)
    }
    return floatArrayOf((hue + 360f) % 360f, saturation.coerceIn(0f, 1f), lightness)
}

@Composable
private fun CustomAccentSheet(
    initialColor: Color,
    isDark: Boolean,
    canRemove: Boolean,
    onDismiss: () -> Unit,
    onApply: (Long) -> Unit,
    onRemove: () -> Unit,
) {
    val initialHsl = remember(initialColor) { initialColor.toHsl() }
    var hue by rememberSaveable { mutableFloatStateOf(initialHsl[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(initialHsl[1].coerceIn(0.2f, 1f)) }
    var lightness by rememberSaveable { mutableFloatStateOf(initialHsl[2].coerceIn(0.25f, 0.75f)) }
    val seedColor = Color.hsl(hue, saturation, lightness)
    val seed = seedColor.toSeed()
    val scheme = remember(seed, isDark) { ThemePresets.schemeFromSeed(seed, dark = isDark) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.settings_custom_accent), style = MaterialTheme.typography.headlineSmallEmphasized)
                Text(
                    text = stringResource(R.string.settings_inami_builds_the_palette_from_this_colour),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SchemePreview(scheme = scheme, seedColor = seedColor, hex = formatHex(seed))
            HueSlider(hue = hue, onHueChange = { hue = it })
            LabeledSlider(
                label = stringResource(R.string.settings_saturation),
                value = saturation,
                valueText = "${(saturation * 100).roundToInt()}%",
                range = 0.2f..1f,
                onValueChange = { saturation = it },
            )
            LabeledSlider(
                label = stringResource(R.string.settings_lightness),
                value = lightness,
                valueText = "${(lightness * 100).roundToInt()}%",
                range = 0.25f..0.75f,
                onValueChange = { lightness = it },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (canRemove) {
                    TextButton(onClick = onRemove, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_remove)) }
                }
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
                Button(onClick = { onApply(seed) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_apply)) }
            }
        }
    }
}

@Composable
private fun SchemePreview(scheme: ColorScheme, seedColor: Color, hex: String) {
    val tones = listOf(
        scheme.primary to scheme.onPrimary,
        scheme.secondary to scheme.onSecondary,
        scheme.tertiary to scheme.onTertiary,
        scheme.primaryContainer to scheme.onPrimaryContainer,
    )
    Surface(
        shape = cardShape(28.dp),
        color = scheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(28.dp)
                        .background(seedColor, CircleShape)
                        .border(2.dp, scheme.outlineVariant, CircleShape),
                )
                Text(hex, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(64.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                tones.forEachIndexed { index, (container, content) ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .background(
                                container,
                                when (index) {
                                    0 -> cardShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 4.dp, bottomEnd = 4.dp)
                                    tones.lastIndex -> cardShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 20.dp, bottomEnd = 20.dp)
                                    else -> cardShape(4.dp)
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(R.string.settings_aa), style = MaterialTheme.typography.titleMedium, color = content)
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
    }
}

@Composable
private fun HueSlider(hue: Float, onHueChange: (Float) -> Unit) {
    val haptic = LocalHapticController.current
    val currentHue by rememberUpdatedState(hue)
    val currentOnHueChange by rememberUpdatedState(onHueChange)
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_hue), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(
                "${hue.roundToInt()}°",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .semantics {
                    contentDescription = "Hue"
                    progressBarRangeInfo = ProgressBarRangeInfo(currentHue, 0f..360f)
                    setProgress { target ->
                        currentOnHueChange(target.coerceIn(0f, 359f))
                        true
                    }
                }
                .pointerInput(Unit) {
                    fun update(x: Float) {
                        val next = (x / size.width).coerceIn(0f, 1f) * 359f
                        if ((next / HueTickDegrees).toInt() != (currentHue / HueTickDegrees).toInt()) {
                            haptic.infiniteScrollTick()
                        }
                        currentOnHueChange(next)
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        update(down.position.x)
                        drag(down.id) { change ->
                            change.consume()
                            update(change.position.x)
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val thumbSize = 28.dp
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .background(Brush.horizontalGradient(RainbowStops), CircleShape),
            )
            Box(
                Modifier
                    .offset(x = (maxWidth - thumbSize) * (hue / 359f))
                    .size(thumbSize)
                    .graphicsLayer {
                        shadowElevation = 4.dp.toPx()
                        shape = CircleShape
                    }
                    .background(Color.hsv(hue, 0.85f, 0.9f), CircleShape)
                    .border(3.dp, Color.White, CircleShape),
            )
        }
    }
}

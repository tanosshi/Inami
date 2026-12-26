package com.tanos.inami.feature.widget.glance.ui

import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.text.Layout
import android.text.format.DateUtils
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AlignmentSpan
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.layout.wrapContentHeight
import androidx.glance.layout.wrapContentWidth
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.tanos.inami.feature.widget.R
import com.tanos.inami.feature.widget.model.ButtonEmphasis
import com.tanos.inami.feature.widget.model.ButtonShape
import com.tanos.inami.feature.widget.model.ControlsAlignment
import com.tanos.inami.feature.widget.model.ProgressStyle
import com.tanos.inami.feature.widget.sync.WidgetCommand
import com.tanos.inami.feature.widget.model.SpinSpeed
import com.tanos.inami.feature.widget.model.WidgetBackground
import com.tanos.inami.feature.widget.model.WidgetElement
import com.tanos.inami.feature.widget.model.WidgetFont
import com.tanos.inami.feature.widget.render.ShapeSpec
import com.tanos.inami.feature.widget.render.WidgetTones
import com.tanos.inami.feature.widget.render.polygonKey
import com.tanos.inami.feature.widget.render.spec
import com.tanos.inami.feature.widget.model.ArtShape

internal enum class TextRole { TITLE, BODY, CAPTION, LABEL }

internal typealias Tone = (WidgetTones) -> Int

internal val OnContainer: Tone = { it.onContainer }
internal val OnContainerVariant: Tone = { it.onContainerVariant }
internal val AccentTone: Tone = { it.accent }

internal sealed interface Fill {
    data class Corner(val radius: Dp) : Fill
    data class Segment(val start: Dp, val end: Dp, val width: Dp, val height: Dp) : Fill
    data class Polygon(val key: String, val width: Dp, val height: Dp) : Fill
}

private val isS: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

private fun roundDrawable(radius: Dp): Int = when {
    radius.value <= 2f -> R.drawable.widget_round_0
    radius.value <= 11f -> R.drawable.widget_round_8
    radius.value <= 19f -> R.drawable.widget_round_16
    radius.value <= 27f -> R.drawable.widget_round_24
    radius.value <= 40f -> R.drawable.widget_round_32
    else -> R.drawable.widget_round_pill
}

internal fun GlanceModifier.fill(scope: WidgetScope, fill: Fill, tone: Tone, alpha: Float = 1f): GlanceModifier =
    when (fill) {
        is Fill.Corner -> if (isS || fill.radius.value <= 2f) {
            background(scope.colors.provider(alpha, tone)).let { if (fill.radius.value > 0f) it.cornerRadius(fill.radius) else it }
        } else {
            background(ImageProvider(roundDrawable(fill.radius)), colorFilter = ColorFilter.tint(scope.colors.provider(1f, tone)))
        }
        is Fill.Segment -> maskBackground(
            scope, ShapeSpec.Corners(fill.start.value * scope.density, fill.end.value * scope.density), fill.width, fill.height, tone, alpha,
        )
        is Fill.Polygon -> maskBackground(scope, ShapeSpec.Polygon(fill.key), fill.width, fill.height, tone, alpha)
    }

private fun GlanceModifier.maskBackground(scope: WidgetScope, spec: ShapeSpec, width: Dp, height: Dp, tone: Tone, alpha: Float): GlanceModifier {
    val widthPx = scope.px(width, 360)
    val heightPx = scope.px(height, 360)
    if (alpha < 1f) {
        val color = ColorUtils.setAlphaComponent(tone(scope.tones), (alpha * 255).toInt().coerceIn(0, 255))
        return background(ImageProvider(scope.artwork.mask(spec, widthPx, heightPx, color)))
    }
    return background(ImageProvider(scope.artwork.mask(spec, widthPx, heightPx)), colorFilter = ColorFilter.tint(scope.colors.provider(1f, tone)))
}

internal fun WidgetScope.buttonFill(shape: ButtonShape, width: Dp, height: Dp): Fill {
    val small = min(width, height)
    return when (shape) {
        ButtonShape.CIRCLE -> Fill.Corner(small / 2)
        ButtonShape.SQUIRCLE -> Fill.Corner(small * 0.32f)
        ButtonShape.ROUNDED -> Fill.Corner(min(style.cornerRadiusDp.dp / 2, small / 2))
        ButtonShape.SQUARE -> Fill.Corner(4.dp)
        else -> Fill.Polygon(shape.polygonKey() ?: "CIRCLE", width, height)
    }
}

private fun WidgetScope.textSize(role: TextRole): Int = when (role) {
    TextRole.TITLE -> style.titleSizeSp
    TextRole.BODY -> style.bodySizeSp
    TextRole.CAPTION -> (style.bodySizeSp - 2).coerceAtLeast(9)
    TextRole.LABEL -> (style.bodySizeSp - 3).coerceAtLeast(9)
}

@Composable
internal fun WidgetScope.WText(
    text: String,
    role: TextRole,
    modifier: GlanceModifier = GlanceModifier,
    tone: Tone = if (role == TextRole.TITLE) OnContainer else OnContainerVariant,
    maxLines: Int = if (role == TextRole.TITLE) style.titleMaxLines else 1,
    sizeSp: Int = textSize(role),
    bold: Boolean = role == TextRole.TITLE && style.boldTitle || role == TextRole.LABEL,
    center: Boolean = style.centerText,
) {
    if (style.font.bundled) {
        val views = bundledText(text, tone, maxLines, sizeSp, bold, center)
        if (center) {
            Box(wrapped(modifier), contentAlignment = Alignment.Center) { AndroidRemoteViews(views, wrapped(GlanceModifier)) }
        } else {
            AndroidRemoteViews(views, wrapped(modifier))
        }
    } else {
        Text(
            text = text,
            modifier = modifier,
            maxLines = maxLines,
            style = TextStyle(
                color = colors.provider(role = tone),
                fontSize = sizeSp.sp,
                fontWeight = if (bold) FontWeight.Bold else if (role == TextRole.LABEL) FontWeight.Medium else FontWeight.Normal,
                textAlign = if (center) TextAlign.Center else TextAlign.Start,
                fontFamily = style.font.glanceFamily(),
            ),
        )
    }
}

private fun WidgetFont.glanceFamily(): FontFamily? = when (this) {
    WidgetFont.SANS -> FontFamily.SansSerif
    WidgetFont.SERIF -> FontFamily.Serif
    WidgetFont.MONO -> FontFamily.Monospace
    WidgetFont.CONDENSED -> FontFamily("sans-serif-condensed")
    else -> null
}

private fun WidgetFont.textLayout(bold: Boolean): Int = when (this) {
    WidgetFont.FIGTREE -> if (bold) R.layout.widget_text_figtree_bold else R.layout.widget_text_figtree
    WidgetFont.NUNITO_SANS -> if (bold) R.layout.widget_text_nunito_sans_bold else R.layout.widget_text_nunito_sans
    WidgetFont.INTER -> if (bold) R.layout.widget_text_inter_bold else R.layout.widget_text_inter
    else -> if (bold) R.layout.widget_text_google_sans_flex_bold else R.layout.widget_text_google_sans_flex
}

private fun WidgetFont.chronoLayout(): Int = when (this) {
    WidgetFont.SERIF -> R.layout.widget_chrono_serif
    WidgetFont.MONO -> R.layout.widget_chrono_mono
    WidgetFont.CONDENSED -> R.layout.widget_chrono_condensed
    WidgetFont.GOOGLE_SANS_FLEX -> R.layout.widget_chrono_google_sans_flex
    WidgetFont.FIGTREE -> R.layout.widget_chrono_figtree
    WidgetFont.NUNITO_SANS -> R.layout.widget_chrono_nunito_sans
    WidgetFont.INTER -> R.layout.widget_chrono_inter
    WidgetFont.SYSTEM, WidgetFont.SANS -> R.layout.widget_chrono_default
}

private fun WidgetScope.bundledText(text: String, tone: Tone, maxLines: Int, sizeSp: Int, bold: Boolean, center: Boolean): RemoteViews =
    RemoteViews(context.packageName, style.font.textLayout(bold)).apply {
        val content: CharSequence = if (center) {
            SpannableString(text).apply {
                setSpan(AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            }
        } else {
            text
        }
        setTextViewText(R.id.widget_text, content)
        setTextViewTextSize(R.id.widget_text, TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat())
        setInt(R.id.widget_text, "setMaxLines", maxLines.coerceAtLeast(1))
        setDayNightTextColor(this@bundledText, R.id.widget_text, tone)
    }

private fun RemoteViews.setDayNightTextColor(scope: WidgetScope, viewId: Int, tone: Tone) {
    if (isS) {
        setColorInt(viewId, "setTextColor", tone(scope.colors.day), tone(scope.colors.night))
    } else {
        setTextColor(viewId, tone(scope.tones))
    }
}

internal enum class TimeKind { ELAPSED, REMAINING, ELAPSED_OF_TOTAL, TOTAL }

/**
 * Song times as a platform Chronometer: the launcher ticks it every second while playing, so the
 * widget never has to be redrawn just to advance the clock.
 */
@Composable
internal fun WidgetScope.TimeText(kind: TimeKind, modifier: GlanceModifier = GlanceModifier, tone: Tone = OnContainerVariant, sizeSp: Int = textSize(TextRole.CAPTION)) {
    val duration = snapshot.durationMs
    if (kind == TimeKind.TOTAL || duration <= 0L) {
        WText(if (duration > 0L) formatTime(duration) else "--:--", TextRole.CAPTION, modifier, tone = tone, sizeSp = sizeSp, center = false)
        return
    }
    val now = SystemClock.elapsedRealtime()
    val position = snapshot.livePositionMs(now)
    val running = snapshot.isPlaying && !snapshot.isBuffering
    val views = RemoteViews(context.packageName, style.font.chronoLayout()).apply {
        when (kind) {
            TimeKind.REMAINING -> {
                setChronometer(R.id.widget_chrono, now + (duration - position), "-%s", running)
                setChronometerCountDown(R.id.widget_chrono, true)
            }
            TimeKind.ELAPSED_OF_TOTAL -> setChronometer(R.id.widget_chrono, now - position, "%s/" + formatTime(duration), running)
            else -> setChronometer(R.id.widget_chrono, now - position, "%s", running)
        }
        setTextViewTextSize(R.id.widget_chrono, TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat())
        setDayNightTextColor(this@TimeText, R.id.widget_chrono, tone)
    }
    AndroidRemoteViews(views, wrapped(modifier))
}

private fun wrapped(modifier: GlanceModifier): GlanceModifier =
    GlanceModifier.wrapContentWidth().wrapContentHeight().then(modifier)

internal fun formatTime(ms: Long): String = DateUtils.formatElapsedTime(ms / 1000)

@Composable
internal fun WidgetScope.Glyph(icon: Int, size: Dp, tone: Tone = OnContainer, modifier: GlanceModifier = GlanceModifier, description: String? = null, alpha: Float = 1f) {
    Image(
        provider = ImageProvider(icon),
        contentDescription = description,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(colors.provider(alpha, tone)),
    )
}

@Composable
internal fun WidgetScope.Control(
    icon: Int,
    action: Action?,
    size: Dp,
    description: String,
    modifier: GlanceModifier = GlanceModifier,
    width: Dp = size,
    primary: Boolean = false,
    plain: Boolean = false,
    shape: ButtonShape = style.buttonShape,
    iconScale: Float = 0.46f,
    active: Boolean = true,
    fill: Fill? = null,
) {
    val emphasis = if (plain) ButtonEmphasis.PLAIN else style.buttonEmphasis
    val (background, foreground, backgroundAlpha) = when (emphasis) {
        ButtonEmphasis.FILLED -> if (primary) Triple(AccentTone, { t: WidgetTones -> t.onAccent }, 1f) else Triple({ t: WidgetTones -> t.tonal }, { t: WidgetTones -> t.onTonal }, 1f)
        ButtonEmphasis.TONAL -> Triple({ t: WidgetTones -> t.tonal }, { t: WidgetTones -> t.onTonal }, 1f)
        ButtonEmphasis.SOFT -> Triple(OnContainer, OnContainer, 0.16f)
        ButtonEmphasis.PLAIN -> Triple(null, OnContainer, 0f)
    }
    val base = modifier.size(width, size).semantics { contentDescription = description }
    val filled = if (background != null) base.fill(this, fill ?: buttonFill(shape, width, size), background, backgroundAlpha) else base
    Box(modifier = filled.onTap(action), contentAlignment = Alignment.Center) {
        if (primary && snapshot.isBuffering) {
            CircularProgressIndicator(modifier = GlanceModifier.size(min(width, size) * 0.5f), color = colors.provider(role = foreground))
        } else {
            Glyph(icon, min(width, size) * iconScale, foreground, alpha = if (active) 1f else 0.45f)
        }
    }
}

@Composable
internal fun WidgetScope.PlayControl(size: Dp, modifier: GlanceModifier = GlanceModifier, width: Dp = size, shape: ButtonShape = style.buttonShape, plain: Boolean = false, primary: Boolean = true, iconScale: Float = 0.46f, fill: Fill? = null) {
    Control(playIcon, toggle(), size, playLabel, modifier, width, primary = primary, plain = plain, shape = shape, iconScale = iconScale, fill = fill)
}

@Composable
internal fun WidgetScope.LikeControl(size: Dp, plain: Boolean = true) {
    val icon = if (snapshot.liked) R.drawable.ic_widget_like_on else R.drawable.ic_widget_like
    Control(
        icon,
        command(WidgetCommand.LIKE).takeIf { snapshot.songId != null },
        size,
        if (snapshot.liked) "Remove from liked songs" else "Like",
        plain = plain,
        active = snapshot.songId != null,
    )
}

@Composable
internal fun WidgetScope.Art(
    width: Dp,
    height: Dp = width,
    modifier: GlanceModifier = GlanceModifier,
    shape: ArtShape = style.artShape,
    action: Action? = tap(style.artTapAction),
    spinnable: Boolean = style.layout.motion,
) {
    val widthPx = px(width)
    val heightPx = px(height)
    val bitmap = artwork.shaped(art, artKey, shape.spec(style.artCornerDp * density, widthPx.toFloat(), heightPx.toFloat()), widthPx, heightPx)
    SpinningImage(bitmap, width, height, modifier, action, spin = spinnable && style.spin)
}

@Composable
internal fun WidgetScope.SpinningImage(bitmap: Bitmap, width: Dp, height: Dp, modifier: GlanceModifier, action: Action?, spin: Boolean) {
    val sized = modifier.size(width, height).onTap(action)
    if (spin && !lean && snapshot.isPlaying) {
        val views = RemoteViews(context.packageName, style.spinSpeed.layout()).apply {
            setImageViewBitmap(R.id.spin_frame_a, bitmap)
            setImageViewBitmap(R.id.spin_frame_b, bitmap)
        }
        AndroidRemoteViews(views, sized)
    } else {
        Image(ImageProvider(bitmap), contentDescription = "Album art", modifier = sized, contentScale = ContentScale.Fit)
    }
}

private fun SpinSpeed.layout(): Int = when (this) {
    SpinSpeed.SLOW -> R.layout.widget_spin_slow
    SpinSpeed.NORMAL -> R.layout.widget_spin_normal
    SpinSpeed.FAST -> R.layout.widget_spin_fast
    SpinSpeed.TURBO -> R.layout.widget_spin_turbo
}

@Composable
internal fun WidgetScope.ProgressLine(width: Dp, modifier: GlanceModifier = GlanceModifier, fillTone: Tone = AccentTone, trackTone: Tone = { it.track }) {
    val progress = snapshot.progress()
    if (width < MIN_PROGRESS_WIDTH) return
    if (style.progressStyle == ProgressStyle.WAVY) {
        val height = progressHeight()
        val (played, remaining) = artwork.wave(px(width, 1080), px(height, 64), progress)
        Box(modifier = modifier.size(width, height)) {
            Image(ImageProvider(remaining), null, GlanceModifier.fillMaxSize(), colorFilter = ColorFilter.tint(colors.provider(role = trackTone)))
            Image(ImageProvider(played), null, GlanceModifier.fillMaxSize(), colorFilter = ColorFilter.tint(colors.provider(role = fillTone)))
        }
        return
    }
    val height = progressHeight()
    Box(modifier = modifier.size(width, height).fill(this, Fill.Corner(height / 2), trackTone)) {
        if (progress > 0f) {
            Box(modifier = GlanceModifier.width(max(height, width * progress)).height(height).fill(this@ProgressLine, Fill.Corner(height / 2), fillTone)) {}
        }
    }
}

internal fun WidgetScope.progressHeight(): Dp = when (style.progressStyle) {
    ProgressStyle.WAVY -> 16.dp
    ProgressStyle.THIN -> 3.dp
    ProgressStyle.THICK -> 10.dp
    ProgressStyle.ROUNDED -> 5.dp
}

private val MIN_PROGRESS_WIDTH = 24.dp

internal fun WidgetScope.transportWidth(play: Dp, sideWidth: Dp, gap: Dp, previous: Boolean = shows(WidgetElement.PREVIOUS), next: Boolean = shows(WidgetElement.NEXT)): Dp =
    play + (sideWidth + gap) * ((if (previous) 1 else 0) + (if (next) 1 else 0))

@Composable
internal fun WidgetScope.TransportControls(
    play: Dp,
    modifier: GlanceModifier = GlanceModifier.fillMaxWidth(),
    side: Dp = play,
    sideWidth: Dp = side,
    gap: Dp = 8.dp,
    sidePlain: Boolean = false,
    playPlain: Boolean = false,
    playPrimary: Boolean = true,
    nextPrimary: Boolean = false,
    previousIcon: Int = R.drawable.ic_widget_previous,
    nextIcon: Int = R.drawable.ic_widget_next,
    sideIconScale: Float = 0.46f,
    playIconScale: Float = 0.46f,
    previous: Boolean = shows(WidgetElement.PREVIOUS),
    next: Boolean = shows(WidgetElement.NEXT),
    alignment: ControlsAlignment = style.alignment(),
) {
    val spread = alignment == ControlsAlignment.SPREAD
    val horizontal = when (alignment) {
        ControlsAlignment.START -> Alignment.Start
        ControlsAlignment.END -> Alignment.End
        ControlsAlignment.CENTER, ControlsAlignment.SPREAD -> Alignment.CenterHorizontally
    }
    Row(modifier, horizontalAlignment = horizontal, verticalAlignment = Alignment.CenterVertically) {
        if (previous) {
            Control(previousIcon, command(WidgetCommand.PREVIOUS), side, "Previous", width = sideWidth, plain = sidePlain, iconScale = sideIconScale)
        }
        if (spread && (previous || !next)) Spacer(GlanceModifier.defaultWeight()) else if (previous) Gap(gap)
        PlayControl(play, plain = playPlain, primary = playPrimary, iconScale = playIconScale)
        if (spread && (next || !previous)) Spacer(GlanceModifier.defaultWeight()) else if (next) Gap(gap)
        if (next) {
            Control(nextIcon, command(WidgetCommand.NEXT), side, "Next", width = sideWidth, plain = sidePlain, primary = nextPrimary, iconScale = sideIconScale)
        }
    }
}

@Composable
internal fun WidgetScope.AppBadge(size: Dp, modifier: GlanceModifier = GlanceModifier, tone: Tone = AccentTone, clickable: Boolean = true) {
    Glyph(R.drawable.ic_widget_inami, size, tone, if (clickable) modifier.onTap(badgeAction()) else modifier, "Inami")
}

@Composable
internal fun WidgetScope.OutputChip(
    modifier: GlanceModifier = GlanceModifier,
    allowToggle: Boolean = false,
    tone: Tone = OnContainer,
    backgroundTone: Tone = { it.tonal },
    maxWidth: Dp = Dp.Infinity,
) {
    val height = 30.dp
    val captionSp = textSize(TextRole.CAPTION)
    val maxChars = ((maxWidth - 42.dp).value / (captionSp * fontScale * GLYPH_WIDTH)).toInt().coerceAtLeast(3)
    val name = snapshot.output.name.let { if (it.length > maxChars) it.take(maxChars - 1).trimEnd() + "…" else it }
    Row(
        modifier = modifier.height(height).fill(this, Fill.Corner(height / 2), backgroundTone).padding(horizontal = 10.dp).onTap(outputAction(allowToggle)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(outputIcon, 16.dp, tone)
        Spacer(GlanceModifier.width(6.dp))
        WText(name, TextRole.CAPTION, tone = tone, bold = true, center = false)
    }
}

/** Width a [TimeChip] needs for the current song, so a tight layout can leave it out instead of clipping it. */
internal fun WidgetScope.timeChipWidth(): Dp {
    val chars = formatTime(snapshot.durationMs.coerceAtLeast(0L)).length * 2 + 1
    return (chars * textSize(TextRole.CAPTION) * fontScale * GLYPH_WIDTH).dp + 20.dp
}

@Composable
internal fun WidgetScope.TimeChip(modifier: GlanceModifier = GlanceModifier) {
    val height = 26.dp
    Box(
        modifier = modifier.height(height).fill(this, Fill.Corner(height / 2), { it.tonal }).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        TimeText(TimeKind.ELAPSED_OF_TOTAL, tone = { it.onTonal })
    }
}

@Composable
internal fun WidgetScope.Frame(modifier: GlanceModifier = GlanceModifier, content: @Composable () -> Unit) {
    val corner = style.cornerRadiusDp.dp
    val opacity = style.backgroundOpacity / 100f
    val dim = style.artworkDim / 100f
    val clip = isS && corner.value > 0f && style.background != WidgetBackground.TRANSPARENT
    val root = GlanceModifier.fillMaxSize().let { if (clip) it.cornerRadius(corner) else it }
    Box(modifier = root.then(modifier).onTap(tap(style.tapAction))) {
        when (style.background) {
            WidgetBackground.SOLID -> Box(GlanceModifier.fillMaxSize().fill(this@Frame, Fill.Corner(corner), { it.container }, opacity)) {}
            WidgetBackground.ARTWORK_BLUR -> {
                ArtworkLayer(blurred = true)
                Box(GlanceModifier.fillMaxSize().background(colors.provider(dim * opacity) { it.container })) {}
            }
            WidgetBackground.ARTWORK -> {
                ArtworkLayer(blurred = false)
                Box(GlanceModifier.fillMaxSize().background(colors.provider(dim * opacity) { it.container })) {}
            }
            WidgetBackground.TINTED_ARTWORK -> {
                ArtworkLayer(blurred = false)
                Box(GlanceModifier.fillMaxSize().background(colors.provider((0.35f + dim * 0.6f) * opacity) { it.container })) {}
            }
            WidgetBackground.GRADIENT -> Image(
                ImageProvider(artwork.gradient(tones.container, tones.accentSoft)),
                contentDescription = null,
                modifier = GlanceModifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
            WidgetBackground.TRANSPARENT -> Unit
        }
        content()
    }
}

/** Full-bleed cover. Before Android 12 the corners are baked into the bitmap since views can't clip. */
@Composable
private fun WidgetScope.ArtworkLayer(blurred: Boolean) {
    val aspect = if (size.height.value > 0f) size.width.value / size.height.value else 1f
    val source = if (blurred) artwork.blurred(art, artKey, aspect) else art
    val bitmap = if (isS) {
        source
    } else {
        val width = px(size.width, if (blurred) 120 else 480)
        val height = px(size.height, if (blurred) 120 else 480)
        val corner = style.cornerRadiusDp * width / size.width.value.coerceAtLeast(1f)
        artwork.shaped(source, artKey + blurred, ShapeSpec.Rounded(corner), width, height)
    }
    Image(ImageProvider(bitmap), null, GlanceModifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

@Composable
internal fun Gap(size: Dp) {
    Spacer(GlanceModifier.size(size))
}

@Composable
internal fun WidgetScope.TitleBlock(
    modifier: GlanceModifier = GlanceModifier,
    titleTone: Tone = OnContainer,
    artistTone: Tone = OnContainerVariant,
    titleLines: Int = style.titleMaxLines,
    available: Dp? = null,
    width: Dp? = null,
    oneLine: Boolean = false,
) {
    val titleSp = when {
        width == null -> style.titleSizeSp
        oneLine -> titleSizeForLine(width, title)
        else -> titleSizeFor(width)
    }
    val artistHeight = lineHeight(style.bodySizeSp) + 2.dp
    val showArtist = shows(WidgetElement.ARTIST) && (available == null || available >= lineHeight(titleSp) + artistHeight)
    val lines = available?.let { height ->
        fitLines(height - if (showArtist) artistHeight else 0.dp, titleSp, titleLines)
    } ?: titleLines
    Column(modifier = modifier) {
        WText(title, TextRole.TITLE, GlanceModifier.fillMaxWidth(), tone = titleTone, maxLines = lines, sizeSp = titleSp)
        if (showArtist) {
            Gap(2.dp)
            WText(artist, TextRole.BODY, GlanceModifier.fillMaxWidth(), tone = artistTone)
        }
    }
}

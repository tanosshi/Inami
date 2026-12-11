package com.tanos.inami.feature.widget.glance.ui

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.glance.GlanceModifier
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.action.actionStartActivity
import com.tanos.inami.feature.widget.R
import com.tanos.inami.feature.widget.WidgetIntents
import com.tanos.inami.feature.widget.glance.WidgetActionHandler
import com.tanos.inami.feature.widget.glance.WidgetActionKind
import com.tanos.inami.feature.widget.glance.WidgetActionReceiver
import com.tanos.inami.feature.widget.glance.WidgetPanel
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.OutputKind
import com.tanos.inami.feature.widget.model.TapAction
import com.tanos.inami.feature.widget.model.WidgetElement
import com.tanos.inami.feature.widget.model.WidgetStyle
import com.tanos.inami.feature.widget.render.WidgetArtwork
import com.tanos.inami.feature.widget.render.WidgetColors
import com.tanos.inami.feature.widget.render.WidgetTones
import com.tanos.inami.feature.widget.sync.WidgetCommand

internal class WidgetScope(
    val context: Context,
    val style: WidgetStyle,
    val snapshot: NowPlayingSnapshot,
    val colors: WidgetColors,
    val artwork: WidgetArtwork,
    val art: Bitmap,
    val artKey: String,
    val size: DpSize,
    val panel: WidgetPanel,
    val interactive: Boolean,
    val lean: Boolean = false,
    val appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
) {
    val density: Float = context.resources.displayMetrics.density

    val night: Boolean =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    val tones: WidgetTones get() = colors.current(night)

    /**
     * A one-row widget in landscape is about 53dp tall and a 2x2 on a dense grid about 98dp wide; padding
     * gives way on such sizes so content keeps a 40dp row and room for a play and a skip button.
     */
    val pad: Dp = run {
        val room = ((min(size.width, size.height) - MIN_CONTENT) / 2).coerceAtLeast(MIN_PAD)
        val base = minOf(
            style.paddingDp.dp,
            room,
            if (size.width < NARROW_WIDTH) (size.width * 0.1f).coerceAtLeast(MIN_PAD) else Dp.Infinity,
        )
        // Content in a corner must clear the rounded clip: a corner of radius r bites about 0.3r inward
        // along the diagonal. Still never squeezes the content row below its minimum.
        val radius = min(style.cornerRadiusDp.dp, min(size.width, size.height) / 2)
        max(base, min(radius * CORNER_BITE, room))
    }

    val innerWidth: Dp get() = (size.width - pad * 2).coerceAtLeast(0.dp)

    val innerHeight: Dp get() = (size.height - pad * 2).coerceAtLeast(0.dp)

    val title: String get() = snapshot.title.ifBlank { "Nothing playing" }

    val artist: String get() = when {
        snapshot.artist.isNotBlank() -> snapshot.artist
        snapshot.hasMedia -> "Unknown artist"
        else -> "Tap play to resume"
    }

    val playIcon: Int get() = if (snapshot.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play

    val playLabel: String get() = if (snapshot.isPlaying) "Pause" else "Play"

    val outputIcon: Int get() = when (snapshot.output.kind) {
        OutputKind.PHONE -> R.drawable.ic_widget_phone
        OutputKind.BLUETOOTH -> R.drawable.ic_widget_earbuds
        OutputKind.HEADPHONES -> R.drawable.ic_widget_headphones
        OutputKind.USB -> R.drawable.ic_widget_usb
        OutputKind.OTHER -> R.drawable.ic_widget_speaker
    }

    fun shows(element: WidgetElement): Boolean = style.shows(element)

    val fontScale: Float = context.resources.configuration.fontScale

    fun lineHeight(sizeSp: Int): Dp = (sizeSp * fontScale * LINE_SPACING).dp

    fun titleSizeFor(width: Dp, text: String = title): Int {
        val longest = text.split(' ', '\n', '-').filter { word -> word.all { it.code < WRAP_ANYWHERE_SCRIPTS } }.maxOfOrNull { it.length }
        if (longest == null || longest == 0) return style.titleSizeSp
        val fits = (width.value / (longest * GLYPH_WIDTH * fontScale)).toInt()
        return fits.coerceIn(MIN_TITLE_SP.coerceAtMost(style.titleSizeSp), style.titleSizeSp)
    }

    /** Title size that keeps the whole [text] on one line in [width]; used where the title can't wrap. */
    fun titleSizeForLine(width: Dp, text: String): Int {
        if (text.isEmpty() || width.value <= 0f) return style.titleSizeSp
        val fits = (width.value / (text.length * GLYPH_WIDTH * fontScale)).toInt()
        return fits.coerceIn(MIN_TITLE_SP.coerceAtMost(style.titleSizeSp), style.titleSizeSp)
    }

    fun fitLines(available: Dp, sizeSp: Int, max: Int): Int =
        (available.value / lineHeight(sizeSp).value).toInt().coerceIn(1, max.coerceAtLeast(1))

    fun px(dp: Dp, cap: Int = 480): Int = WidgetArtwork.cappedPx(dp.value, density, if (lean) cap / 2 else cap)

    fun command(command: WidgetCommand, queueIndex: Int = -1): Action? =
        broadcast(WidgetActionKind.COMMAND, command.name, queueIndex)

    fun toggle(): Action? = command(WidgetCommand.TOGGLE)

    fun tap(action: TapAction): Action? = when (action) {
        TapAction.OPEN_PLAYER -> interactiveOnly { actionStartActivity(WidgetIntents.openPlayer(context)) }
        TapAction.OPEN_APP -> interactiveOnly { actionStartActivity(WidgetIntents.openApp(context)) }
        TapAction.TOGGLE_PLAYBACK -> toggle()
        TapAction.NEXT -> command(WidgetCommand.NEXT)
        TapAction.NOTHING -> null
    }

    fun panelAction(target: WidgetPanel): Action? = broadcast(WidgetActionKind.PANEL, index = target.ordinal)

    fun badgeAction(): Action? = if (style.quickToggles) quickToggle(WidgetActionHandler.TOGGLE_TINT) else tap(TapAction.OPEN_APP)

    fun outputAction(allowToggle: Boolean): Action? =
        if (allowToggle && style.quickToggles) quickToggle(WidgetActionHandler.TOGGLE_BACKGROUND) else outputSwitcher()

    fun outputSwitcher(): Action? = broadcast(WidgetActionKind.OUTPUT)

    private fun quickToggle(key: String): Action? = broadcast(WidgetActionKind.TOGGLE, key)

    private fun broadcast(kind: WidgetActionKind, argument: String = "", index: Int = -1): Action? = interactiveOnly {
        actionSendBroadcast(WidgetActionReceiver.intent(context, kind, appWidgetId, argument, index))
    }

    private inline fun interactiveOnly(block: () -> Action): Action? = if (interactive) block() else null
}

private const val LINE_SPACING = 1.3f
private val MIN_CONTENT = 40.dp
private val MIN_PAD = 6.dp
private const val CORNER_BITE = 0.3f
private val NARROW_WIDTH = 110.dp

internal const val GLYPH_WIDTH = 0.64f
private const val MIN_TITLE_SP = 12

private const val WRAP_ANYWHERE_SCRIPTS = 0x2E80

internal fun GlanceModifier.onTap(action: Action?): GlanceModifier = if (action == null) this else clickable(action)

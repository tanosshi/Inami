package com.tanos.inami.feature.widget.render

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.roundToInt

internal data class FitIssue(val failure: Boolean, val message: String) {
    override fun toString(): String = (if (failure) "FAIL " else "WARN ") + message
}

internal object WidgetFitAudit {
    private val CONTROL_LABELS = setOf("Previous", "Next", "Play", "Pause", "Shuffle", "Repeat")
    private const val TOLERANCE_DP = 2f
    private const val HIDDEN_RATIO = 0.2f
    private const val OVERLAP_RATIO = 0.3f
    private const val MIN_TRANSPORT_DP = 32
    private const val MIN_CONTROL_DP = 24
    private const val MIN_LIST_DP = 40
    private const val TOUCH_TARGET_DP = 48
    private const val LAYERED_RATIO = 2.5f
    private const val SAME_TARGET_RATIO = 0.8f

    fun audit(root: View, density: Float): List<FitIssue> {
        val issues = mutableListOf<FitIssue>()
        // Rows of a scrolling list sit past its edge by design, so only the list itself is checked.
        val shown = root.descendants().filter { it.isShownWithin(root) && it.width > 0 && it.height > 0 && !it.isInsideList(root) }
        if (shown.size <= 1) return listOf(FitIssue(true, "nothing laid out"))
        val tolerance = TOLERANCE_DP * density
        val boxes = shown.associateWith { it.rectIn(root) }

        val texts = shown.filterIsInstance<TextView>().filter { it.text.isNotBlank() }
        texts.forEach { text -> checkText(text, boxes.getValue(text), root, density, tolerance, issues) }

        val controls = shown.filter { it.isControl(root) }.let { all ->
            val labeled = all.filter { it.isLabeled() }
            all.filterNot { view -> !view.isLabeled() && labeled.any { sameTarget(boxes.getValue(view), boxes.getValue(it)) } }
        }
        controls.forEach { control ->
            val box = boxes.getValue(control)
            val name = control.describe()
            val small = (minOf(box.width(), box.height()) / density).roundToInt()
            when {
                small < if (control.isLabeled()) MIN_TRANSPORT_DP else MIN_CONTROL_DP -> issues += FitIssue(true, "control $name squeezed to ${box.dp(density)}")
                small < TOUCH_TARGET_DP -> issues += FitIssue(false, "control $name below 48dp target: ${box.dp(density)}")
            }
            hiddenRatio(control, box, root).takeIf { it > HIDDEN_RATIO }?.let {
                issues += FitIssue(true, "control $name ${(it * 100).roundToInt()}% clipped")
            }
        }
        shown.filterIsInstance<AdapterView<*>>().filter { boxes.getValue(it).height() < MIN_LIST_DP * density }.forEach {
            issues += FitIssue(true, "list squeezed to ${boxes.getValue(it).dp(density)}")
        }
        overlaps(controls, boxes) { a, b -> issues += FitIssue(true, "controls ${a.describe()} and ${b.describe()} overlap") }
        overlaps(texts, boxes) { a, b -> issues += FitIssue(true, "texts '${a.short()}' and '${b.short()}' overlap") }

        shown.filterIsInstance<ImageView>().filter { it.drawable == null && it.background == null }.forEach {
            issues += FitIssue(false, "empty image ${it.describe()} ${boxes.getValue(it).dp(density)}")
        }
        return issues
    }

    private fun checkText(text: TextView, box: Rect, root: View, density: Float, tolerance: Float, issues: MutableList<FitIssue>) {
        val label = "'${text.short()}'"
        if (box.width() < 8 * density) {
            issues += FitIssue(true, "text $label collapsed to ${box.width()}px")
            return
        }
        hiddenRatio(text, box, root).takeIf { it > HIDDEN_RATIO }?.let {
            issues += FitIssue(true, "text $label ${(it * 100).roundToInt()}% clipped by its container")
        }
        val layout = text.layout ?: return
        val lines = layout.lineCount.coerceAtMost(text.maxLines.takeIf { it in 1 until Int.MAX_VALUE } ?: Int.MAX_VALUE)
        if (lines == 0) return
        val ellipsized = (0 until lines).sumOf { layout.getEllipsisCount(it) }
        val kept = text.text.length - ellipsized
        if (ellipsized > 0 && kept < minOf(3, text.text.length)) {
            issues += FitIssue(true, "text $label ellipsized to $kept chars")
        }
        val split = (1 until lines).firstOrNull { line ->
            val start = layout.getLineStart(line)
            start > 0 && text.text[start - 1].breaksBadly() && text.text[start].breaksBadly()
        }
        if (split != null) issues += FitIssue(true, "text $label splits a word across lines")
        val availableHeight = text.height - text.totalPaddingTop - text.totalPaddingBottom
        val neededHeight = layout.getLineBottom(lines - 1) - layout.getLineDescent(lines - 1) / 2
        if (neededHeight - availableHeight > tolerance) {
            issues += FitIssue(true, "text $label clipped vertically by ${((neededHeight - availableHeight) / density).roundToInt()}dp")
        }
        val availableWidth = text.width - text.totalPaddingLeft - text.totalPaddingRight
        val overflow = (0 until lines).filter { layout.getEllipsisCount(it) == 0 }.maxOfOrNull { layout.getLineMax(it) - availableWidth } ?: 0f
        if (overflow > tolerance) {
            issues += FitIssue(true, "text $label overflows width by ${(overflow / density).roundToInt()}dp")
        }
    }

    private inline fun <T : View> overlaps(views: List<T>, boxes: Map<View, Rect>, report: (T, T) -> Unit) {
        for (i in views.indices) for (j in i + 1 until views.size) {
            val a = views[i]
            val b = views[j]
            if (a.isAncestorOf(b) || b.isAncestorOf(a)) continue
            val boxA = boxes.getValue(a)
            val boxB = boxes.getValue(b)
            val shared = Rect()
            if (!shared.setIntersect(boxA, boxB)) continue
            val smaller = minOf(boxA.area(), boxB.area()).coerceAtLeast(1)
            if (maxOf(boxA.area(), boxB.area()) > smaller * LAYERED_RATIO) continue
            if (shared.area().toFloat() / smaller > OVERLAP_RATIO) report(a, b)
        }
    }

    /** Fraction of the view cut off by the bounds of any ancestor up to the root. */
    private fun hiddenRatio(view: View, box: Rect, root: View): Float {
        val visible = Rect(box)
        var parent = view.parent as? View
        while (parent != null) {
            if (!visible.intersect(parent.rectIn(root))) return 1f
            if (parent === root) break
            parent = parent.parent as? View
        }
        return 1f - visible.area().toFloat() / box.area().coerceAtLeast(1)
    }

    private fun sameTarget(a: Rect, b: Rect): Boolean {
        val shared = Rect()
        if (!shared.setIntersect(a, b)) return false
        return shared.area() >= minOf(a.area(), b.area()) * SAME_TARGET_RATIO
    }

    private fun View.isLabeled(): Boolean = contentDescription?.toString() in CONTROL_LABELS

    private fun View.isInsideList(root: View): Boolean {
        var parent = parent
        while (parent != null && parent !== root) {
            if (parent is AdapterView<*>) return true
            parent = parent.parent
        }
        return false
    }

    private fun View.isControl(root: View): Boolean {
        if (contentDescription?.toString() in CONTROL_LABELS) return true
        if (!isClickable || this === root || this is AdapterView<*>) return false
        return width < root.width * 0.9f || height < root.height * 0.9f
    }

    private fun View.isShownWithin(root: View): Boolean {
        var view: View? = this
        while (view != null) {
            if (view.visibility != View.VISIBLE) return false
            if (view === root) return true
            view = view.parent as? View
        }
        return false
    }

    private fun View.isAncestorOf(other: View): Boolean {
        var parent = other.parent
        while (parent != null) {
            if (parent === this) return true
            parent = parent.parent
        }
        return false
    }

    private fun View.rectIn(root: View): Rect {
        var left = 0
        var top = 0
        var view: View? = this
        while (view != null && view !== root) {
            left += view.left - view.scrollX
            top += view.top - view.scrollY
            view = view.parent as? View
        }
        return Rect(left, top, left + width, top + height)
    }

    private fun View.descendants(): List<View> =
        if (this is ViewGroup) listOf(this) + (0 until childCount).flatMap { getChildAt(it).descendants() } else listOf(this)

    private fun View.describe(): String = contentDescription?.toString()?.takeIf { it.isNotBlank() }
        ?: (this as? TextView)?.short()?.let { "'$it'" }
        ?: javaClass.simpleName

    private fun TextView.short(): String = text.toString().take(18)

    private fun Char.breaksBadly(): Boolean = isLetterOrDigit() && code < 0x2E80

    private fun Rect.area(): Int = width() * height()

    private fun Rect.dp(density: Float): String = "${(width() / density).roundToInt()}x${(height() / density).roundToInt()}dp"
}

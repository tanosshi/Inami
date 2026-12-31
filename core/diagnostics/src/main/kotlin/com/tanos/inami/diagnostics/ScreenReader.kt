package com.tanos.inami.diagnostics

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inspector.WindowInspector
import android.webkit.WebView
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.window.DialogWindowProvider
import com.tanos.inami.common.diagnostics.PerfDiagnostics

/** Reads what is on screen the way a screen reader does: names, roles, states and places. Main thread only. */
internal object ScreenReader {
    /** The windows of the app from back to front: the activity, then dialogs, sheets and menus. */
    fun windows(activity: Activity): List<View> {
        val base = activity.window.decorView
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return listOf(base)
        return listOf(base) + WindowInspector.getGlobalWindowViews().filter { it !== base && it.isShown && it.width > 0 }
    }

    /** The window of a dialog or sheet; menus have none of their own. */
    fun dialogWindow(root: View): Window? = findView(root) { it is DialogWindowProvider }?.let { (it as DialogWindowProvider).window }

    /** Typed passwords and sign-in pages must never end up in a picture or a list. */
    fun isPrivate(root: View): Boolean =
        findView(root) { it is WebView && it.isShown } != null ||
            composeRoots(root).any { owner -> nodes(owner).any { SemanticsProperties.Password in it.config } }

    /** What a finger at this place of the window hits, as log fields. */
    fun describeTarget(root: View, x: Float, y: Float): String {
        val under = composeRoots(root).flatMap(::nodes).filter { node ->
            val bounds = node.boundsInWindow
            x >= bounds.left && x < bounds.right && y >= bounds.top && y < bounds.bottom
        }
        val hit = under.filter(::reacts).minByOrNull(::area)
        val shown = hit ?: under.filter { label(it).isNotEmpty() }.minByOrNull(::area)
            ?: return "target=nothing"
        val enabled = SemanticsProperties.Disabled !in shown.config
        return "target=${PerfDiagnostics.quote(label(shown).ifEmpty { "unnamed" })} role=${PerfDiagnostics.quote(role(shown))} " +
            "reacts=${hit != null} usable=$enabled"
    }

    fun texts(root: View, limit: Int = 6): String =
        composeRoots(root).flatMap(::nodes).map(::label).filter(String::isNotEmpty).distinct().take(limit).joinToString(" | ")

    /** Everything on screen, one element per line, indented like it is nested. */
    fun outline(activity: Activity): String = buildString {
        windows(activity).forEachIndexed { index, window ->
            appendLine("== Window ${index + 1}: ${window.javaClass.simpleName} ${window.width}x${window.height}")
            composeRoots(window).forEach { owner ->
                var left = MAX_NODES
                fun write(node: SemanticsNode, depth: Int) {
                    if (left-- <= 0) return
                    val text = label(node)
                    val role = role(node)
                    if (text.isNotEmpty() || role.isNotEmpty()) {
                        val bounds = node.boundsInWindow
                        append("  ".repeat(depth.coerceAtMost(MAX_INDENT)))
                        append(role.ifEmpty { "text" }).append(" \"").append(text).append("\" ")
                        append("[${bounds.left.toInt()},${bounds.top.toInt()} ${bounds.width.toInt()}x${bounds.height.toInt()}]")
                        append(states(node)).append('\n')
                    }
                    node.children.forEach { write(it, depth + 1) }
                }
                write(owner.semanticsOwner.rootSemanticsNode, 0)
            }
        }
    }

    private fun nodes(owner: RootForTest): List<SemanticsNode> =
        runCatching { owner.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }.getOrDefault(emptyList())

    private fun composeRoots(root: View): List<RootForTest> {
        val found = mutableListOf<RootForTest>()
        visit(root) {
            if (it is RootForTest) found += it
            false
        }
        return found
    }

    private fun findView(root: View, matches: (View) -> Boolean): View? {
        var found: View? = null
        visit(root) { view -> matches(view).also { if (it) found = view } }
        return found
    }

    /** Stops as soon as [stop] says so. */
    private fun visit(view: View, stop: (View) -> Boolean): Boolean {
        if (stop(view)) return true
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) if (visit(view.getChildAt(index), stop)) return true
        }
        return false
    }

    private fun reacts(node: SemanticsNode): Boolean = with(node.config) {
        SemanticsActions.OnClick in this || SemanticsActions.OnLongClick in this ||
            SemanticsActions.SetProgress in this || SemanticsActions.SetText in this
    }

    private fun area(node: SemanticsNode): Float = node.boundsInWindow.let { it.width * it.height }

    private fun label(node: SemanticsNode): String {
        val config = node.config
        if (SemanticsProperties.Password in config) return "[password]"
        if (SemanticsProperties.EditableText in config) return "[text field]"
        val description = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(", ").orEmpty()
        val text = config.getOrNull(SemanticsProperties.Text)?.joinToString(", ") { it.text }.orEmpty()
        return listOf(description, text).filter(String::isNotBlank).distinct().joinToString(" / ")
            .ifEmpty { config.getOrNull(SemanticsProperties.TestTag).orEmpty() }
            .replace('\n', ' ').take(MAX_LABEL)
    }

    private fun role(node: SemanticsNode): String {
        val config = node.config
        return config.getOrNull(SemanticsProperties.Role)?.toString() ?: when {
            SemanticsActions.SetText in config -> "TextField"
            SemanticsActions.SetProgress in config -> "Slider"
            SemanticsProperties.VerticalScrollAxisRange in config || SemanticsProperties.HorizontalScrollAxisRange in config -> "List"
            SemanticsActions.OnClick in config -> "Clickable"
            else -> ""
        }
    }

    private fun states(node: SemanticsNode): String = with(node.config) {
        buildString {
            if (SemanticsProperties.Disabled in this@with) append(" disabled")
            if (getOrNull(SemanticsProperties.Selected) == true) append(" selected")
            getOrNull(SemanticsProperties.ToggleableState)?.let { append(" switch=").append(it) }
            getOrNull(SemanticsProperties.StateDescription)?.let { append(" state=").append(it) }
            getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.let { append(" progress=").append(it.current) }
            getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let { append(" scrolled=").append(it.value().toInt()).append('/').append(it.maxValue().toInt()) }
        }
    }

    private const val MAX_NODES = 1_500
    private const val MAX_INDENT = 12
    private const val MAX_LABEL = 80
}

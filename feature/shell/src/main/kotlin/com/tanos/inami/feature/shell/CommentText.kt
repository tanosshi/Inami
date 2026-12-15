package com.tanos.inami.feature.shell

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.tanos.inami.designsystem.LocalHapticController

internal enum class CommentSpanStyle {
    BOLD,
    ITALIC,
    STRIKETHROUGH,
}

internal data class CommentSpan(
    val start: Int,
    val end: Int,
    val style: CommentSpanStyle,
)

internal data class CommentTimestamp(
    val start: Int,
    val end: Int,
    val positionMs: Long,
)

internal data class ParsedCommentText(
    val text: String,
    val spans: List<CommentSpan>,
    val timestamps: List<CommentTimestamp>,
)

private data class OpenSpan(val start: Int, val style: CommentSpanStyle)
private data class OpenAnchor(val start: Int, val positionMs: Long?)

internal fun parseCommentText(source: String): ParsedCommentText {
    val output = StringBuilder()
    val spans = mutableListOf<CommentSpan>()
    val timestamps = mutableListOf<CommentTimestamp>()
    val openSpans = mutableListOf<OpenSpan>()
    val openAnchors = mutableListOf<OpenAnchor>()
    var cursor = 0

    COMMENT_TAG.findAll(source).forEach { match ->
        output.append(decodeCommentEntities(source.substring(cursor, match.range.first)))
        cursor = match.range.last + 1
        val closing = match.groupValues[1].isNotEmpty()
        val tag = match.groupValues[2].lowercase()
        val attributes = match.groupValues[3]
        when (tag) {
            "b", "strong" -> updateSpan(CommentSpanStyle.BOLD, closing, output.length, openSpans, spans)
            "i", "em" -> updateSpan(CommentSpanStyle.ITALIC, closing, output.length, openSpans, spans)
            "s", "strike", "del" -> updateSpan(CommentSpanStyle.STRIKETHROUGH, closing, output.length, openSpans, spans)
            "a" -> {
                if (closing) {
                    val anchor = openAnchors.removeLastOrNull()
                    if (anchor != null && anchor.start < output.length) {
                        spans += CommentSpan(anchor.start, output.length, CommentSpanStyle.BOLD)
                        anchor.positionMs?.let {
                            timestamps += CommentTimestamp(anchor.start, output.length, it)
                        }
                    }
                } else {
                    openAnchors += OpenAnchor(output.length, anchorPositionMs(attributes))
                }
            }
            "br" -> if (!closing) output.append('\n')
        }
    }
    output.append(decodeCommentEntities(source.substring(cursor)))

    openSpans.forEach { open ->
        if (open.start < output.length) spans += CommentSpan(open.start, output.length, open.style)
    }
    openAnchors.forEach { anchor ->
        if (anchor.start < output.length) {
            spans += CommentSpan(anchor.start, output.length, CommentSpanStyle.BOLD)
            anchor.positionMs?.let { timestamps += CommentTimestamp(anchor.start, output.length, it) }
        }
    }

    PLAIN_TIMESTAMP.findAll(output).forEach { match ->
        val start = match.range.first
        val end = match.range.last + 1
        if (timestamps.none { it.start < end && start < it.end }) {
            timestampPositionMs(match)?.let { timestamps += CommentTimestamp(start, end, it) }
        }
    }

    return ParsedCommentText(
        text = output.toString(),
        spans = spans.filter { it.start < it.end },
        timestamps = timestamps.sortedBy(CommentTimestamp::start),
    )
}

@Composable
internal fun RichCommentText(
    text: String,
    style: TextStyle,
    color: Color,
    onTimestampClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    val parsed = remember(text) { parseCommentText(text) }
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val tagStyle = remember(colors.tertiaryContainer, colors.onTertiaryContainer) {
        SpanStyle(
            color = colors.onTertiaryContainer,
            background = colors.tertiaryContainer,
            fontWeight = FontWeight.SemiBold,
        )
    }
    val annotated = remember(parsed, tagStyle) { parsed.toAnnotatedString(tagStyle) }
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val timestampModifier = if (parsed.timestamps.isEmpty()) {
        modifier
    } else {
        modifier.pointerInput(parsed.timestamps, onTimestampClick) {
            detectTapGestures { position ->
                val offset = layoutResult?.getOffsetForPosition(position) ?: return@detectTapGestures
                parsed.timestamps.lastOrNull { offset in it.start until it.end }?.let { timestamp ->
                    haptic.quickClick()
                    onTimestampClick(timestamp.positionMs)
                }
            }
        }
    }
    Text(
        text = annotated,
        style = style,
        color = color,
        modifier = timestampModifier,
        onTextLayout = { layoutResult = it },
        maxLines = maxLines,
        overflow = if (maxLines != Int.MAX_VALUE) TextOverflow.Ellipsis else TextOverflow.Clip,
    )
}

private fun updateSpan(
    style: CommentSpanStyle,
    closing: Boolean,
    offset: Int,
    openSpans: MutableList<OpenSpan>,
    spans: MutableList<CommentSpan>,
) {
    if (!closing) {
        openSpans += OpenSpan(offset, style)
        return
    }
    val index = openSpans.indexOfLast { it.style == style }
    if (index >= 0) {
        val open = openSpans.removeAt(index)
        if (open.start < offset) spans += CommentSpan(open.start, offset, style)
    }
}

private fun ParsedCommentText.toAnnotatedString(timestampStyle: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(text)
    spans.forEach { span ->
        val style = when (span.style) {
            CommentSpanStyle.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
            CommentSpanStyle.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
            CommentSpanStyle.STRIKETHROUGH -> SpanStyle(textDecoration = TextDecoration.LineThrough)
        }
        addStyle(style, span.start, span.end)
    }
    timestamps.forEach { timestamp ->
        addStyle(timestampStyle, timestamp.start, timestamp.end)
    }
}

private fun anchorPositionMs(attributes: String): Long? {
    val hrefMatch = HREF_ATTRIBUTE.find(attributes) ?: return null
    val href = hrefMatch.groupValues.drop(1).firstOrNull(String::isNotEmpty) ?: return null
    val normalized = decodeCommentEntities(href)
    val value = ANCHOR_SECONDS.find(normalized)?.groupValues?.get(1) ?: return null
    return anchorSeconds(value)?.takeIf { it <= Long.MAX_VALUE / 1_000L }?.times(1_000L)
}

private fun anchorSeconds(value: String): Long? {
    var total = 0L
    var matched = false
    ANCHOR_PART.findAll(value).forEach { part ->
        val amount = part.groupValues[1].toLongOrNull() ?: return null
        total += when (part.groupValues[2].lowercase()) {
            "h" -> amount * 3_600L
            "m" -> amount * 60L
            else -> amount
        }
        matched = true
    }
    return total.takeIf { matched }
}

private fun timestampPositionMs(match: MatchResult): Long? {
    val hours = match.groupValues[1].toLongOrNull() ?: 0L
    val minutes = match.groupValues[2].toLongOrNull() ?: return null
    val seconds = match.groupValues[3].toLongOrNull() ?: return null
    return (hours * 3_600L + minutes * 60L + seconds) * 1_000L
}

private fun decodeCommentEntities(value: String): String = COMMENT_ENTITY.replace(value) { match ->
    when (val entity = match.groupValues[1].lowercase()) {
        "amp" -> "&"
        "lt" -> "<"
        "gt" -> ">"
        "quot" -> "\""
        "apos", "#39" -> "'"
        else -> {
            val radix = if (entity.startsWith("#x")) 16 else 10
            val digits = entity.removePrefix("#x").removePrefix("#")
            digits.toIntOrNull(radix)
                ?.takeIf(Character::isValidCodePoint)
                ?.let { Character.toChars(it).concatToString() }
                ?: match.value
        }
    }
}

private val COMMENT_TAG = Regex("""<\s*(/?)\s*([a-zA-Z][\w-]*)([^>]*)>""")
private val COMMENT_ENTITY = Regex("""&(#\d+|#x[\da-f]+|amp|lt|gt|quot|apos);""", RegexOption.IGNORE_CASE)
private val HREF_ATTRIBUTE = Regex("""\bhref\s*=\s*(?:\"([^\"]*)\"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)
private val ANCHOR_SECONDS = Regex("""(?:[?&#]t=)([0-9hms]+)(?:[&#]|$)""", RegexOption.IGNORE_CASE)
private val ANCHOR_PART = Regex("""(\d+)([hms]?)""", RegexOption.IGNORE_CASE)
private val PLAIN_TIMESTAMP = Regex("""(?<![\d:])(?:(\d{1,3}):)?([0-5]?\d):([0-5]\d)(?![\d:])""")

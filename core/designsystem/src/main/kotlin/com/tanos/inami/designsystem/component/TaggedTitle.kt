package com.tanos.inami.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// Only clear audio-effect / credit tags — deliberately excludes common title words
// (live, cover, edit, version, remaster, acoustic…) so normal titles are left as plain text.
private val TAG_KEYWORDS = Regex(
    "sped\\s*up|speed\\s*up|reverb|slowed|nightcore|feat\\.?|ft\\.?|instrumental|karaoke|remix|" +
        "bass\\s*boost(ed)?|8d\\s*audio|lo-?fi|mashup|daycore",
    RegexOption.IGNORE_CASE,
)

// (…) [ … ]  or  -…-
private val SEGMENT = Regex("[\\(\\[]\\s*([^)\\]]*?)\\s*[\\)\\]]|(?<=\\s)-\\s*([^-]+?)\\s*-(?=\\s|$)")

private data class TitleParts(val base: String, val tags: List<String>)

private fun splitTaggedTitle(title: String): TitleParts {
    val tags = mutableListOf<String>()
    val base = SEGMENT.replace(title) { match ->
        val inner = (match.groupValues[1].takeIf { it.isNotBlank() } ?: match.groupValues[2]).trim()
        val shortEnough = inner.split(Regex("\\s+")).size <= 5
        if (inner.isNotBlank() && shortEnough && TAG_KEYWORDS.containsMatchIn(inner)) {
            tags += inner
            " "
        } else {
            match.value
        }
    }.replace(Regex("\\s{2,}"), " ").trim()
    return TitleParts(base.ifBlank { title.trim() }, tags)
}

/**
 * Renders a song title, pulling recognisable tag segments (sped up, nightcore, feat…) out of
 * brackets/dashes into small accent chips sitting after the title.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaggedTitle(
    title: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    maxLines: Int = 2,
) {
    val parts = remember(title) { splitTaggedTitle(title) }
    if (parts.tags.isEmpty()) {
        Text(text = title, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text = parts.base, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        parts.tags.forEach { tag ->
            Text(
                text = tag,
                style = style.copy(fontSize = style.fontSize * 0.58f),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .background(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

package com.tanos.inami.feature.lyrics

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsAttribution
import com.tanos.inami.model.TranslatedLyricsPlace

@Immutable
data class LyricsUiState(
    val lyrics: Lyrics = Lyrics.None,
    val songId: Long? = null,
    val title: String = "",
    val artist: String = "",
    val artworkUri: String? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val translated: Lyrics? = null,
    val showTranslated: Boolean = false,
    val isTranslating: Boolean = false,
    val translateIconVisible: Boolean = false,
    val canAutoTranslate: Boolean = false,
    val translationError: String? = null,
    val lyricsProvider: String? = null,
    val translationProvider: String? = null,
    val translatedLyricsPlace: TranslatedLyricsPlace = TranslatedLyricsPlace.REPLACE,
) {
    val canLoad: Boolean get() = songId != null && !isLoading

    /** What the lyrics view should render right now. */
    val displayedLyrics: Lyrics get() = if (showTranslated && translated != null && notes == null) translated else lyrics

    /** Small lines above [displayedLyrics]. A translation that can't be matched to the lines replaces them instead. */
    internal val notes: LyricNotes? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val translation = translated?.takeIf { showTranslated && translatedLyricsPlace == TranslatedLyricsPlace.ABOVE }
            ?: return@lazy null
        alignedLines(lyrics, translation)?.let { lyricNotes(lyrics, listOf(it)) }
    }

    /** The line under the lyrics: who they come from, when the source asks to be named, and who translated them. */
    val credit: AnnotatedString? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (displayedLyrics !is Lyrics.Synced && displayedLyrics !is Lyrics.Plain) return@lazy null
        val translator = translationProvider?.takeIf { showTranslated && translated != null }
        val attribution = lyrics.attribution
        if (attribution == null && translator == null) return@lazy null
        buildAnnotatedString {
            attribution?.let { appendAttribution(it) }
            if (attribution != null && translator != null) append(" · ")
            translator?.let { append("Translation by $it") }
        }
    }
}

private val CreditLinkStyles = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))

private fun AnnotatedString.Builder.appendAttribution(attribution: LyricsAttribution) {
    withLink(LinkAnnotation.Url(attribution.sourceUrl, CreditLinkStyles)) { append("Lyrics from ${attribution.source}") }
    val submitter = attribution.submitter ?: return
    append(" · submitted by ")
    val profile = attribution.submitterUrl
    if (profile == null) append(submitter) else withLink(LinkAnnotation.Url(profile, CreditLinkStyles)) { append(submitter) }
}

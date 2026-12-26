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
import com.tanos.inami.data.RomanizedLyrics
import com.tanos.inami.model.LyricsRomanization
import com.tanos.inami.model.ReadingsAccess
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
    val romanization: LyricsRomanization = LyricsRomanization.OFF,
    val romanized: RomanizedLyrics? = null,
) {
    val canLoad: Boolean get() = songId != null && !isLoading

    /** The song's own words, in the letters the listener chose. */
    private val original: Lyrics by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (romanization == LyricsRomanization.REPLACE && romanized != null) lyrics.withLineTexts(romanized.lines) else lyrics
    }

    private val translationLines: List<String?>? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        translated?.takeIf { showTranslated && translatedLyricsPlace == TranslatedLyricsPlace.ABOVE }?.let { alignedLines(lyrics, it) }
    }

    private val translationReplaces: Boolean get() = showTranslated && translated != null && translationLines == null

    /** Whether the translation shows as small lines, next to the original. */
    val translationAbove: Boolean get() = translationLines != null

    /** What the lyrics view should render right now. */
    val displayedLyrics: Lyrics get() = if (translationReplaces && translated != null) translated else original

    /** Small lines above [displayedLyrics]. A translation that can't be matched to the lines replaces them instead. */
    internal val notes: LyricNotes? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (translationReplaces) return@lazy null
        val letters = romanized?.lines?.takeIf { romanization == LyricsRomanization.ABOVE }
        lyricNotes(original, listOfNotNull(translationLines, letters))
    }

    /** The line under the lyrics: who they come from, when the source asks to be named, and who translated or romanized them. */
    val credit: AnnotatedString? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (displayedLyrics !is Lyrics.Synced && displayedLyrics !is Lyrics.Plain) return@lazy null
        val translator = translationProvider?.takeIf { showTranslated && translated != null }
        val attribution = lyrics.attribution
        val letters = romanized?.takeIf { !translationReplaces }?.let(::romanizationCredit)
        if (attribution == null && translator == null && letters == null) return@lazy null
        buildAnnotatedString {
            attribution?.let { appendAttribution(it) }
            if (attribution != null && translator != null) append(" · ")
            // One name for both reads better than the same name twice.
            val both = translator != null && translator == romanized?.provider && romanized.missingBecause == null
            translator?.let { append(if (both) "Full translation by $it" else "Translation by $it") }
            if (letters != null && !both) {
                if (length > 0) append(" · ")
                append(letters)
            }
        }
    }
}

private fun romanizationCredit(romanized: RomanizedLyrics): String? = when (romanized.missingBecause) {
    null -> romanized.provider?.let { "Latin letters by $it" }
    ReadingsAccess.TRANSLATIONS_OFF -> "Latin letters need online translations, which are off"
    ReadingsAccess.GOOGLE_OFF -> "Latin letters need Google Translate, which is off"
    ReadingsAccess.WAITING -> "Latin letters need a connection"
    ReadingsAccess.OPEN -> "Some Latin letters couldn't be loaded"
}

private val CreditLinkStyles = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))

private fun AnnotatedString.Builder.appendAttribution(attribution: LyricsAttribution) {
    withLink(LinkAnnotation.Url(attribution.sourceUrl, CreditLinkStyles)) { append("Lyrics from ${attribution.source}") }
    val submitter = attribution.submitter ?: return
    append(" · submitted by ")
    val profile = attribution.submitterUrl
    if (profile == null) append(submitter) else withLink(LinkAnnotation.Url(profile, CreditLinkStyles)) { append(submitter) }
}

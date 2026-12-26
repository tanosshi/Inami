package com.tanos.inami.feature.shell.settings.translation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.RomanizedLyrics
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.health.FeatureLineContent
import com.tanos.inami.designsystem.health.FeatureLineText
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.lyrics.LyricsUiState
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.LyricsLivePreview
import com.tanos.inami.feature.shell.settings.SettingsChoiceCard
import com.tanos.inami.feature.shell.settings.SettingsNote
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.settingsIconFor
import com.tanos.inami.feature.shell.settings.settingsLineSurface
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsRomanization
import com.tanos.inami.model.ReadingsAccess
import com.tanos.inami.model.TranslatedLyricsPlace
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.effectiveTranslationProviders
import com.tanos.inami.model.playerLyricsFontScale
import com.tanos.inami.model.readingsAccess
import com.tanos.inami.provider.ui.LocalProviders

/** Both choices with the user's own lyrics look under them, so what they do together is seen instead of read. */
@Composable
internal fun PlayerLyricsCards(settings: AppSettings, viewModel: SettingsViewModel) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SettingsChoiceCard(
            title = TRANSLATED_LYRICS_TITLE,
            subtitle = when (settings.translatedLyricsPlace) {
                TranslatedLyricsPlace.REPLACE -> stringResource(R.string.settings_the_translation_takes_the_place)
                TranslatedLyricsPlace.ABOVE -> stringResource(R.string.settings_a_small_translation_above_each_line)
            },
            options = TranslatedLyricsPlace.entries,
            selected = settings.translatedLyricsPlace,
            onSelect = viewModel::setTranslatedLyricsPlace,
            label = { place ->
                when (place) {
                    TranslatedLyricsPlace.REPLACE -> "Replace"
                    TranslatedLyricsPlace.ABOVE -> "Small above"
                }
            },
            icon = settingsIconFor(TRANSLATED_LYRICS_TITLE),
        )
        SettingsChoiceCard(
            title = ROMANIZED_LYRICS_TITLE,
            subtitle = when (settings.lyricsRomanization) {
                LyricsRomanization.OFF -> stringResource(R.string.settings_foreign_lyrics_stay_in_their_own_letters)
                LyricsRomanization.ABOVE -> stringResource(R.string.settings_latin_letters_small_above_foreign_lines)
                LyricsRomanization.REPLACE -> stringResource(R.string.settings_latin_letters_take_the_place)
            },
            options = LyricsRomanization.entries,
            selected = settings.lyricsRomanization,
            onSelect = viewModel::setLyricsRomanization,
            label = { mode ->
                when (mode) {
                    LyricsRomanization.OFF -> "Off"
                    LyricsRomanization.ABOVE -> "Small above"
                    LyricsRomanization.REPLACE -> "Replace"
                }
            },
            icon = settingsIconFor(ROMANIZED_LYRICS_TITLE),
        )
        if (settings.lyricsRomanization != LyricsRomanization.OFF) ReadingsLine(settings, viewModel)
        LyricsLivePreview(
            look = settings.lyricsLook,
            style = settings.lyricsStyle,
            fontScale = playerLyricsFontScale(settings.playerLyricsFontScalePercent),
            modifier = Modifier.fillMaxWidth().height(260.dp).clip(cardShapes.medium),
            state = remember(settings.translatedLyricsPlace, settings.lyricsRomanization) {
                LyricsUiState(
                    lyrics = SAMPLE_ORIGINAL,
                    translated = SAMPLE_TRANSLATION,
                    // A translation in place of the original would hide what the Latin letters look like.
                    showTranslated = settings.lyricsRomanization == LyricsRomanization.OFF ||
                        settings.translatedLyricsPlace == TranslatedLyricsPlace.ABOVE,
                    translatedLyricsPlace = settings.translatedLyricsPlace,
                    romanization = settings.lyricsRomanization,
                    romanized = SAMPLE_LETTERS,
                    songId = 0L,
                )
            },
        )
    }
}

/** Where the Latin letters come from, and what is missing for the languages the phone can't read alone. */
@Composable
private fun ReadingsLine(settings: AppSettings, viewModel: SettingsViewModel) {
    val haptic = LocalHapticController.current
    val installed = TranslationProvider.GOOGLE_GTX in LocalProviders.current.translationProviders
    val access = settings.readingsAccess()
    when {
        !installed -> SettingsNote(stringResource(R.string.settings_japanese_arabic_and_hebrew_cant_be_read))
        access == ReadingsAccess.TRANSLATIONS_OFF || access == ReadingsAccess.GOOGLE_OFF -> FeatureLineContent(
            text = FeatureLineText(
                stringResource(R.string.settings_japanese_arabic_and_hebrew_need_google),
                stringResource(R.string.shell_turn_on),
            ),
            modifier = settingsLineSurface(),
            paused = true,
        ) {
            haptic.toggleSwitch()
            viewModel.allowGoogleReadings(effectiveTranslationProviders(settings.translationProviderOrder, settings.translationProvidersEnabled))
        }
        else -> SettingsNote(stringResource(R.string.settings_korean_russian_and_greek_are_read))
    }
}

private fun sample(vararg lines: String) =
    Lyrics.Synced(lines.mapIndexed { index, text -> LyricLine(index * SAMPLE_LINE_MS, text) })

private const val SAMPLE_LINE_MS = 3_600L
private val SAMPLE_ORIGINAL =
    sample("夜空に星が光る", "君の声が聞こえる", "ずっとそばにいて", "朝まで歌おう", "風が街を抜ける", "夢はまだ続く")
private val SAMPLE_TRANSLATION =
    sample("Stars light up the night sky", "I can hear your voice", "Stay by my side", "Let's sing until morning", "Wind runs through the city", "The dream goes on")
private val SAMPLE_LETTERS = RomanizedLyrics(
    listOf(
        "Yozora ni hoshi ga hikaru", "Kimi no koe ga kikoeru", "Zutto soba ni ite", "Asa made utaō", "Kaze ga machi o nukeru",
        "Yume wa mada tsuzuku",
    ),
)

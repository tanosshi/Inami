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
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.lyrics.LyricsUiState
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.LyricsLivePreview
import com.tanos.inami.feature.shell.settings.SettingsChoiceCard
import com.tanos.inami.feature.shell.settings.settingsIconFor
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.TranslatedLyricsPlace
import com.tanos.inami.model.playerLyricsFontScale

/** The choice with the user's own lyrics look under it, so what it does is seen instead of read. */
@Composable
internal fun TranslatedLyricsCard(settings: AppSettings, onSelect: (TranslatedLyricsPlace) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SettingsChoiceCard(
            title = TRANSLATED_LYRICS_TITLE,
            subtitle = when (settings.translatedLyricsPlace) {
                TranslatedLyricsPlace.REPLACE -> stringResource(R.string.settings_the_translation_takes_the_place)
                TranslatedLyricsPlace.ABOVE -> stringResource(R.string.settings_a_small_translation_above_each_line)
            },
            options = TranslatedLyricsPlace.entries,
            selected = settings.translatedLyricsPlace,
            onSelect = onSelect,
            label = { place ->
                when (place) {
                    TranslatedLyricsPlace.REPLACE -> "Replace"
                    TranslatedLyricsPlace.ABOVE -> "Small above"
                }
            },
            icon = settingsIconFor(TRANSLATED_LYRICS_TITLE),
        )
        LyricsLivePreview(
            look = settings.lyricsLook,
            style = settings.lyricsStyle,
            fontScale = playerLyricsFontScale(settings.playerLyricsFontScalePercent),
            modifier = Modifier.fillMaxWidth().height(220.dp).clip(cardShapes.medium),
            state = remember(settings.translatedLyricsPlace) {
                LyricsUiState(
                    lyrics = SAMPLE_ORIGINAL,
                    translated = SAMPLE_TRANSLATION,
                    showTranslated = true,
                    translatedLyricsPlace = settings.translatedLyricsPlace,
                    songId = 0L,
                )
            },
        )
    }
}

private fun sample(vararg lines: String) =
    Lyrics.Synced(lines.mapIndexed { index, text -> LyricLine(index * SAMPLE_LINE_MS, text) })

private const val SAMPLE_LINE_MS = 3_600L
private val SAMPLE_ORIGINAL =
    sample("夜空に星が光る", "君の声が聞こえる", "ずっとそばにいて", "朝まで歌おう", "風が街を抜ける", "夢はまだ続く")
private val SAMPLE_TRANSLATION =
    sample("Stars light up the night sky", "I can hear your voice", "Stay by my side", "Let's sing until morning", "Wind runs through the city", "The dream goes on")

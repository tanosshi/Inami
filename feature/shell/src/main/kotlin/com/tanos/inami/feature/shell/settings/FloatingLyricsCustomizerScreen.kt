package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.lyrics.overlay.FloatingLyricsOverlayContent
import com.tanos.inami.feature.lyrics.overlay.toFloatingLyricsStyle
import com.tanos.inami.model.AppSettings
import kotlinx.coroutines.delay

private val DEMO = listOf(
    "And you don't seem to understand",
    "A shame you seemed an honest man",
    "And all the fears you hold so dear",
    "Will turn to whisper in your ear",
    "And you know what they say might hurt you",
    "And you know that it means so much",
    "And you don't even feel a thing",
)

@Composable
fun FloatingLyricsCustomizerRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    FloatingLyricsCustomizerScreen(
        settings = settings,
        modifier = modifier,
        contentPadding = contentPadding,
        onBgColorChange = viewModel::setFloatingLyricsBgColor,
        onTextColorChange = viewModel::setFloatingLyricsTextColor,
        onFontChange = viewModel::setFloatingLyricsFont,
        onFontSizeChange = viewModel::setFloatingLyricsFontSizeSp,
        onCornerRadiusChange = viewModel::setFloatingLyricsCornerRadiusDp,
        onPaddingChange = viewModel::setFloatingLyricsPaddingDp,
        onLineCountChange = viewModel::setFloatingLyricsLineCount,
        onLockedChange = viewModel::setFloatingLyricsLocked,
    )
}

@Composable
fun FloatingLyricsCustomizerScreen(
    settings: AppSettings,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onBgColorChange: (Long?) -> Unit = {},
    onTextColorChange: (Long?) -> Unit = {},
    onFontChange: (com.tanos.inami.model.AppFont) -> Unit = {},
    onFontSizeChange: (Int) -> Unit = {},
    onCornerRadiusChange: (Int) -> Unit = {},
    onPaddingChange: (Int) -> Unit = {},
    onLineCountChange: (Int) -> Unit = {},
    onLockedChange: (Boolean) -> Unit = {},
) {
    val style = settings.toFloatingLyricsStyle()

    var demoIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(4000)
            demoIndex = (demoIndex + 1) % DEMO.size
        }
    }
    val window = (demoIndex until demoIndex + style.lineCount).map { DEMO[it % DEMO.size] }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
                start = 16.dp,
                end = 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF1B2A4A),
                            Color(0xFF6D3B86),
                            Color(0xFF1B2A4A),
                        ),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            FloatingLyricsOverlayContent(
                lines = window,
                activeIndex = 0,
                style = style,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Background color", style = MaterialTheme.typography.titleSmall)
            AccentPicker(
                selected = settings.floatingLyricsBgColor,
                onSelect = onBgColorChange,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Text color", style = MaterialTheme.typography.titleSmall)
            AccentPicker(
                selected = settings.floatingLyricsTextColor,
                onSelect = onTextColorChange,
            )
        }

        FontPicker(
            selected = settings.floatingLyricsFont,
            onSelect = onFontChange,
        )

        SliderControl(
            label = "Font size",
            value = settings.floatingLyricsFontSizeSp,
            valueRange = 10f..28f,
            unit = "sp",
            onChange = onFontSizeChange,
        )

        SliderControl(
            label = "Corner radius",
            value = settings.floatingLyricsCornerRadiusDp,
            valueRange = 0f..32f,
            unit = "dp",
            onChange = onCornerRadiusChange,
        )

        SliderControl(
            label = "Padding",
            value = settings.floatingLyricsPaddingDp,
            valueRange = 0f..32f,
            unit = "dp",
            onChange = onPaddingChange,
        )

        SliderControl(
            label = "Lines shown",
            value = settings.floatingLyricsLineCount,
            valueRange = 1f..5f,
            unit = "",
            onChange = onLineCountChange,
        )

        SwitchRow(
            title = "Lock on screen",
            subtitle = "Prevent dragging the overlay and ignore touches.",
            checked = settings.floatingLyricsLocked,
            onCheckedChange = onLockedChange,
        )
    }
}

@Composable
private fun SliderControl(
    label: String,
    value: Int,
    valueRange: ClosedFloatingPointRange<Float>,
    unit: String,
    onChange: (Int) -> Unit,
) {
    val steps = (valueRange.endInclusive - valueRange.start).toInt() - 1
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = if (unit.isEmpty()) "$label: $value" else "$label: $value $unit",
            style = MaterialTheme.typography.titleSmall,
        )
        Slider(
            value = value.toFloat().coerceIn(valueRange),
            onValueChange = { onChange(it.toInt()) },
            valueRange = valueRange,
            steps = if (steps > 0) steps else 0,
        )
    }
}

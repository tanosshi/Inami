package com.tanos.inami.feature.shell.news

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.feature.shell.health.SheetButtons
import com.tanos.inami.feature.shell.health.SheetHeader
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.settingsCategoryIcon

@Composable
internal fun HardwareSheetContent(question: HardwareQuestion, onConfirm: () -> Unit, onDecline: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        when (question) {
            is HardwareQuestion.UsbDac -> SheetHeader(
                icon = Icons.Rounded.Usb,
                title = "Play straight to your DAC?",
                body = "${question.name} is connected. Inami can send it the music untouched, past Android's mixer. " +
                    "Android's volume and other apps' sounds don't reach it then.",
            )
            is HardwareQuestion.GalaxyBuds -> SheetHeader(
                icon = settingsCategoryIcon(SettingsCategory.HEAD_GESTURES),
                title = "Skip songs with a tilt of your head",
                body = "Your ${question.name} feel how you move. Tilt twice to the right for the next song, twice to the left for the " +
                    "one before. You can record your own moves too.",
            )
        }
        SheetButtons(
            confirm = if (question is HardwareQuestion.UsbDac) "Set up" else "Try it",
            decline = "No thanks",
            enabled = true,
            busy = false,
            onConfirm = onConfirm,
            onDecline = onDecline,
        )
    }
}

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.feature.shell.R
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
                title = stringResource(R.string.news_play_straight_to_your_dac),
                body = stringResource(R.string.news_is_connected_inami_can_send_it_the, question.name),
            )
            is HardwareQuestion.GalaxyBuds -> SheetHeader(
                icon = settingsCategoryIcon(SettingsCategory.HEAD_GESTURES),
                title = stringResource(R.string.news_skip_songs_with_a_tilt_of_your),
                body = stringResource(R.string.news_your_feel_how_you_move_tilt_twice, question.name),
            )
        }
        SheetButtons(
            confirm = if (question is HardwareQuestion.UsbDac) stringResource(R.string.shell_set_up) else stringResource(R.string.shell_try_it),
            decline = stringResource(R.string.news_no_thanks),
            enabled = true,
            busy = false,
            onConfirm = onConfirm,
            onDecline = onDecline,
        )
    }
}

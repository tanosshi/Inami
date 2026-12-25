package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Notifications
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationKindsTest {

    @Test
    fun `every kind gets the icon of what it is about`() {
        mapOf(
            "inami_downloads" to Icons.Rounded.Download,
            "inami_soulseek_messages" to Icons.Rounded.Forum,
            "metadata_enrichment_alerts" to Icons.Rounded.AutoAwesome,
            "inami_translation_saving" to Icons.Rounded.Lyrics,
            "inami_remote_pairing" to Icons.Rounded.Devices,
            "something_new" to Icons.Rounded.Notifications,
        ).forEach { (id, icon) -> assertEquals(id, icon, notificationKindIcon(id)) }
    }
}

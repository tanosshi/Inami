package com.tanos.inami.desktop

import com.tanos.inami.platform.InputCapabilities
import com.tanos.inami.platform.PlatformCapabilities
import com.tanos.inami.platform.PlatformInfo

object DesktopPlatform : PlatformInfo {
    override val name: String = "Windows"

    override val capabilities = PlatformCapabilities(
        canEditTags = false,
        canDownloadWithYtDlp = false,
        supportsBackgroundService = false,
        supportsSystemMediaSession = false,
        supportsWidgets = false,
        supportsFileReveal = false,
        supportsDesktopContextMenu = false,
    )

    override val inputCapabilities = InputCapabilities(
        hasMouse = true,
        hasHardwareKeyboard = true,
        supportsHover = true,
    )
}

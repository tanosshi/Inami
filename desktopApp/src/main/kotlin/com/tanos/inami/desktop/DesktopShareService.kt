package com.tanos.inami.desktop

import com.tanos.inami.platform.ShareService
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

object DesktopShareService : ShareService {
    override suspend fun shareText(title: String, text: String): Boolean = runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        true
    }.getOrDefault(false)
}

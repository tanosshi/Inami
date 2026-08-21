package com.tanos.inami.desktop

import com.tanos.inami.platform.FilePicker
import com.tanos.inami.platform.PathRef
import java.io.File
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

object DesktopFilePicker : FilePicker {
    override suspend fun pickDirectory(initialDirectory: PathRef?): PathRef? = choose(
        mode = JFileChooser.DIRECTORIES_ONLY,
        initialDirectory = initialDirectory?.value,
    )

    override suspend fun pickFile(extensions: Set<String>): PathRef? = choose(
        mode = JFileChooser.FILES_ONLY,
        extensions = extensions,
    )

    private suspend fun choose(
        mode: Int,
        initialDirectory: String? = null,
        extensions: Set<String> = emptySet(),
    ): PathRef? = suspendCoroutine { continuation ->
        SwingUtilities.invokeLater {
            val chooser = JFileChooser(initialDirectory?.let(::File)).apply {
                fileSelectionMode = mode
                isMultiSelectionEnabled = false
                if (extensions.isNotEmpty()) {
                    fileFilter = FileNameExtensionFilter(
                        extensions.sorted().joinToString(", ") { it.uppercase() },
                        *extensions.map { it.removePrefix(".") }.toTypedArray(),
                    )
                }
            }
            val selected = if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                PathRef(chooser.selectedFile.toPath().toAbsolutePath().normalize().toString())
            } else {
                null
            }
            continuation.resume(selected)
        }
    }
}

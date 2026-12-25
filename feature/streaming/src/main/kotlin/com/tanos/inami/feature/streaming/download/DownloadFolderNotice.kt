package com.tanos.inami.feature.streaming.download

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShape

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadFolderNotice(
    problem: DownloadFolderProblem,
    treeUri: String?,
    waiting: Int,
    onChooseFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val folder = remember(treeUri) { treeUri?.takeIf(String::isNotBlank)?.let(::folderLabel) }
    Surface(
        shape = cardShape(topStart = 32.dp, topEnd = 32.dp, bottomEnd = 32.dp, bottomStart = 8.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = cardShape(16.dp),
                    color = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ) {
                    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.FolderOff, contentDescription = null, modifier = Modifier.size(28.dp))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(problem.title(folder), style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(folderNoticeBody(problem, waiting), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(16.dp))
            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = { haptic.quickClick(); onChooseFolder() },
                shapes = buttonShapesFor(height),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                contentPadding = ButtonDefaults.contentPaddingFor(height),
                modifier = Modifier.fillMaxWidth().height(height),
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                Text(
                    if (problem == DownloadFolderProblem.NO_ACCESS) "Allow access" else "Choose folder",
                    style = ButtonDefaults.textStyleFor(height),
                )
            }
        }
    }
}

private fun DownloadFolderProblem.title(folder: String?): String = when (this) {
    DownloadFolderProblem.NOT_CHOSEN -> "Choose a download folder"
    DownloadFolderProblem.NO_ACCESS -> if (folder == null) "No access to the download folder" else "No access to $folder"
    DownloadFolderProblem.MISSING -> if (folder == null) "Download folder not found" else "$folder not found"
}

internal fun folderNoticeBody(problem: DownloadFolderProblem, waiting: Int): String {
    val cause = when (problem) {
        DownloadFolderProblem.NOT_CHOSEN -> "Inami needs a place to save songs."
        DownloadFolderProblem.NO_ACCESS -> "Android asks again after a restore or reinstall. Confirm the same folder or pick another."
        DownloadFolderProblem.MISSING -> "It may have been moved, deleted or be on a removed card."
    }
    return when (waiting) {
        0 -> cause
        1 -> "$cause 1 song starts right after."
        else -> "$cause $waiting songs start right after."
    }
}

package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.storage.formatBytes
import com.tanos.inami.feature.shell.storage.songCount

/** The same question on every page that can empty the bin. */
@Composable
internal fun EmptyBinDialog(songs: Int, bytes: Long, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    InamiConfirmDialog(
        title = stringResource(R.string.storage_empty_the_recycling_bin),
        text = stringResource(R.string.storage_will_be_deleted_from_your_phone_for, songCount(songs), formatBytes(LocalContext.current, bytes)),
        confirmLabel = stringResource(R.string.storage_delete_for_good),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        icon = Icons.Rounded.DeleteForever,
        destructive = true,
        dismissLabel = stringResource(R.string.storage_keep_them),
    )
}

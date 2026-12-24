package com.tanos.inami.feature.shell.storage

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.tanos.inami.data.FileWriteAccess

/** Opens the question Android wants answered before files may be changed. [onResult] gets whether it was a yes. */
@Composable
internal fun rememberFileWriteAccessLauncher(onResult: (Boolean) -> Unit): (FileWriteAccess) -> Unit {
    val context = LocalContext.current
    val currentOnResult by rememberUpdatedState(onResult)
    val filesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        currentOnResult(result.resultCode == Activity.RESULT_OK)
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val granted = uri != null && runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.isSuccess
        currentOnResult(granted)
    }
    val storageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        currentOnResult(granted)
    }
    return remember(context, filesLauncher, folderLauncher, storageLauncher) {
        { access ->
            // Some phones ship without the system screens for this.
            val opened = runCatching {
                when (access) {
                    is FileWriteAccess.MediaFiles -> filesLauncher.launch(context.writeRequest(access.uris))
                    FileWriteAccess.Folder -> folderLauncher.launch(null)
                    FileWriteAccess.PhoneStorage -> storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            }.isSuccess
            if (!opened) currentOnResult(false)
        }
    }
}

private fun Context.writeRequest(uris: List<String>): IntentSenderRequest {
    check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) { "Write requests need Android 11" }
    val request = MediaStore.createWriteRequest(contentResolver, uris.map(String::toUri))
    return IntentSenderRequest.Builder(request.intentSender).build()
}

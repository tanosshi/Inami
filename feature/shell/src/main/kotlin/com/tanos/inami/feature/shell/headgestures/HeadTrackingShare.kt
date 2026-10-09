package com.tanos.inami.feature.shell.headgestures

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Writes the raw frame log to the cache and opens the share sheet; false if there's nothing to share. */
internal suspend fun shareHeadTrackingLog(context: Context, log: String): Boolean {
    if (log.isBlank()) return false
    val uri = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "head-tracking").apply { mkdirs() }
        directory.listFiles()?.forEach(File::delete)
        val file = File(directory, "inami-head-tracking-${System.currentTimeMillis()}.txt")
        file.writeText(log)
        FileProvider.getUriForFile(context, "${context.packageName}.headtracking.files", file)
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "Inami head tracking frames")
        clipData = ClipData.newRawUri("frames", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share head tracking frames").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    return true
}

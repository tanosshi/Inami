package com.tanos.inami.common

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract

/**
 * Removes the empty file the system's "save as" page made when nothing could be written to it. The person may have
 * picked a file of theirs to replace, so one that holds anything stays. Reads the file: not for the main thread.
 */
fun ContentResolver.removeIfEmpty(document: Uri) {
    runCatching {
        val empty = openInputStream(document)?.use { it.read() == -1 } == true
        if (empty) DocumentsContract.deleteDocument(this, document)
    }
}

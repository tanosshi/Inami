package com.tanos.inami.data

import android.os.Build
import android.provider.MediaStore

/** Null when nothing can be asked for, because the file is read-only or on Android 10, which only allows one file at a time. */
fun fileWriteAccess(sourceUri: String): FileWriteAccess? = when {
    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !sourceUri.isFolderDocument() -> FileWriteAccess.PhoneStorage
    sourceUri.isMediaLibraryUri() ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) FileWriteAccess.MediaFiles(listOf(sourceUri)) else null
    sourceUri.isFolderDocument() -> FileWriteAccess.Folder
    else -> null
}

internal fun String.isMediaLibraryUri(): Boolean = startsWith("content://${MediaStore.AUTHORITY}/")

private fun String.isFolderDocument(): Boolean = startsWith("content://") && !isMediaLibraryUri()

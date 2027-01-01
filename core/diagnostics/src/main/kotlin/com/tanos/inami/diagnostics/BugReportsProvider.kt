package com.tanos.inami.diagnostics

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.FileNotFoundException

/**
 * Hands the marked bugs to a connected computer, without an export on the phone:
 * `adb exec-out content read --uri content://com.tanos.inami.full.testers.bugs > bugs.zip`.
 * The manifest asks for `DUMP`, which adb has and other apps can't get.
 */
class BugReportsProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Bugs can only be read")
        val context = requireNotNull(context)
        // When this call is what starts the app, the provider is up before the recorder.
        val giveUpAt = SystemClock.elapsedRealtime() + START_WAIT_MS
        while (!ProfiledDiagnostics.available && SystemClock.elapsedRealtime() < giveUpAt) Thread.sleep(50)
        val archive = File.createTempFile("bugs", ".zip", context.cacheDir)
        return try {
            ProfiledDiagnostics.writeBugs(archive)
            ParcelFileDescriptor.open(archive, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (error: Exception) {
            Log.w("InamiDiagnostics", "Couldn't hand over the marked bugs", error)
            throw FileNotFoundException("Couldn't collect the bugs: ${error.message}")
        } finally {
            // The open descriptor keeps the bytes readable; nothing stays behind in the cache.
            archive.delete()
        }
    }

    override fun getType(uri: Uri): String = "application/zip"

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private companion object {
        const val START_WAIT_MS = 10_000L
    }
}

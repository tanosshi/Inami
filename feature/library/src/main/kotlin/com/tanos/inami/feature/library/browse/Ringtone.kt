package com.tanos.inami.feature.library.browse

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.annotation.RequiresApi
import com.tanos.inami.model.Song
import java.io.IOException

/** Older phones would need full storage access to write into the ringtone folder. */
internal val canSaveRingtones: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

/**
 * Copies [song] into the phone's ringtone folder. The ringtone itself is then picked in the phone's own sound settings,
 * so nothing is replaced without the person seeing it, and Inami needs no permission to change system settings.
 */
@RequiresApi(Build.VERSION_CODES.Q)
internal fun saveAsRingtone(context: Context, song: Song): Result<Unit> = runCatching {
    val resolver = context.contentResolver
    val source = Uri.parse(song.sourceUri)
    val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val title = listOf(song.title, song.artist).filter(String::isNotBlank).joinToString(" - ")
    val name = title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(MAX_NAME_LENGTH)
    // By file name: Android replaces the title with the one in the file's own tags.
    val alreadySaved = resolver.query(
        collection,
        arrayOf(MediaStore.Audio.Media.DISPLAY_NAME),
        "${MediaStore.Audio.Media.IS_RINGTONE} != 0 AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?",
        arrayOf(context.packageName),
        null,
    )?.use { saved -> generateSequence { if (saved.moveToNext()) saved.getString(0) else null }.any { it.substringBeforeLast('.') == name } } == true
    if (alreadySaved) return@runCatching

    val mimeType = resolver.getType(source) ?: "audio/mpeg"
    val target = resolver.insert(
        collection,
        ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
            put(MediaStore.Audio.Media.TITLE, title)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Ringtones/")
            put(MediaStore.Audio.Media.IS_RINGTONE, true)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        },
    ) ?: throw IOException("No place for a ringtone")
    try {
        val input = resolver.openInputStream(source) ?: throw IOException("Song file is gone")
        input.use { from ->
            val output = resolver.openOutputStream(target) ?: throw IOException("Ringtone cannot be written")
            output.use { from.copyTo(it) }
        }
        resolver.update(target, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
    } catch (failure: Exception) {
        resolver.delete(target, null, null)
        throw failure
    }
}

internal fun openSoundSettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private const val MAX_NAME_LENGTH = 100

package com.tanos.inami.data.news

import android.content.Context
import com.tanos.inami.common.DistributionFeatures
import com.tanos.inami.common.InamiConstants
import com.tanos.inami.model.ReleaseNotes
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** This copy of Inami: its version, whether it replaced an older one, and the notes packed into it. */
class InstalledRelease @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val features: DistributionFeatures,
) {
    val version: String get() = InamiConstants.APP_VERSION
    val versionCode: Int get() = InamiConstants.APP_VERSION_CODE

    fun replacedAnOlderOne(): Boolean = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.lastUpdateTime > info.firstInstallTime
    }.getOrDefault(false)

    /** By version code, newest first. A file that can't be read is left out. */
    fun notes(): List<Pair<Int, ReleaseNotes>> = context.assets.list(FOLDER).orEmpty()
        .mapNotNull { file -> file.removeSuffix(".md").toIntOrNull() }
        .filter { it <= versionCode }
        .sortedDescending()
        .mapNotNull { code ->
            runCatching { context.assets.open("$FOLDER/$code.md").bufferedReader().use { it.readText() } }.getOrNull()
                ?.let { ReleaseNotes.parse(it, onlineMusic = features.onlineMusic) }
                ?.let { code to it }
        }

    private companion object {
        const val FOLDER = "release-notes"
    }
}

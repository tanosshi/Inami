package com.tanos.inami.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File

/** Finds what would make Android refuse the update, before the person is asked to confirm it. */
internal object UpdatePackage {
    const val DAMAGED = "The download is damaged. Try again."
    const val OTHER_KEY = "This copy of Inami is signed with another key, so Android can't put the release over it."

    fun problem(context: Context, file: File): String? {
        val packages = context.packageManager
        val update = packages.getPackageArchiveInfo(file.path, SIGNATURES) ?: return DAMAGED
        val installed = packages.getPackageInfo(context.packageName, SIGNATURES)
        val theirs = update.signers()
        val ours = installed.signers()
        return when {
            update.packageName != installed.packageName -> "The release is for another kind of Inami, so it can't update this one."
            PackageInfoCompat.getLongVersionCode(update) < PackageInfoCompat.getLongVersionCode(installed) ->
                "This phone already has a newer build of Inami."
            // Some Android versions don't read the signature of a file; then Android itself decides.
            theirs.isNotEmpty() && ours.isNotEmpty() && theirs.none { it in ours } -> OTHER_KEY
            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private val SIGNATURES =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun PackageInfo.signers(): Set<Signature> {
        val found = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
        } else {
            signatures
        }
        return found?.filterNotNull()?.toSet().orEmpty()
    }
}

package com.tanos.inami.data.work

import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType

internal object NetworkWorkPolicies {
    /** What a person asks for replaces the run in progress; an automatic run never does. */
    fun enrichmentExistingWorkPolicy(automatic: Boolean): ExistingWorkPolicy =
        if (automatic) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE

    fun enrichmentConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    fun translationConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    fun downloadNetworkType(wifiOnly: Boolean): NetworkType = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED

    fun downloadConstraints(wifiOnly: Boolean = false): Constraints = Constraints.Builder()
        .setRequiredNetworkType(downloadNetworkType(wifiOnly))
        .setRequiresStorageNotLow(true)
        .build()
}

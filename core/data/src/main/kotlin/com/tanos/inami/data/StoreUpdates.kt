package com.tanos.inami.data

import android.app.Activity
import kotlinx.coroutines.flow.StateFlow

/** New versions an app store hands out, which asks, downloads and installs by its own rules. */
interface StoreUpdates {
    /** True while a new version is on the phone and only a restart is missing. */
    val readyToInstall: StateFlow<Boolean>

    /** Whether there is a newer version the person hasn't turned down lately. Never fails. */
    suspend fun hasUpdateToOffer(): Boolean

    /** Opens the store's own question. After a yes the download runs in the background. */
    fun ask(activity: Activity)

    /** Closes Inami, installs the version that is ready and opens it. */
    fun install()
}

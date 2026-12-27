package com.tanos.inami.data.update

import android.content.Intent
import com.tanos.inami.data.AppUpdateCheck
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** How far the update to one version is. */
sealed interface UpdateInstall {
    data object Idle : UpdateInstall

    sealed interface Of : UpdateInstall {
        val version: String
    }

    data class Downloading(override val version: String, val bytes: Long, val total: Long) : Of

    data class Preparing(override val version: String) : Of

    /** Android has everything it needs and waits for the person's yes. */
    data class Ready(override val version: String) : Of

    data class Failed(override val version: String, val message: String) : Of
}

/** This state when it is about [version], [UpdateInstall.Idle] when it is about another one. */
fun UpdateInstall.of(version: String): UpdateInstall =
    if (this is UpdateInstall.Of && this.version == version) this else UpdateInstall.Idle

val UpdateInstall.isBusy: Boolean get() = this is UpdateInstall.Downloading || this is UpdateInstall.Preparing

/** Downloads a newer Inami and hands it to Android. Missing where an app store updates Inami. */
interface AppUpdateInstaller {
    val state: StateFlow<UpdateInstall>

    /** Android's own question about the update. Only an activity in front may open it. */
    val confirmations: Flow<Intent>

    /** Continues an earlier download of the same version. Does nothing while one is running. */
    fun install(update: AppUpdateCheck.Available)

    fun cancel()
}

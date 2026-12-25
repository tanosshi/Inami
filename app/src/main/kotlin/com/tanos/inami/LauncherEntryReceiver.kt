package com.tanos.inami

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Runs after an update, because a person whose chosen launcher entry is gone has nothing left to open Inami with. */
@AndroidEntryPoint
class LauncherEntryReceiver : BroadcastReceiver() {
    @Inject lateinit var settings: SettingsRepository

    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        scope.launch {
            try {
                settings.repairLauncherEntry()
            } finally {
                pending.finish()
            }
        }
    }
}

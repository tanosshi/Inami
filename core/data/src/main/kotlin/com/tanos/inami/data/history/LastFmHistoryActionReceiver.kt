package com.tanos.inami.data.history

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tanos.inami.data.LastFmHistoryRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@AndroidEntryPoint
class LastFmHistoryActionReceiver : BroadcastReceiver() {
    @Inject lateinit var repository: LastFmHistoryRepository

    override fun onReceive(context: Context, intent: Intent) {
        val username = intent.getStringExtra(LastFmHistoryNotifications.EXTRA_USERNAME)?.trim().orEmpty()
        if (username.isEmpty()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    LastFmHistoryNotifications.ACTION_PAUSE -> repository.pauseImport(username)
                    LastFmHistoryNotifications.ACTION_RESUME -> repository.resumeImport(username)
                    LastFmHistoryNotifications.ACTION_CANCEL -> repository.cancelImport(username)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

package com.tanos.inami

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.tanos.inami.common.withAppLanguage
import com.tanos.inami.data.DiscordPresenceRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Where Discord's consent page sends the browser back; hands the answer on and returns to the open Inami. */
@AndroidEntryPoint
class DiscordSignInActivity : ComponentActivity() {

    @Inject
    lateinit var discordPresence: DiscordPresenceRepository

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.withAppLanguage())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent?.data?.let { discordPresence.completeSignIn(it.toString()) }
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}

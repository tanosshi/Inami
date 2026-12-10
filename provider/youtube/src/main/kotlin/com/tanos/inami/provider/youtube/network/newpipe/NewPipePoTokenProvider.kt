package com.tanos.inami.provider.youtube.network.newpipe

import android.util.Log
import com.tanos.inami.provider.youtube.network.potoken.PoTokenMinter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.runBlocking
import org.schabi.newpipe.extractor.services.youtube.PoTokenProvider
import org.schabi.newpipe.extractor.services.youtube.PoTokenResult

@Singleton
class NewPipePoTokenProvider @Inject constructor(
    private val minter: PoTokenMinter,
) : PoTokenProvider {

    override fun getWebClientPoToken(videoId: String): PoTokenResult? =
        runCatching { runBlocking { minter.sessionToken() } }.getOrNull()?.let { session ->
            Log.i(TAG, "PO token handed to NewPipe (${session.token.length} chars, visitor ${session.visitorData.take(6)}…)")
            PoTokenResult(session.visitorData, session.token, session.token)
        } ?: run {
            Log.i(TAG, "NewPipe asked for a PO token, none is available")
            null
        }

    private companion object {
        const val TAG = "NewPipePoToken"
    }
}

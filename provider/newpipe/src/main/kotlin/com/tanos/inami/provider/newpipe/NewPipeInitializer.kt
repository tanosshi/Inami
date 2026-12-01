package com.tanos.inami.provider.newpipe

import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.concurrent.atomic.AtomicBoolean

object NewPipeInitializer {

    private val initialized = AtomicBoolean(false)

    fun ensureInitialized(client: OkHttpClient) {
        if (initialized.compareAndSet(false, true)) {
            NewPipe.init(
                OkHttpDownloader(client),
                Localization.DEFAULT,
                ContentCountry("US"),
            )
        }
    }
}

package com.tanos.inami.provider.youtube.data.impl

import android.content.Context
import io.mockk.confirmVerified
import io.mockk.mockk
import org.junit.Test

class YtDlpRequestOptionsProviderImplTest {

    @Test
    fun `creating it opens no files`() {
        val context = mockk<Context>()

        YtDlpRequestOptionsProviderImpl(context, mockk())

        confirmVerified(context)
    }
}

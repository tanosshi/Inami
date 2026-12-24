package com.tanos.inami.data

import com.tanos.inami.model.SoulseekStanding
import kotlinx.coroutines.flow.Flow

/** What the rest of the app may know about Soulseek; only builds with Soulseek provide one. */
interface SoulseekStandingSource {
    /** Starts once the saved account has been read, so nobody is taken for signed out meanwhile. */
    val standing: Flow<SoulseekStanding>

    fun turnSharingOn()
}

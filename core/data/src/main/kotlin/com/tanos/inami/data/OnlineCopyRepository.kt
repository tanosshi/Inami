package com.tanos.inami.data

import kotlinx.coroutines.flow.Flow

/** A locked backup that waits online for another phone. */
data class OnlineCopy(val link: String, val expiresAtMs: Long)

enum class OnlineCopyLifetime(val hours: Int) { HOUR(1), HALF_DAY(12), DAY(24), THREE_DAYS(72) }

enum class OnlineCopyProblem { OFFLINE_MODE, NO_INTERNET, SERVICES_DOWN, TOO_BIG, NOT_A_LINK, GONE, NOT_A_COPY, WRONG_PASSWORD, FAILED }

class OnlineCopyException(val problem: OnlineCopyProblem, cause: Throwable? = null) : IllegalStateException(problem.name, cause)

/** Moves a backup to another phone over a public file host. It is locked before it leaves and unlocked after it arrived. */
interface OnlineCopyRepository {
    /** The latest copy sent from this phone, null once it expired. */
    val sent: Flow<OnlineCopy?>

    /** @throws OnlineCopyException */
    suspend fun send(selection: BackupExportSelection, password: CharArray, lifetime: OnlineCopyLifetime): OnlineCopy

    /**
     * Returns the address of the unlocked backup file, for [SyncRepository.inspectBackup] and [SyncRepository.importBackup].
     * [text] may be a whole message with the link in it.
     *
     * @throws OnlineCopyException
     */
    suspend fun receive(text: String, password: CharArray): String

    /** Deletes what [receive] left on this phone. */
    suspend fun discardReceived()

    companion object {
        const val MIN_PASSWORD_LENGTH = 8
    }
}

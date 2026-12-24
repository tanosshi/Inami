package com.tanos.inami.feature.shell.news

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.AppUpdateCheck
import com.tanos.inami.data.news.AppNews
import com.tanos.inami.model.ReleaseNotes
import com.tanos.inami.remote.android.RemoteHostController
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

@Immutable
internal sealed interface NewsSheet {
    /** Newest first. */
    data class WhatsNew(val notes: List<ReleaseNotes>) : NewsSheet

    data class NewVersion(val update: AppUpdateCheck.Available) : NewsSheet
}

/**
 * The one place that decides which sheet may open by itself, so they never pile up: a device that wants to pair comes
 * first, then "What's new", then a newer version. One per opening; the others wait for the next.
 */
@HiltViewModel
internal class NewsSheetViewModel @Inject constructor(
    private val news: AppNews,
    private val remoteHost: Lazy<RemoteHostController>,
) : ViewModel() {
    private val _sheet = MutableStateFlow<NewsSheet?>(null)
    val sheet: StateFlow<NewsSheet?> = _sheet.asStateFlow()

    private val quiet = MutableStateFlow(false)
    private var opening: Job? = null

    /** False while the person is busy with something a sheet would cover, such as the player or a link they opened. */
    fun setQuiet(value: Boolean) {
        quiet.value = value
    }

    fun onOpened() {
        if (_sheet.value != null) return
        opening?.cancel()
        opening = viewModelScope.launch {
            val unread = news.unreadNotes()
            val shown = unread.isNotEmpty() && mayShow()
            if (shown) {
                news.markNotesRead()
                _sheet.value = NewsSheet.WhatsNew(unread)
            }
            delay(CHECK_AFTER_MS)
            news.checkQuietly()
            if (shown || unread.isNotEmpty()) return@launch
            val update = news.updateToOffer() ?: return@launch
            if (mayShow()) {
                news.markOffered(update)
                _sheet.value = NewsSheet.NewVersion(update)
            }
        }
    }

    fun close() {
        _sheet.value = null
    }

    fun skip(update: AppUpdateCheck.Available) {
        close()
        viewModelScope.launch { news.skip(update) }
    }

    private suspend fun mayShow(): Boolean =
        withTimeoutOrNull(WAIT_FOR_QUIET_MS) { quiet.first { it } } != null && !deviceWantsToPair()

    private fun deviceWantsToPair(): Boolean = try {
        remoteHost.get().pendingPairing.value != null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Remote's storage is optional and may be broken.
        false
    }

    private companion object {
        const val CHECK_AFTER_MS = 6_000L
        const val WAIT_FOR_QUIET_MS = 120_000L
    }
}

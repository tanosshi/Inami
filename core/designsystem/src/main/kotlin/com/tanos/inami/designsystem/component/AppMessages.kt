package com.tanos.inami.designsystem.component

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Short notes that belong to no page, such as the result of something started from a sheet that is gone by now.
 * They wait while the app is in the background, and a newer one takes the place of the one on screen.
 */
object AppMessages {
    private val channel = Channel<String>(capacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    internal val messages = channel.receiveAsFlow()

    fun show(text: String) {
        channel.trySend(text)
    }
}

/** Shows [AppMessages]. The app has one, above every page. */
@Composable
fun AppMessageHost(modifier: Modifier = Modifier) {
    val state = remember { SnackbarHostState() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            AppMessages.messages.collectLatest { state.showSnackbar(it) }
        }
    }
    SnackbarHost(state, modifier)
}

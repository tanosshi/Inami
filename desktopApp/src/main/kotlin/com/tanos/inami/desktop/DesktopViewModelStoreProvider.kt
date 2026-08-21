package com.tanos.inami.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner

private class DesktopViewModelStoreOwner : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

@Composable
fun DesktopViewModelStoreProvider(content: @Composable () -> Unit) {
    val owner = remember { DesktopViewModelStoreOwner() }
    DisposableEffect(owner) {
        onDispose(owner.viewModelStore::clear)
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
}

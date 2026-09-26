package com.tanos.inami.common

import javax.inject.Qualifier
import kotlin.annotation.AnnotationRetention.RUNTIME

/**
 * This device's own player or repository, never another device's (D12). Screens get the switching versions,
 * which follow the device picked in the selector; this device's host, its player and the background work
 * that maintains the local library always use these.
 */
@Qualifier
@Retention(RUNTIME)
annotation class LocalBackend

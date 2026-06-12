package com.tanos.inami.common

import javax.inject.Qualifier
import kotlin.annotation.AnnotationRetention.RUNTIME

@Qualifier
@Retention(RUNTIME)
annotation class Dispatcher(val inami: InamiDispatcher)

enum class InamiDispatcher {
    Default,
    IO,
    Main,
}

@Qualifier
@Retention(RUNTIME)
annotation class ApplicationScope

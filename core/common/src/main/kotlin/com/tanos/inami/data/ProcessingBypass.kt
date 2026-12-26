package com.tanos.inami.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Whether bit-perfect output currently keeps the equalizer, volume levelling and skipped silence out of the sound. */
interface ProcessingBypass {
    val active: Flow<Boolean>
}

object NoProcessingBypass : ProcessingBypass {
    override val active: Flow<Boolean> = flowOf(false)
}

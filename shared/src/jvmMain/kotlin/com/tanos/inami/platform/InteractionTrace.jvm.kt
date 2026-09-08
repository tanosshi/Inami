package com.tanos.inami.platform

private val interactionTracing = java.lang.Boolean.getBoolean("inami.benchmark.interactions")
actual fun traceInteraction(name: String) {
    if (interactionTracing) println("INAMI_INTERACTION ${System.nanoTime()} $name")
}

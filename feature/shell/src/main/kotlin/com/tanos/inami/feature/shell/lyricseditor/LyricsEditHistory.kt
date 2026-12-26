package com.tanos.inami.feature.shell.lyricseditor

import com.tanos.inami.common.LyricsDocument

/** [syncLine] is the line the next tap gives a time to. */
internal data class LyricsEditStep(val document: LyricsDocument, val syncLine: Int = 0)

/** Undo and redo. Changes with the same [push] key in quick succession, such as typing, count as one step. */
internal class LyricsEditHistory(private val clock: () -> Long) {
    private val past = ArrayDeque<LyricsEditStep>()
    private val future = ArrayDeque<LyricsEditStep>()
    private var lastKey: String? = null
    private var lastAt = 0L

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    fun push(before: LyricsEditStep, key: String?) {
        val now = clock()
        val sameStep = key != null && key == lastKey && now - lastAt < SAME_STEP_MS && past.isNotEmpty()
        lastKey = key
        lastAt = now
        future.clear()
        if (sameStep) return
        past.addLast(before)
        if (past.size > MAX_STEPS) past.removeFirst()
    }

    fun undo(current: LyricsEditStep): LyricsEditStep? = move(past, future, current)

    fun redo(current: LyricsEditStep): LyricsEditStep? = move(future, past, current)

    fun clear() {
        past.clear()
        future.clear()
        lastKey = null
    }

    private fun move(from: ArrayDeque<LyricsEditStep>, to: ArrayDeque<LyricsEditStep>, current: LyricsEditStep): LyricsEditStep? {
        val step = from.removeLastOrNull() ?: return null
        to.addLast(current)
        lastKey = null
        return step
    }

    private companion object {
        const val SAME_STEP_MS = 1_200L
        const val MAX_STEPS = 200
    }
}

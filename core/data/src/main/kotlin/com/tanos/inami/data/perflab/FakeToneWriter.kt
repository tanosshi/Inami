package com.tanos.inami.data.perflab

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** A quiet 30 s chord (16-bit mono WAV) that every fake song plays, so the player, queue and DSP run for real. */
internal object FakeToneWriter {
    private const val SAMPLE_RATE = 44_100
    private const val SECONDS = 30
    private const val AMPLITUDE = 0.06
    private const val FADE_SAMPLES = SAMPLE_RATE / 2
    private val CHORD_HZ = doubleArrayOf(220.0, 277.18, 329.63)

    fun ensure(target: File) {
        if (target.isFile && target.length() > HEADER_BYTES) return
        target.parentFile?.mkdirs()
        val samples = SAMPLE_RATE * SECONDS
        val data = ByteBuffer.allocate(HEADER_BYTES + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVE".toByteArray())
        data.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2)
            .putShort(2).putShort(16)
        data.put("data".toByteArray()).putInt(samples * 2)
        for (i in 0 until samples) {
            val t = i.toDouble() / SAMPLE_RATE
            var value = 0.0
            for (hz in CHORD_HZ) value += sin(2 * PI * hz * t)
            val fade = min(1.0, min(i, samples - 1 - i).toDouble() / FADE_SAMPLES)
            data.putShort((value / CHORD_HZ.size * AMPLITUDE * fade * Short.MAX_VALUE).toInt().toShort())
        }
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeBytes(data.array())
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    private const val HEADER_BYTES = 44
}

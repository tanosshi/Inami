package com.tanos.inami.externalaudio.lab

import com.tanos.inami.externalaudio.UsbAudioNativeBridge
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * `--seeds 1-200 --jobs 4`, `--seeds 42` to replay one case (`--refused 1`: on a phone that refuses every transfer), or `--media dir` to play decoded files
 * (with `--cases 807,1207` for some of them). */
fun main(arguments: Array<String>) {
    val options = arguments.toList().chunked(2).associate { it[0] to it.getOrElse(1) { "" } }
    val range = (options["--seeds"] ?: "1-100").split('-').map(String::toInt)
    val seeds = range.first()..range.last()
    val jobs = (options["--jobs"] ?: "4").toInt().coerceIn(1, 8)
    val refused = options["--refused"] == "1"
    check(UsbAudioNativeBridge.available) { "libinami_external_audio.so did not load" }

    val started = System.nanoTime()
    val pool = Executors.newFixedThreadPool(jobs) { task -> Thread(task, "dac-lab").apply { isDaemon = true } }
    val completion = ExecutorCompletionService<CaseResult>(pool)
    val media = options["--media"]?.let { DecodedMedia.cases(DecodedMedia.load(File(it)).filter { song -> song.audible.also { heard -> if (!heard) println("too quiet to play: ${song.name}") } }) }
        ?.filter { (case, _) -> options["--cases"]?.split(',')?.contains(case.seed.toString()) ?: true }
    if (media != null) {
        check(media.isNotEmpty()) { "no decoded files" }
        for ((case, song) in media) completion.submit(Callable { DacLabRunner(case, song).run() })
        println(media.map { it.second }.distinct().joinToString("\n") { "song ${media.first { entry -> entry.second === it }.first.seed / 100}: ${it.name}, ${it.channels} ch, ${it.durationMs} ms" })
    } else {
        for (seed in seeds) completion.submit(Callable { DacLabRunner(DacGenerator.case(seed), refuseTransfers = refused).run() })
    }
    var labErrors = 0
    val results = List(media?.size ?: seeds.count()) { finished ->
        val next = completion.poll(STUCK_SECONDS, TimeUnit.SECONDS)
        if (next == null) {
            println("STUCK after $finished cases: no case finished for $STUCK_SECONDS seconds")
            System.out.flush()
            Runtime.getRuntime().halt(2)
        }
        next!!.get().also(::report).also { result ->
            if (result.labError != null && ++labErrors >= LAB_ERROR_LIMIT) {
                println("BROKEN emulator: $labErrors fake DACs could not be attached. Restart it and run again.")
                System.out.flush()
                Runtime.getRuntime().halt(3)
            }
        }
    }.sortedBy { it.case.seed }
    pool.shutdown()

    val failed = results.filter { it.problems.isNotEmpty() }
    val broken = results.filter { it.labError != null }
    val seconds = (System.nanoTime() - started) / 1e9
    println("DONE cases=%d passed=%d failed=%d lab-errors=%d cases-with-host-gaps=%d seconds=%.1f".format(
        results.size, results.count(CaseResult::passed), failed.size, broken.size, results.count { it.hostGaps > 0 }, seconds,
    ))
    if (failed.isNotEmpty()) println("FAILED SEEDS ${failed.joinToString(",") { it.case.seed.toString() }}")
    System.out.flush()
    exitProcess(if (failed.isEmpty() && broken.isEmpty()) 0 else 1)
}

private const val STUCK_SECONDS = 60L
private const val LAB_ERROR_LIMIT = 5

private fun report(result: CaseResult) {
    if (result.passed) return
    val case = result.case
    val lines = buildList {
        add("${if (result.problems.isEmpty()) "LAB-ERROR" else "FAIL"} seed=${case.seed} ${case.scenario} ${case.buffer} gaps=${result.hostGaps} ${"%.1f".format(result.seconds)}s")
        add("  dac: ${case.spec}")
        add("  songs: ${case.tracks.joinToString { it.label }}")
        result.problems.forEach { add("  - $it") }
        result.labError?.let { add("  ! $it") }
    }
    println(lines.joinToString("\n"))
}

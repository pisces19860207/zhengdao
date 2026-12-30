// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 真机 benchmark 入口（只用 reservoir 生产源码，无 Android 依赖）。
// 用法：dalvikvm -cp reservoir-bench.dex com.example.zhengdao.baopu.reservoir.ReservoirBenchMainKt [循环秒数]
// 输出：p50/p95/p99 时延（ms/µs）、结构内存、heap 增量、16 候选共享 readout 时延、持续吞吐。
package com.example.zhengdao.baopu.reservoir

import java.util.Locale

private fun benchEvent(i: Int): TemporalEvent = TemporalEvent(
    session = "bench-S${i % 4}",
    zone = if (i % 2 == 0) "glans" else "shaft",
    timeMs = i * 5L,
    worldEventTier = i % 4,
    tierChange = (i % 7) - 3,
    toolOutcome = 1 + (i % 2),
    simAbsentDelta = (i % 5) - 2,
    latencyBucket = (i + 1) % 4,
    anomaly = i % 3,
    pendingEscalationProxy = (i + 2) % 4,
)

private fun percentile(sorted: LongArray, q: Double): Double {
    if (sorted.isEmpty()) return 0.0
    val pos = ((sorted.size - 1) * q).toInt().coerceIn(0, sorted.size - 1)
    return sorted[pos].toDouble()
}

private fun usedHeap(): Long {
    val rt = Runtime.getRuntime()
    return rt.totalMemory() - rt.freeMemory()
}

// /proc/self/stat 第 14/15 字段（utime+stime，USER_HZ=100）
private fun procCpuTicks(): Long {
    val text = java.io.File("/proc/self/stat").readText()
    val end = text.lastIndexOf(')')
    if (end < 0) return 0L
    val f = text.substring(end + 1).trim().split(' ')
    if (f.size < 13) return 0L
    return (f[11].toLongOrNull() ?: 0L) + (f[12].toLongOrNull() ?: 0L)
}

fun main(args: Array<String>) {
    val seconds = args.firstOrNull()?.toIntOrNull() ?: 20
    if (args.getOrNull(1) == "idle") {
        val t0 = System.nanoTime()
        Thread.sleep(seconds * 1000L)
        println("IDLE seconds=" + ((System.nanoTime() - t0) / 1e9))
        return
    }
    val n = ReservoirParams.N_DEFAULT
    val machine = ReservoirMachine(n)
    var carry: ReservoirCarry? = null
    var features = FloatArray(ReservoirParams.FEATURE_DIM)

    // 预热
    repeat(60) { i ->
        val r = machine.runRound(listOf(benchEvent(i), benchEvent(i + 1)), carry)
        carry = r.carry
        features = r.features
    }
    System.gc()
    Thread.sleep(100)
    val heapBefore = usedHeap()
    val structural = machine.memoryBytes() + (carry?.bytes ?: 0)

    // 单轮时延：2 活跃 + 1 安静（8 步）
    val rounds = 600
    val latNs = LongArray(rounds)
    for (i in 0 until rounds) {
        val events = listOf(benchEvent(i), benchEvent(i + 1), TemporalEvent(session = "bench"))
        val t0 = System.nanoTime()
        val r = machine.runRound(events, carry)
        latNs[i] = System.nanoTime() - t0
        carry = r.carry
        features = r.features
    }
    latNs.sort()
    val p50 = percentile(latNs, 0.50) / 1_000.0
    val p95 = percentile(latNs, 0.95) / 1_000.0
    val p99 = percentile(latNs, 0.99) / 1_000.0
    val mean = latNs.average() / 1_000.0

    // 16 候选共享 readout 时延
    val weights = ReservoirPretrained.weights
    val candidates = (0 until 16).map { i ->
        CandidateTiers("c$i", i % 4, (i / 4) % 4, (i / 2) % 4, i % 3)
    }
    val base = ReservoirReadout.linear(weights.rank, features)
    val candNs = LongArray(2000)
    var ranked: List<CandidateRank> = emptyList()
    for (i in 0 until candNs.size) {
        val t0 = System.nanoTime()
        ranked = ReservoirReadout.rankAll(base, candidates)
        candNs[i] = System.nanoTime() - t0
    }
    candNs.sort()
    val candP50 = percentile(candNs, 0.50) / 1_000.0
    val candP95 = percentile(candNs, 0.95) / 1_000.0

    // 持续吞吐：用于外部 battery 电流/charge_counter 采样估算单轮能耗
    val cpuBefore = procCpuTicks()
    val startNs = System.nanoTime()
    val deadline = startNs + seconds * 1_000_000_000L
    var sustainRounds = 0L
    var idx = 0
    var latest = features
    while (System.nanoTime() < deadline) {
        val r = machine.runRound(listOf(benchEvent(idx), benchEvent(idx + 1), TemporalEvent(session = "bench")), carry)
        carry = r.carry
        latest = r.features
        idx += 2
        sustainRounds++
    }
    val elapsedNs = System.nanoTime() - startNs
    val cpuTicks = procCpuTicks() - cpuBefore
    System.gc()
    Thread.sleep(200)
    val heapAfter = usedHeap()

    val out = String.format(
        Locale.ROOT,
        "BENCH n=%d structuralBytes=%d heapDeltaBytes=%d " +
            "round2active1quiet p50Us=%.2f p95Us=%.2f p99Us=%.2f meanUs=%.2f " +
            "cand16 p50Us=%.2f p95Us=%.2f out=%d " +
            "sustainSeconds=%.2f sustainRounds=%d roundsPerSec=%.1f " +
            "cpuTicks=%d cpuUsPerRound=%.2f " +
            "carryBytes=%d windowSteps=%d ring=%d",
        n, structural, heapAfter - heapBefore,
        p50, p95, p99, mean,
        candP50, candP95, ranked.size,
        elapsedNs / 1e9, sustainRounds, sustainRounds / (elapsedNs / 1e9),
        cpuTicks, cpuTicks * 10_000.0 / sustainRounds.coerceAtLeast(1),
        carry?.bytes ?: 0, carry?.windowSteps ?: 0, latest.size,
    )
    println(out)
}
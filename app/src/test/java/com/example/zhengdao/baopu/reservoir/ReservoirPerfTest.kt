// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 本机（JVM）性能参考读数（R6 的桌面侧参照；真机读数见交付报告）。
package com.example.zhengdao.baopu.reservoir

import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ReservoirPerfTest {

    private fun active(i: Int): TemporalEvent = TemporalEvent(
        session = "perf-S${i % 4}",
        zone = "glans",
        timeMs = i * 5L,
        worldEventTier = (i % 4),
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
        return sorted[pos] / 1000.0
    }

    @Test
    fun R6_本机口径_p50p95时延_内存_16候选共享readout() {
        val machine = ReservoirMachine()
        var carry: ReservoirCarry? = null
        repeat(30) { i ->
            carry = machine.runRound(listOf(active(i), active(i + 1)), carry).carry
        }
        val rounds = 160
        val latNs = LongArray(rounds)
        var lastFeatures: FloatArray? = null
        for (i in 0 until rounds) {
            val events = listOf(active(i), active(i + 1), TemporalEvent(session = "perf"))
            val t0 = System.nanoTime()
            val r = machine.runRound(events, carry)
            latNs[i] = System.nanoTime() - t0
            carry = r.carry
            lastFeatures = r.features
        }
        latNs.sort()
        val p50 = percentile(latNs, 0.50)
        val p95 = percentile(latNs, 0.95)
        val mean = latNs.average() / 1000.0
        val mem = machine.memoryBytes()
        val weights = ReservoirPretrained.weights
        val features = lastFeatures!!
        val candidates = (0 until 16).map { i ->
            CandidateTiers("c$i", i % 4, (i / 4) % 4, (i / 2) % 4, i % 3)
        }
        val base = ReservoirReadout.linear(weights.rank, features)
        val candNs = LongArray(400)
        var ranked = emptyList<CandidateRank>()
        for (i in 0 until 400) {
            val t0 = System.nanoTime()
            ranked = ReservoirReadout.rankAll(base, candidates)
            candNs[i] = System.nanoTime() - t0
        }
        candNs.sort()
        val candUs = candNs.average() / 1000.0
        println(
            String.format(
                Locale.ROOT,
                "[1444-本机性能] n=1024 单轮(2活跃+1安静=8步) p50=%.3fus p95=%.3fus mean=%.3fus；" +
                    "结构内存=%dB；16候选共享readout均值=%.3fus；16输出=%d",
                p50, p95, mean, mem, candUs, ranked.size,
            ),
        )
        assertTrue("p50 应为正且有限", p50 > 0.0 && p50.isFinite())
        assertTrue("p95 应有限且在本机 < 50ms，实测 $p95 us", p95 in 0.1..50_000.0)
        assertTrue("结构内存应在 96KB 量级，实测 $mem", mem in 90_000..160_000)
        assertTrue("16 候选共享 readout 应很快，实测 $candUs us", candUs < 5_000.0)
        assertTrue(ranked.size == 16)
    }
}
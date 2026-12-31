// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零四批 · SNN 末窗稳定性与排序耗时读数。
// 补 828 没证的一环：828 测的是稳态均值口径（跨相位 CV 0.05%~0.64%），
// 但 SnnRanker 实际取的是 ShadowNet.runRound 的 rates.last()（末窗放电率，ShadowNet.kt:126），
// 再经 MapToTier.turgor 切成 turgor 档参与排序（SnnRanker.kt:120）。
// 本测试针对这条**实际信号链**给跨相位 CV、档位稳定性、排序稳定性与耗时读数。
// 1460 起排序消费点改为尾均值稳定读数（见 SnnTailMeanStabilityTest）；本文件的 T1/T2 继续钉住
// 旧末窗口径（rates.last()）的 CV 与锁档事实，T0 锚点已按 1460 消费点更新、ShadowNet 末窗锚点不动。
package com.example.zhengdao.baopu.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt
import kotlin.system.measureNanoTime

class SnnWindowStabilityTest {

    /** 与 SnnRanker.RANK_ZONE 一致的镜像 zone；由 T0 源码锚点钉住，防改 zone 后失配。 */
    private val rankZone = "snn-rank"
    private val phases = 16
    private val amp = 0.60

    private fun mean(xs: DoubleArray) = if (xs.isEmpty()) 0.0 else xs.sum() / xs.size
    private fun sd(xs: DoubleArray): Double {
        if (xs.size < 2) return 0.0
        val m = mean(xs)
        return sqrt(xs.sumOf { (it - m) * (it - m) } / xs.size)
    }
    private fun cv(xs: DoubleArray): Double {
        val m = mean(xs)
        return if (m == 0.0) 0.0 else sd(xs) / m
    }
    private fun fmt(x: Double) = String.format(java.util.Locale.ROOT, "%.4f", x)

    private fun srcText(name: String): String {
        val tries = listOf(
            java.io.File("src/main/java/com/example/zhengdao/baopu/brain/$name"),
            java.io.File("app/src/main/java/com/example/zhengdao/baopu/brain/$name"),
        )
        val f = tries.firstOrNull { it.isFile } ?: error("找不到 $name（试过 $tries）")
        return f.readText()
    }

    private fun candidate(id: String, rel: Int, urg: Int, rule: Int) =
        RankCandidate(id, rel, urg, rule)
    private val scene = RankScene(valueTier = 2, stateTier = 1)

    private data class Firing(val t: Int, val a: Int, val d: Int)

    /** 1460：与生产 firingOf 同口径——turgor 吃尾均值（本轮窗率末尾 TAIL_MEAN_WINDOWS 窗平均）。 */
    private fun tailMeanRateOf(r: CalibNet.Round) =
        r.windowRates.takeLast(SnnRanker.TAIL_MEAN_WINDOWS).average()

    /** 用注入相位的镜像复算 sorting 实际消费的三档 firing（与 firingOf 同口径）。 */
    private fun firingAt(c: RankCandidate, phase: Double, ampValue: Double): Firing {
        val tier = SnnRanker.stimulusTier(c, scene)
        val r = CalibNet(rankZone, phase = phase, phaseAmp = ampValue).run(Encode.currentOf(tier))
        @Suppress("DEPRECATION")
        return Firing(
            MapToTier.turgor(tailMeanRateOf(r)),
            MapToTier.arousal(r.meanPotential),
            MapToTier.adaptation(r.adaptSlope),
        )
    }

    /** 与 SnnRanker.RANK_ORDER 同语义的稳定排序（turgor/a/adapt 降序，原序兜底）。 */
    private data class Scored(val id: String, val f: Firing, val idx: Int)
    private fun orderAt(cands: List<RankCandidate>, phase: Double, ampValue: Double): List<String> =
        cands.mapIndexed { i, c -> Scored(c.id, firingAt(c, phase, ampValue), i) }
            .sortedWith(
                compareByDescending<Scored> { it.f.t }
                    .thenByDescending { it.f.a }
                    .thenByDescending { it.f.d }
                    .thenBy { it.idx },
            ).map { it.id }

    // ── T0 信号链锚点 + 镜像一致性 ──────────────────────────────────────────
    // 1460 更新：turgor 消费点从 round.spikeRate 改为 tailMeanOf(round)（稳定口径），
    // 旧末窗口径保留为回滚分支；ShadowNet 末窗 rates.last() 锚点原样保留（语义未变）。
    @Test
    fun `T0_实际信号链锚点与镜像一致性`() {
        val ranker = srcText("SnnRanker.kt")
        val shadow = srcText("ShadowNet.kt")
        assertTrue("排序器 zone 必须仍是 snn-rank", ranker.contains("RANK_ZONE = \"snn-rank\""))
        assertTrue("排序器 turgor 必须切在稳定读数上（1460）", ranker.contains("MapToTier.turgor(turgorRate)"))
        assertTrue("排序器必须吃尾均值 tailMeanOf(round)（1460）", ranker.contains("tailMeanOf(round)"))
        assertTrue("旧末窗口径必须保留为回滚分支", ranker.contains("else round.spikeRate"))
        assertTrue("ShadowNet 必须仍是末窗 rates.last()", shadow.contains("spikeRate = rates.last()"))
        for (tier in 0..Encode.MAX_TIER) {
            val prod = ShadowNet(rankZone).runRound(Encode.currentOf(tier)).frame()
            val mirror = CalibNet(rankZone, phase = 0.0, phaseAmp = 0.0).run(Encode.currentOf(tier)).frame()
            assertEquals("snn-rank/tier$tier 镜像与生产逐帧不同", prod, mirror)
        }
    }

    // ── T1 末窗 spikeRate 跨相位 CV（四刺激档，snn-rank zone）──────────────
    @Test
    fun `T1_末窗放电率跨相位CV读数`() {
        println("[1404:TAIL] zone=$rankZone phases=$phases amp=$amp（口径：末窗 spikeRate 跨相位 std/mean）")
        for (tier in 1..Encode.MAX_TIER) {
            val tail = DoubleArray(phases) { p ->
                CalibNet(rankZone, phase = p.toDouble() / phases, phaseAmp = amp)
                    .run(Encode.currentOf(tier)).spikeRate
            }
            val steady = DoubleArray(phases) { p ->
                CalibNet(rankZone, phase = p.toDouble() / phases, phaseAmp = amp)
                    .run(Encode.currentOf(tier)).steadyRates.average()
            }
            println(
                "[1404:TAIL] tier=$tier 末窗均值=${fmt(mean(tail))} 末窗CV=${fmt(cv(tail))} " +
                    "稳态均值CV=${fmt(cv(steady))} min=${fmt(tail.min())} max=${fmt(tail.max())} " +
                    "末窗/稳态CV倍率=${fmt(cv(tail) / cv(steady))}",
            )
            assertTrue("CV 必须有限（tier$tier）", cv(tail).isFinite())
            // 真判据：末窗信号确实比稳态均值更抖（828 稳态口径没覆盖这一层）。
            assertTrue(
                "tier$tier 末窗CV 必须显著大于稳态均值CV：${fmt(cv(tail))} vs ${fmt(cv(steady))}",
                cv(tail) > cv(steady) * 3.0,
            )
        }
        // 负例守卫：tier0 无刺激全程不放，两种口径 CV 都必须是 0（若这里非 0 说明噪声建模错了）。
        val zero = DoubleArray(phases) { p ->
            CalibNet(rankZone, phase = p.toDouble() / phases, phaseAmp = amp)
                .run(Encode.currentOf(0)).spikeRate
        }
        assertEquals("tier0 无刺激末窗率必须恒 0", 0.0, mean(zero), 0.0)
    }

    // ── T2 末窗率经 turgor 切点后是否变档（旧末窗口径；稳定口径锁档见 SnnTailMeanStabilityTest）──
    @Test
    fun `T2_末窗映射turgor档跨相位稳定`() {
        println("[1404:TIER] 末窗 spikeRate → MapToTier.turgor 跨相位档位分布")
        for (tier in 0..Encode.MAX_TIER) {
            val got = IntArray(phases) { p ->
                val r = CalibNet(rankZone, phase = p.toDouble() / phases, phaseAmp = amp)
                    .run(Encode.currentOf(tier))
                MapToTier.turgor(r.spikeRate)
            }
            val tailGot = IntArray(phases) { p ->
                val r = CalibNet(rankZone, phase = p.toDouble() / phases, phaseAmp = amp)
                    .run(Encode.currentOf(tier))
                MapToTier.turgor(r.windowRates.takeLast(SnnRanker.TAIL_MEAN_WINDOWS).average())
            }
            println("[1404:TIER] tier=$tier 档位序列=${got.joinToString("")} 不同档数=${got.toSet().size}" +
                " 尾均值档位序列=${tailGot.joinToString("")}")
            assertTrue("档位必须落在 0..3（tier$tier）", got.all { it in 0..MapToTier.TIER_MAX })
            // 真判据：末窗抖动虽大，但不许跨切点、不许变档——这是排序器信号稳定的核心结论。
            assertEquals("tier$tier 末窗率跨相位必须锁在同一档（不跨 MapToTier 切点）", 1, got.toSet().size)
            assertEquals("tier$tier 映射档必须等于刺激档（切点对齐不漂移）", tier, got.first())
            // 1460：稳定口径同样必须锁单档且等于刺激档（与旧口径一致，排序才能零回归）。
            assertEquals("tier$tier 尾均值口径也必须锁同一档", 1, tailGot.toSet().size)
            assertEquals("tier$tier 尾均值映射档必须等于刺激档", tier, tailGot.first())
        }
        // 负例守卫：切点两侧的末窗率必须给出不同档——否则"锁单档"判据恒真、失去意义。
        assertEquals("RATE_CUTS 第一切点=0.005：下侧必须 0 档", 0, MapToTier.turgor(0.004))
        assertEquals("RATE_CUTS 第一切点=0.005：上侧必须 1 档", 1, MapToTier.turgor(0.006))
        assertEquals("RATE_CUTS 第二切点=0.050：上侧必须 2 档", 2, MapToTier.turgor(0.051))
        assertEquals("RATE_CUTS 第三切点=0.090：上侧必须 3 档", 3, MapToTier.turgor(0.091))
    }

    // ── T3 排序结果跨相位稳定（四档混合候选，多候选表现）───────────────────
    @Test
    fun `T3_排序结果跨相位一致`() {
        val cands = listOf(
            candidate("a", 3, 2, 3), candidate("b", 2, 1, 2),
            candidate("c", 1, 0, 1), candidate("d", 0, 0, 0),
            candidate("e", 3, 3, 1), candidate("f", 2, 3, 2),
        )
        val baseline = SnnRanker.rankIds(cands, scene, enabled = true)
        println("[1404:RANK] 生产 SnnRanker.rankIds=$baseline")
        val phase0 = orderAt(cands, 0.0, 0.0)
        assertEquals("phase=0/amp=0 镜像排序必须等于生产排序", baseline, phase0)
        val distinctOrders = mutableSetOf<List<String>>()
        for (p in 0 until phases) {
            val ids = orderAt(cands, p.toDouble() / phases, amp)
            distinctOrders.add(ids)
            println("[1404:RANK] phase=$p ids=$ids")
        }
        println("[1404:RANK] 跨相位不同排序数=${distinctOrders.size}")
        assertEquals("跨相位排序不许变（末窗抖动不得改序）", 1, distinctOrders.size)
        assertEquals("跨相位排序必须等于生产排序", baseline, distinctOrders.single())
    }

    // ── T4 排序耗时（JVM 离线口径；真机另标）───────────────────────────────
    @Test
    fun `T4_排序耗时读数`() {
        val warm = listOf(candidate("w1", 3, 3, 3), candidate("w2", 1, 1, 1), candidate("w3", 2, 2, 2))
        repeat(2) { SnnRanker.rank(warm, scene, enabled = true) }
        for (n in listOf(3, 8, 16)) {
            val cands = (0 until n).map { candidate("c$it", it % 4, (it + 1) % 4, (it + 2) % 4) }
            val ms = (1..5).minOf { measureNanoTime { SnnRanker.rank(cands, scene, enabled = true) } / 1e6 }
            println("[1404:PERF] 候选数=$n 单轮排序=${fmt(ms)} ms（JVM 离线口径，非真机）")
            assertTrue("$n 候选排序 ${fmt(ms)}ms 超过 200ms 上界", ms <= 200.0)
        }
    }
}

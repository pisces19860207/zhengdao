// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十批 · SNN 排序稳定读数（末尾 300ms 窗均值）判据。
// 1404 挂账：排序器吃末窗单窗 rates.last()（tier1 跨相位 CV 20.34%）；
// 1460：SnnRanker.firingOf 改吃 tailMeanOf(round)——本轮真实窗率末尾 TAIL_MEAN_WINDOWS=3 窗
// （300ms）平均，单轮网络运行内部导出，不跨轮、不跨相位平均；旧口径留
// SnnRankSwitch.TAIL_MEAN_READING_DEFAULT=false 一行回滚。判定/候选集合/切点全不动。
package com.example.zhengdao.baopu.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class SnnTailMeanStabilityTest {

    private val rankZone = "snn-rank"
    private val phases = 16
    private val amp = 0.60
    private val scene = RankScene(valueTier = 2, stateTier = 1)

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
    private fun pct(x: Double) = String.format(java.util.Locale.ROOT, "%.2f%%", x * 100)
    private fun fmt(x: Double) = String.format(java.util.Locale.ROOT, "%.4f", x)

    private fun srcText(name: String): String {
        val tries = listOf(
            java.io.File("src/main/java/com/example/zhengdao/baopu/brain/$name"),
            java.io.File("app/src/main/java/com/example/zhengdao/baopu/brain/$name"),
        )
        return tries.firstOrNull { it.isFile }?.readText() ?: error("找不到 $name（试过 $tries）")
    }

    private fun candidate(id: String, rel: Int, urg: Int, rule: Int) = RankCandidate(id, rel, urg, rule)

    /** 6 候选混合夹具（与 1404 T3 同一夹具）。 */
    private fun mixedFixture() = listOf(
        candidate("a", 3, 2, 3), candidate("b", 2, 1, 2),
        candidate("c", 1, 0, 1), candidate("d", 0, 0, 0),
        candidate("e", 3, 3, 1), candidate("f", 2, 3, 2),
    )

    /** 16 相位下同一档刺激的两种读数（同一次镜像运行取两列，口径完全对齐）。 */
    private data class Readings(val tail: DoubleArray, val last: DoubleArray)

    /** 镜像：与生产同式（takeLast(TAIL_MEAN_WINDOWS).average()）；公式一致性由 T5 源码锚点＋T6 生产复算钉住。 */
    private fun readingsAt(tier: Int): Readings {
        val tail = DoubleArray(phases)
        val last = DoubleArray(phases)
        for (p in 0 until phases) {
            val r = CalibNet(rankZone, phase = p.toDouble() / phases, phaseAmp = amp)
                .run(Encode.currentOf(tier))
            tail[p] = r.windowRates.takeLast(SnnRanker.TAIL_MEAN_WINDOWS).average()
            last[p] = r.spikeRate
        }
        return Readings(tail, last)
    }

    /** 镜像排序（与生产 RANK_ORDER 同语义；turgor 吃尾均值）。 */
    private fun orderAt(cands: List<RankCandidate>, phase: Double, ampValue: Double): List<String> {
        data class Scored(val id: String, val t: Int, val d: Int, val idx: Int)
        return cands.mapIndexed { i, c ->
            val tier = SnnRanker.stimulusTier(c, scene)
            val r = CalibNet(rankZone, phase = phase, phaseAmp = ampValue).run(Encode.currentOf(tier))
            Scored(
                c.id,
                MapToTier.turgor(r.windowRates.takeLast(SnnRanker.TAIL_MEAN_WINDOWS).average()),
                MapToTier.adaptation(r.adaptSlope),
                i,
            )
        }.sortedWith(compareByDescending<Scored> { it.t }.thenByDescending { it.d }.thenBy { it.idx })
            .map { it.id }
    }

    // ── T1 稳定读数跨相位 CV（核心读数：tier1 ≤5.1%，且各档不比 1404 旧口径差）──
    @Test
    fun `T1_尾均值跨相位CV_四档读数且tier1不超5_1百分比`() {
        println("[1460:CV] zone=$rankZone phases=$phases amp=$amp（口径：尾均值=本轮窗率末尾3窗平均，跨相位 std/mean）")
        for (tier in 0..Encode.MAX_TIER) {
            val r = readingsAt(tier)
            println(
                "[1460:CV] tier=$tier 尾均值CV=${pct(cv(r.tail))} 旧末窗CV=${pct(cv(r.last))} " +
                    "尾均值min=${fmt(r.tail.min())} max=${fmt(r.tail.max())}",
            )
            assertTrue("tier$tier 尾均值CV 必须有限", cv(r.tail).isFinite())
            if (tier > 0) {
                // 真判据：稳定口径必须真改善——不许比 1404 旧末窗口径更差（派工单 R2 红线）。
                assertTrue(
                    "tier$tier 尾均值CV ${pct(cv(r.tail))} 必须严格小于旧末窗CV ${pct(cv(r.last))}",
                    cv(r.tail) < cv(r.last),
                )
            }
        }
        // 目标档：tier1 ≤ 5.1%（828 的 300ms 窗实测上界，派工单 R2 目标）。
        val t1 = readingsAt(1)
        assertTrue("tier1 尾均值CV ${pct(cv(t1.tail))} 必须 ≤5.1%", cv(t1.tail) <= 0.051)
        // 负例守卫：旧末窗口径必须显著差于 5.1%（1404 实测 20.34%）——否则上面目标判据恒真。
        assertTrue("旧末窗 tier1 CV ${pct(cv(t1.last))} 必须 >10%（判据非恒真守卫）", cv(t1.last) > 0.10)
        // tier0 无刺激全程不放：两种口径都恒 0。
        assertEquals("tier0 尾均值必须恒 0", 0.0, mean(readingsAt(0).tail), 0.0)
        assertEquals("tier0 旧末窗必须恒 0", 0.0, mean(readingsAt(0).last), 0.0)
    }

    // ── T2 尾均值经 turgor 切点跨相位锁单档且等于刺激档 ──────────────────────
    @Test
    fun `T2_尾均值经turgor切点跨相位锁单档且等于刺激档`() {
        println("[1460:TIER] 尾均值 → MapToTier.turgor 跨相位档位分布")
        for (tier in 0..Encode.MAX_TIER) {
            val got = IntArray(phases) { p ->
                val r = CalibNet(rankZone, phase = p.toDouble() / phases, phaseAmp = amp)
                    .run(Encode.currentOf(tier))
                MapToTier.turgor(r.windowRates.takeLast(SnnRanker.TAIL_MEAN_WINDOWS).average())
            }
            println("[1460:TIER] tier=$tier 档位序列=${got.joinToString("")} 不同档数=${got.toSet().size}")
            assertTrue("档位必须落在 0..3（tier$tier）", got.all { it in 0..MapToTier.TIER_MAX })
            assertEquals("tier$tier 尾均值跨相位必须锁同一档（不跨切点）", 1, got.toSet().size)
            assertEquals("tier$tier 尾均值映射档必须等于刺激档", tier, got.first())
        }
    }

    // ── T3 排序零回归：生产逐位 [a,b,e,f,c,d]，镜像 16 相位一致 ───────────────
    @Test
    fun `T3_排序零回归_生产逐位结果与16相位镜像一致`() {
        val cands = mixedFixture()
        val baseline = SnnRanker.rankIds(cands, scene, enabled = true)
        println("[1460:RANK] 生产 SnnRanker.rankIds=$baseline")
        // 真判据：6 候选混合夹具逐位保持 1404 的生产排序（R3：候选集合不增删、同输入同输出）。
        assertEquals("排序必须保持 1404 逐位结果", listOf("a", "b", "e", "f", "c", "d"), baseline)
        assertEquals("候选集合不增不删", cands.map { it.id }.sorted(), baseline.sorted())
        val phase0 = orderAt(cands, 0.0, 0.0)
        assertEquals("phase=0/amp=0 镜像排序必须等于生产排序（尾均值口径镜像一致）", baseline, phase0)
        val distinct = mutableSetOf<List<String>>()
        for (p in 0 until phases) {
            val ids = orderAt(cands, p.toDouble() / phases, amp)
            distinct.add(ids)
        }
        println("[1460:RANK] 跨相位不同排序数=${distinct.size}")
        assertEquals("跨相位排序不许变（尾均值口径）", 1, distinct.size)
        assertEquals("跨相位排序必须等于生产排序", baseline, distinct.single())
    }

    // ── T4 开关：默认启用稳定口径；两口径显式请求档位一致（只换读数不改判定）──
    @Test
    fun `T4_回滚开关默认稳定口径_两口径档位一致且候选同集合`() {
        assertTrue("1460 稳定口径必须默认启用", SnnRankSwitch.TAIL_MEAN_READING_DEFAULT)
        val cands = mixedFixture()
        val stable = cands.map { SnnRanker.firingOf(it, scene, tailMeanReading = true) }
        val legacy = cands.map { SnnRanker.firingOf(it, scene, tailMeanReading = false) }
        assertEquals("两口径放电档必须一致（排序零回归的档位前提）", stable.map { it.turgorTier }, legacy.map { it.turgorTier })
        assertEquals("两口径适应档必须一致", stable.map { it.adaptTier }, legacy.map { it.adaptTier })
        assertTrue("档位必须落在 0..3", (stable + legacy).all { it.turgorTier in 0..3 && it.adaptTier in 0..3 })
        val ranked = SnnRanker.rank(cands, scene, enabled = true)
        assertEquals("默认路径同集合", cands.map { it.id }.sorted(), ranked.ids().sorted())
    }

    // ── T5 生产消费点源码锚点（带负例：分支反装/删除都要红） ──────────────────
    @Test
    fun `T5_生产消费点源码锚点_吃尾均值且保留旧口径分支`() {
        val ranker = srcText("SnnRanker.kt")
        val shadow = srcText("ShadowNet.kt")
        // 正例：消费点必须是尾均值，turgor 切在稳定量上。
        assertTrue("排序器必须吃 tailMeanOf(round)", ranker.contains("tailMeanOf(round)"))
        assertTrue("turgor 必须切在稳定量 turgorRate 上", ranker.contains("MapToTier.turgor(turgorRate)"))
        assertTrue("开关必须经 TAIL_MEAN_READING_DEFAULT", ranker.contains("SnnRankSwitch.TAIL_MEAN_READING_DEFAULT"))
        // 负例：不许分支反装（先旧后新）、不许只剩旧口径。
        assertFalse("不许分支反装（读数暗中换回旧末窗）", ranker.contains("if (tailMeanReading) round.spikeRate"))
        assertTrue("回滚分支（旧末窗口径）必须保留", ranker.contains("else round.spikeRate"))
        // 1404 锚点不动：ShadowNet 末窗语义原样；spikeRate 字段仍在生产消费（回滚分支）。
        assertTrue("ShadowNet 末窗 rates.last() 锚点必须原样", shadow.contains("spikeRate = rates.last()"))
        assertFalse("ShadowNet 不得新增训练/学习路径", Regex("train|learn|gradient").containsMatchIn(shadow))
    }

    // ── T6 边界与单轮导出：零放电、单窗轮、生产公式独立复算 ──────────────────
    @Test
    fun `T6_边界_零放电单窗轮与生产公式独立复算`() {
        // 零放电（空事件安静轮）：尾均值读数 0。
        val quiet = ShadowNet("glans").runEvents(emptyList())
        assertEquals(0.0, quiet.spikeRate, 0.0)
        assertEquals("安静轮尾均值必须 0（缺刺激边界）", 0.0, SnnRanker.tailMeanOf(quiet), 0.0)
        // 单窗轮（steps=STEPS_PER_WINDOW，恰 1 个 100ms 窗）：窗数不足 3 ⇒ 尾均值＝唯一窗率＝末窗率（不造数、不外推）。
        val single = ShadowNet("glans").runRound(1.70, steps = LifParams.STEPS_PER_WINDOW)
        assertEquals("单窗轮尾均值必须等于唯一窗率", single.windowRates[0], SnnRanker.tailMeanOf(single), 0.0)
        assertEquals("单窗轮尾均值必须等于末窗率", single.spikeRate, SnnRanker.tailMeanOf(single), 0.0)
        // 单轮导出：生产公式与独立重算逐字同值（不是跨轮平均、不是 16 相位平均）。
        val full = ShadowNet("glans").runRound(1.70)
        assertEquals(
            "尾均值必须等于本轮末尾3窗独立重算（单轮内导出）",
            full.windowRates.takeLast(3).average(),
            SnnRanker.tailMeanOf(full),
            0.0,
        )
        // 确定性：同输入两轮帧逐字相同（ShadowRound 无 equals，按 frame 比对）。
        assertEquals(full.frame(), ShadowNet("glans").runRound(1.70).frame())
    }
}

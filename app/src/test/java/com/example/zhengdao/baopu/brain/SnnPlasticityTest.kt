// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零五批 · SNN 排序可塑性 v0 判据测试（R1–R6）。
package com.example.zhengdao.baopu.brain

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.profile.CardDecision
import com.example.zhengdao.baopu.state.profile.CardDecisionInput
import com.example.zhengdao.baopu.state.profile.CardKind
import com.example.zhengdao.baopu.state.profile.CardOutcome
import com.example.zhengdao.baopu.state.profile.LeftPhaseBridge
import com.example.zhengdao.baopu.state.profile.SceneCounters
import com.example.zhengdao.baopu.state.profile.UserMood
import com.example.zhengdao.baopu.state.profile.UserPressure
import com.example.zhengdao.baopu.state.profile.UserState
import com.example.zhengdao.baopu.state.profile.UserTimeBudget
import com.example.zhengdao.baopu.state.profile.UserValueAxis
import com.example.zhengdao.baopu.state.profile.UserValueWeight
import com.example.zhengdao.baopu.state.profile.UserValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SnnPlasticityTest {

    private val brainDir = "app/src/main/java/com/example/zhengdao/baopu/brain/"

    /** 受控可学习样本：放电档全同 ⇒ 出厂基线按原序，规则基线按相关度降序，真反馈 +1 给高档。 */
    private fun learnableSamples(count: Int = 4): List<PlasticSample> = (0 until count).map { k ->
        val candidates = (0..3).map { i ->
            RankCandidate("s$k-c$i", relevanceTier = i, urgencyTier = 1, ruleTier = i)
        }
        val ruleOrder = candidates.sortedByDescending { it.relevanceTier }.map { it.id }
        val feedback = candidates.associate { it.id to (if (it.relevanceTier >= 2) 1 else -1) }
        PlasticSample("s$k", candidates, RankScene(1, 1), ruleOrder, feedback)
    }

    private val flatFiring: (RankCandidate, RankScene) -> RankFiring = { _, _ -> RankFiring(1, 1) }

    // ── R1 可塑性机制：学习规则确实更新排序权重，且确定性可回放 ─────────────────
    @Test
    fun `R1 出厂权重与933排序键严格等价`() {
        val scene = RankScene(2, 1)
        val input = (0..5).map { i ->
            RankCandidate("c$i", (i * 3) % 4, (i + 2) % 4, (3 - i + 4) % 4)
        }
        val expected = SnnRanker.rank(input, scene).ids()
        val actual = SnnPlasticLearner.orderOf(
            PlasticSample("eq", input, scene, expected, emptyMap()),
            PlasticWeights.BASELINE,
            input.map { SnnRanker.firingOf(it, scene) },
        )
        assertEquals("出厂权重必须与 933 字典序逐位等价", expected, actual)
        assertEquals(4, PlasticWeights.BASELINE.turgorW)
        assertEquals(1, PlasticWeights.BASELINE.adaptW)
    }

    @Test
    fun `R1 离线学习更新排序权重且同seed逐字可回放`() {
        val samples = learnableSamples()
        val a = SnnPlasticLearner.learn(samples, seed = 77L, firingOf = flatFiring)
        val b = SnnPlasticLearner.learn(samples, seed = 77L, firingOf = flatFiring)
        assertFalse("学习后权重应改变", a.final == PlasticWeights.BASELINE)
        assertTrue("可学习夹具应有提升", a.improved)
        assertEquals("同 seed 逐字可回放", a.replayLine(), b.replayLine())
        assertEquals("同 seed 每步读数逐字一致", a.history.map { it.line() }, b.history.map { it.line() })
        assertEquals(samples.size, a.steps)
        assertEquals(samples.size, a.history.size)
    }

    @Test
    fun `R1 权重有界且RPE三值之外当场红`() {
        val samples = learnableSamples(12)
        val t = SnnPlasticLearner.learn(samples, seed = 123L, firingOf = flatFiring)
        val w = t.final
        assertTrue(w.turgorW in 0..6 && w.adaptW in 0..6)
        assertTrue(w.relevanceW in 0..3 && w.urgencyW in 0..3 && w.ruleW in 0..3)
        assertEquals(PlasticModulator.NEGATIVE, PlasticModulator.of(-1))
        assertEquals(PlasticModulator.NEUTRAL, PlasticModulator.of(0))
        assertEquals(PlasticModulator.POSITIVE, PlasticModulator.of(1))
        val bad = runCatching { PlasticModulator.of(2) }.exceptionOrNull()
        assertNotNull("神经调质只收三值", bad)
        assertTrue(bad is IllegalStateException)
    }

    // ── R2 反馈＋度量＋规则排序基线 ─────────────────────────────────────────────
    @Test
    fun `R2 真反馈三值与度量基线对照`() {
        val sample = learnableSamples(1).single()
        val wrong = listOf("s0-c0", "s0-c1", "s0-c2", "s0-c3")
        val right = sample.ruleOrder
        assertEquals(-1, PlasticMetrics.rewardOf(sample, wrong))
        assertEquals(1, PlasticMetrics.rewardOf(sample, right))
        val neutral = sample.copy(proxyFeedback = emptyMap())
        assertEquals(0, PlasticMetrics.rewardOf(neutral, right))
        val aWrong = PlasticMetrics.of(sample, wrong)
        val aRight = PlasticMetrics.of(sample, right)
        assertEquals(1.0, aRight.agreement!!, 1e-9)
        assertTrue("学后一致率应严格高于基线", aRight.agreement!! > aWrong.agreement!!)
        assertTrue("学后获选质量应不低于基线", aRight.quality!! >= aWrong.quality!!)
        assertEquals(null, RankAgreement.concordance(listOf("a"), listOf("a")))
    }

    @Test
    fun `R2 学完没用就如实写没用`() {
        // 放电档与规则序完全无关且反馈全缺 ⇒ 无可学习信号，不许挑 seed 凑提升。
        val flat = (0 until 4).map { k ->
            val cs = (0..3).map { i -> RankCandidate("f$k-$i", i, 1, i) }
            PlasticSample("f$k", cs, RankScene(1, 1), cs.sortedByDescending { it.ruleTier }.map { it.id }, emptyMap())
        }
        val t = SnnPlasticLearner.learn(flat, firingOf = flatFiring)
        assertFalse("没有反馈信号时不得虚报提升", t.improved)
        assertTrue("replayLine 必须如实写没用", t.replayLine().contains("improved=没用"))
    }

    // ── R3 不改判定边界：判定与现行排序对影子学习零感知 ──────────────────────────
    @Test
    fun `R3 影子学习前后弹卡判定与左相现行排序逐字一致`() {
        val state = UserState(
            mood = UserMood.CALM,
            pressure = UserPressure.LOW,
            timeBudget = UserTimeBudget.PLENTY,
        )
        val values = UserValues(
            userWeights = UserValueAxis.entries.map { axis ->
                UserValueWeight(axis = axis, level = if (axis == UserValueAxis.FAMILY) 3 else 1)
            },
            observedAtMs = 1_000L,
        )
        val input = CardDecisionInput(CardKind.NORMAL, values, state, SceneCounters(0, 0))
        val cardBefore = CardDecision.decide(input, 1_000L)
        val leftBefore = LeftPhaseBridge.orderOptions(listOf("好", "可以", "再想想", "不"), state)
        val rankBefore = SnnRanker.rank(learnableSamples(1).single().candidates, RankScene(1, 1)).toString()

        SnnPlasticLearner.learn(learnableSamples(), firingOf = flatFiring)

        assertEquals(cardBefore, CardDecision.decide(input, 1_000L))
        assertEquals(leftBefore, LeftPhaseBridge.orderOptions(listOf("好", "可以", "再想想", "不"), state))
        assertEquals(rankBefore, SnnRanker.rank(learnableSamples(1).single().candidates, RankScene(1, 1)).toString())
        assertTrue(cardBefore is CardOutcome.Show || cardBefore is CardOutcome.Hold || cardBefore is CardOutcome.Skip)
    }

    // ── R4 默认关 / 影子路 / 可回滚 / 可复现 ────────────────────────────────────
    @Test
    fun `R4 默认关零写盘且开启后写影子账回滚复原`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "zd1405-plastic-${System.nanoTime()}")
        try {
            assertFalse("必须默认关", SnnPlasticityWiring.ENABLED_DEFAULT)
            val feeds = listOf(
                ShadowFeed("z1", proxyTier = 3, stimulusTier = 3),
                ShadowFeed("z2", proxyTier = 1, stimulusTier = 2),
                ShadowFeed("z3", proxyTier = 2, stimulusTier = 1),
            )
            assertEquals(0, SnnPlasticityWiring.onRunSettled(dir, 7L, feeds))
            assertFalse("关时不许建目录", dir.exists())
            assertEquals(SnnPlasticityWiring.ABSENT, SnnPlasticityWiring.snapshotLine())
            assertEquals(PlasticWeights.BASELINE, SnnPlasticityWiring.weights())

            val off = SnnPlasticityWiring.onRunSettled(dir, 7L, feeds, enabled = true)
            assertEquals(1, off)
            assertTrue("影子账必须落一行", ShadowRecorder.plasticityFile(dir).isFile)
            assertEquals(1, ShadowRecorder.plasticityFile(dir).readLines().size)
            assertFalse("回显须非 absent", SnnPlasticityWiring.snapshotLine() == SnnPlasticityWiring.ABSENT)
            val a = SnnPlasticityWiring.replay(7L, feeds).replayLine()
            val b = SnnPlasticityWiring.replay(7L, feeds).replayLine()
            assertEquals("纯计算回放逐字一致", a, b)

            SnnPlasticityWiring.rollback()
            assertEquals(PlasticWeights.BASELINE, SnnPlasticityWiring.weights())
            assertEquals(SnnPlasticityWiring.ABSENT, SnnPlasticityWiring.snapshotLine())
            assertEquals("回滚后行为与现状一致", a, SnnPlasticityWiring.replay(7L, feeds).replayLine())
        } finally {
            ShadowRecorder.plasticityFile(dir).delete()
            dir.delete()
            SnnPlasticityWiring.rollback()
        }
    }

    @Test
    fun `R4 空feeds不写盘且样本同集合断言`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "zd1405-empty-${System.nanoTime()}")
        try {
            assertEquals(0, SnnPlasticityWiring.onRunSettled(dir, 1L, emptyList(), enabled = true))
            assertFalse("空 feeds 不建目录", dir.exists())
            val bad = runCatching {
                PlasticSample(
                    "bad",
                    listOf(RankCandidate("a", 1, 1, 1)),
                    RankScene(1, 1),
                    listOf("b"),
                    emptyMap(),
                )
            }.exceptionOrNull()
            assertNotNull("样本候选集与规则基线必须同集合", bad)
        } finally {
            SnnPlasticityWiring.rollback()
        }
    }

    // ── 学后复标定：64 vs 128 vs 256 同预算对照 ────────────────────────────────
    @Test
    fun `复标定 64 128 256 同预算读数齐且结论自洽`() {
        val verdict = SnnPlasticScaleBench.benchmark(learnableSamples(2), seed = 77L)
        assertEquals(listOf(64, 128, 256), verdict.rows.map { it.size })
        assertEquals("三规模活跃步预算必须相同", 1, verdict.rows.map { it.activeSteps }.distinct().size)
        assertTrue("结论必须与读数自洽", verdict.reason.contains(if (verdict.expandSupported) "支持" else "没用"))
        verdict.rows.forEach { row ->
            assertTrue("每行都带可回放读数", row.line().contains("N=${row.size}|steps=${row.activeSteps}"))
        }
    }

    // ── R5/R6 源码门禁：硬规七＋brain 包既有硬边界 ──────────────────────────────
    @Test
    fun `R5 R6 新增brain文件全internal且不破零依赖零时钟唯写口`() {
        val added = listOf(
            "SnnPlasticity.kt", "SnnPlasticLearner.kt",
            "SnnPlasticScaleBench.kt", "SnnPlasticityWiring.kt",
        )
        val exported = Regex("^(?:class|data class|enum class|interface|object|fun|val|const val)\\s")
        for (name in added) {
            val src = SrcRoots.find(brainDir + name).readText(Charsets.UTF_8)
            assertTrue("$name 超 240 行预算", src.lines().size <= 240)
            src.lines().forEach { line ->
                if (line.startsWith(" ") || line.startsWith("}")) return@forEach
                assertFalse("$name 顶层声明必须 internal/private：$line", exported.containsMatchIn(line))
            }
            val code = src.substringAfter("package ")
            assertFalse("$name 不许 Random(", "Random(" in code)
            for (tok in listOf("currentTimeMillis", "nanoTime", "android.", "Context")) {
                assertFalse("$name 不得出现 $tok", tok in src)
            }
            if (name != "SnnPlasticityWiring.kt") {
                for (tok in listOf("appendText", "writeText", "writeBytes", "createNewFile")) {
                    assertFalse("$name 不许写盘", tok in code)
                }
            }
        }
        val recorder = SrcRoots.find(brainDir + "ShadowRecorder.kt").readText(Charsets.UTF_8)
        assertTrue("写盘口仍唯一在 ShadowRecorder", "recordPlasticity" in recorder && "appendText" in recorder)
    }
}

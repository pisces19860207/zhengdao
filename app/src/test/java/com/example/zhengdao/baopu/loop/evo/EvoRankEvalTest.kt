// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零六批 · 786 排序判分与闭集扩展判据测试（判据对真实行为，不只对源码正则）。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.brain.PlasticSample
import com.example.zhengdao.baopu.brain.PlasticWeights
import com.example.zhengdao.baopu.brain.RankCandidate
import com.example.zhengdao.baopu.brain.RankScene
import com.example.zhengdao.baopu.brain.SnnPlasticLearner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EvoRankEvalTest {

    /** 与生产接线同构的样本：相关度＝规则档，放电档全同 ⇒ 出厂序＝原序、规则序＝相关度降序。 */
    private fun sample(): PlasticSample {
        val candidates = listOf(
            RankCandidate("z1", relevanceTier = 0, urgencyTier = 0, ruleTier = 0),
            RankCandidate("z2", relevanceTier = 0, urgencyTier = 0, ruleTier = 0),
            RankCandidate("z3", relevanceTier = 1, urgencyTier = 0, ruleTier = 1),
        )
        val ruleOrder = candidates.sortedByDescending { it.ruleTier }.map { it.id }
        return PlasticSample("s", candidates, RankScene(0, 0), ruleOrder, emptyMap())
    }

    private fun proof(a0: Double, a1: Double, q0: Double, q1: Double): SnnRankEvalProof =
        SnnRankEvalProof.of(a0, a1, q0, q1, seed = 7L, steps = 1, samples = 1)!!

    // ── 786 排序判分三态闸 ───────────────────────────────────────────────────────
    @Test
    fun `786排序判分三态闸严格口径`() {
        val up = proof(0.5, 1.0, 0.5, 0.5)
        assertEquals(GraderAuthority.SNN_RANK_786, up.grader)
        assertEquals("786-snn-rank-eval", GraderAuthority.SNN_RANK_786.wire)
        assertEquals(EvoEvalVerdict.ACTUAL_IMPROVEMENT, EvoRankEvalGate.verdict(up))
        assertTrue(EvoRankEvalGate.passed(up))
        val flat = proof(0.5, 0.5, 0.5, 0.5)
        assertEquals("一致率不升就是无改善", EvoEvalVerdict.NO_IMPROVEMENT, EvoRankEvalGate.verdict(flat))
        val down = proof(0.5, 0.4, 0.5, 0.5)
        assertEquals("一致率降就是退步", EvoEvalVerdict.REGRESSION, EvoRankEvalGate.verdict(down))
        val qualityDown = proof(0.5, 0.9, 0.5, 0.3)
        assertEquals("获选质量降也是退步", EvoEvalVerdict.REGRESSION, EvoRankEvalGate.verdict(qualityDown))
        assertNull("读数缺失不许产证明", SnnRankEvalProof.of(Double.NaN, 1.0, 0.5, 0.5, 7L, 1, 1))
        assertTrue(
            "与学习器 isImproved 同口径",
            SnnPlasticLearner.isImproved(0.5, 1.0, 0.5, 0.5) == EvoRankEvalGate.passed(up),
        )
    }

    // ── EvoGuard 按证据形态分派（叙事行为逐字不变） ──────────────────────────────
    @Test
    fun `EvoGuard按证据形态分派且禁模型自评`() {
        val rankProposal = EvoProposal(
            id = "p-rank",
            changes = listOf(ParamChange(EvoParamKey.SNN_RANK_REL, 0, 1)),
            counterexamples = listOf(EvoCounterexample("ce", "规则序 z3 在影子序 z1 之前", "影子序落后 2 位")),
            evaluation = proof(0.5, 1.0, 0.5, 0.5),
        )
        assertTrue("合格排序提案必须零违规", EvoGuard.violations(rankProposal).isEmpty())
        assertEquals(
            "无改善的排序提案必须被拦",
            listOf(EvoViolation.EVAL_NO_IMPROVEMENT),
            EvoGuard.violations(rankProposal.copy(evaluation = proof(0.5, 0.5, 0.5, 0.5))),
        )
        assertEquals(
            "退步的排序提案必须被拦",
            listOf(EvoViolation.EVAL_REGRESSION),
            EvoGuard.violations(rankProposal.copy(evaluation = proof(0.5, 0.4, 0.5, 0.5))),
        )
        assertEquals(
            "缺判分读数必须被拦",
            listOf(EvoViolation.NO_EVAL_PROOF),
            EvoGuard.violations(rankProposal.copy(evaluation = null)),
        )
        val narrative = EvoFixtures.proposal()
        assertTrue(EvoGuard.violations(narrative).isEmpty())
        assertTrue(
            "叙事提案模型自评照样红（既有行为不变）",
            EvoGuard.violations(narrative, graderWire = "模型自评").contains(EvoViolation.GRADER_NOT_786),
        )
        assertTrue("统一闸口对叙事证据同判", EvoEvalGate.passed(narrative.evaluation as EvoEvalEvidence))
        assertFalse(EvoEvalGate.passed(null))
    }

    // ── 参数闭集扩展与旧参数兼容 ────────────────────────────────────────────────
    @Test
    fun `闭集扩展为四项且旧三项行为逐字保持`() {
        val spec = EvoParamRegistry.spec(EvoParamKey.SNN_RANK_REL)
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0), spec.ladder)
        assertEquals(0, spec.currentGrade)
        assertEquals("出厂档必须等于 BASELINE 相关度权重", PlasticWeights.BASELINE.relevanceW.toDouble(), spec.currentValue(), 1e-9)
        assertEquals("旧三项梯子逐字保持", listOf(0.10, 0.15, 0.20, 0.25, 0.30), EvoParamRegistry.spec(EvoParamKey.UNKNOWN_RATIO_LIMIT).ladder)
        assertEquals(listOf(3.0, 4.0, 5.0, 6.0, 7.0), EvoParamRegistry.spec(EvoParamKey.FIVE_APPROVALS_N).ladder)
        assertEquals(listOf(1.0, 2.0, 3.0), EvoParamRegistry.spec(EvoParamKey.CONFLICT_SURFACE_MIN).ladder)
        assertEquals(2, EvoParamRegistry.spec(EvoParamKey.UNKNOWN_RATIO_LIMIT).currentGrade)
        assertEquals(2, EvoParamRegistry.spec(EvoParamKey.FIVE_APPROVALS_N).currentGrade)
        assertEquals(0, EvoParamRegistry.spec(EvoParamKey.CONFLICT_SURFACE_MIN).currentGrade)
        val change = ParamChange(EvoParamKey.SNN_RANK_REL, 0, 1)
        assertEquals(1, change.steps())
        assertEquals(1.0, change.toValue(), 1e-9)
        assertEquals("一档ParamChange过硬闸（幅度校验）", 0, EvoGuard.violations(EvoFixtures.proposal(changes = listOf(change))).count {
            it == EvoViolation.STEP_TOO_LARGE || it == EvoViolation.INVALID_VALUE
        })
        assertTrue("配置补丁认新键", EvoGuard.patchViolations(mapOf("SNN_RANK_REL" to "2")).isEmpty())
        assertTrue(
            "配置补丁拒梯外值",
            EvoGuard.patchViolations(mapOf("SNN_RANK_REL" to "0.5")).contains(EvoViolation.INVALID_VALUE),
        )
        assertTrue(GraderAuthority.knows(GraderAuthority.NARRATIVE_786.wire))
        assertTrue(GraderAuthority.knows(GraderAuthority.SNN_RANK_786.wire))
        assertFalse("786 家族之外一律不认", GraderAuthority.knows("模型自评"))
    }

    // ── 真实逆序反例推导（确定性、逐字可复核） ──────────────────────────────────
    @Test
    fun `真实逆序反例确定性推导且逐字可复核`() {
        val s = sample()
        val a = EvoRankEvidence.inversionsOf(s, PlasticWeights.BASELINE)
        val b = EvoRankEvidence.inversionsOf(s, PlasticWeights.BASELINE)
        assertEquals("同输入逐字一致", a, b)
        assertEquals("出厂基线应有 2 条真实逆序", 2, a.size)
        assertTrue(a.all { it.beforeId == "z3" })
        val ce = EvoRankEvidence.counterexample(9L, a.first())
        assertEquals("snn-inv:9:z3:z1", ce.id)
        assertEquals("round=9 规则序 z3→z1", ce.input)
        assertTrue("观察值必须带位差且逐字可复核", ce.observed == "影子序 z1→z3（落后 2 位）" || ce.observed == "影子序 z2→z3（落后 1 位）")
        val projected = PlasticWeights.BASELINE.adjusted(2, 1)
        val after = EvoRankEvidence.inversionsOf(s, projected)
        assertNotEquals("投影改权重必须改变逆序集合", a, after)
        val candidate = PlasticParamCandidate(
            from = PlasticWeights.BASELINE,
            to = projected,
            evidence = PlasticityEvidence(7L, 1, 0.5, 1.0, 0.5, 0.5, true),
            counterexamples = listOf(ce),
        )
        val lines = candidate.cardLines
        assertEquals(3, lines.size)
        assertTrue("三行卡必须合规", EvoPlasticityCandidate.cardViolations(candidate).isEmpty())
        assertTrue(
            "改什么一行必须带 SNN 权重读数（1405 候选卡格式）",
            lines[0].contains("SNN排序权重") && lines[0].contains("rel=1"),
        )
    }
}

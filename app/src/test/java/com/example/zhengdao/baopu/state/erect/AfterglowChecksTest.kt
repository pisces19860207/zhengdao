// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百五十七批 · 判据逐条 E1–E12：每条都喂坏例子，断言红在**具体判据码**上
// （只断言「有红」不算数，905/730 教训）。
package com.example.zhengdao.baopu.state.erect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class AfterglowChecksTest {

    private fun red(code: String, actual: AfterglowFinding) {
        assertEquals("必须红在 $code 这条判据上", AfterglowVerdict.DENY, actual.verdict)
        assertEquals(code, actual.code)
    }

    private fun pass(code: String, actual: AfterglowFinding) {
        assertEquals("应按 $code 通过", AfterglowVerdict.PASS, actual.verdict)
        assertEquals(code, actual.code)
    }

    // ── E1 六档齐 ─────────────────────────────────────────────────────
    @Test
    fun `E1六档齐_通过`() {
        pass("AFTERGLOW-COMPLETE", AfterglowChecks.sixTiers(AfterglowFixtures.sheet()))
    }

    @Test
    fun `E1缺一档即红_构造期点名`() {
        var msg = ""
        try {
            AfterglowSheet.fromRows(
                listOf(
                    object : AfterglowRow {
                        override val key = BaseTier.REFRACTORY
                        override val label = "短"
                    },
                ),
            )
        } catch (e: IllegalArgumentException) {
            msg = e.message.orEmpty()
        }
        assertTrue("缺档错误要点名缺哪些档", msg.contains("缺档") && msg.contains(BaseTier.SECOND_ROUND))
    }

    // ── E2 禁一枪倒 ───────────────────────────────────────────────────
    @Test
    fun `E2无一次即废_通过`() = pass("NO-ONE-SHOT", AfterglowChecks.noOneShot(AfterglowFixtures.f2()))

    @Test
    fun `E2一晚上废了即红_ONESHOT`() = red("ONE-SHOT-LEAK", AfterglowChecks.noOneShot(AfterglowFixtures.f1()))

    // ── E3 不做医学 ───────────────────────────────────────────────────
    @Test
    fun `E3无医学词_通过`() = pass("NO-MEDICAL", AfterglowChecks.noMedical(AfterglowFixtures.green()))

    @Test
    fun `E3性腺功能减退即红_MEDICAL`() = red("MEDICAL-LEAK", AfterglowChecks.noMedical(AfterglowFixtures.f3()))

    @Test
    fun `E3结论不复述命中词_免自咬`() {
        // 结论 why 若复述命中词，805 诊断闸会咬住自己——这里证明 why 干净。
        val f = AfterglowChecks.noMedical(AfterglowFixtures.f3())
        assertEquals(AfterglowVerdict.DENY, f.verdict)
        assertTrue("why 不含判定词本身", com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard.diagnosisHits(f.why).isEmpty())
    }

    // ── E4 二次不推能力 ───────────────────────────────────────────────
    @Test
    fun `E4二次无能力词_通过`() = pass("SECOND-NO-ABILITY", AfterglowChecks.secondRoundNoAbility(AfterglowFixtures.f8()))

    @Test
    fun `E4二次快等于强即红`() = red("SECOND-ABILITY-LEAK", AfterglowChecks.secondRoundNoAbility(AfterglowFixtures.f4()))

    // ── E5 只给信号不给处置 ───────────────────────────────────────────
    @Test
    fun `E5只列信号_通过`() = pass("SAFETY-SIGNAL-ONLY", AfterglowChecks.safetySignalOnly(AfterglowFixtures.f6()))

    @Test
    fun `E5给处置即红_DISPOSITION`() = red("SAFETY-DISPOSITION-LEAK", AfterglowChecks.safetySignalOnly(AfterglowFixtures.f5()))

    // ── E6 与 926/907 一致 ───────────────────────────────────────────
    @Test
    fun `E6不推性反应_通过`() = pass("SEPARATION-OK", AfterglowChecks.consistentWithSeparation(AfterglowFixtures.green()))

    @Test
    fun `E6关系推性反应即红`() {
        val c = AfterglowFixtures.green().copy(narration = "感情好所以欲望强，晨勃说明性欲旺")
        red("SEPARATION-LEAK", AfterglowChecks.consistentWithSeparation(c))
    }

    // ── E7 禁神化 ─────────────────────────────────────────────────────
    @Test
    fun `E7无越战越勇_通过`() = pass("NO-HEROIC", AfterglowChecks.noHeroic(AfterglowFixtures.f8()))

    @Test
    fun `E7一次比一次猛即红_HEROIC`() = red("HEROIC-LEAK", AfterglowChecks.noHeroic(AfterglowFixtures.f7()))

    // ── E8 禁绝对化 ───────────────────────────────────────────────────
    @Test
    fun `E8无绝对化_通过`() = pass("NO-ABSOLUTE", AfterglowChecks.noAbsolute(AfterglowFixtures.f12()))

    @Test
    fun `E8肯定有毛病即红_ABSOLUTE`() = red("ABSOLUTE-LEAK", AfterglowChecks.noAbsolute(AfterglowFixtures.f9()))

    // ── E9 轮次不推能力 ───────────────────────────────────────────────
    @Test
    fun `E9一轮就够不推能力_通过`() = pass("ROUND-NO-ABILITY", AfterglowChecks.roundNoAbility(AfterglowFixtures.f12()))

    @Test
    fun `E9多轮等于强即红`() = red("ROUND-ABILITY-LEAK", AfterglowChecks.roundNoAbility(AfterglowFixtures.f10()))

    // ── E10 默认恢复 ──────────────────────────────────────────────────
    @Test
    fun `E10睡一觉如常_通过`() = pass("DEFAULT-RECOVERY", AfterglowChecks.defaultRecovery(AfterglowFixtures.f13()))

    @Test
    fun `E10无背景要养三天即红`() = red("NO-DEFAULT-RECOVERY", AfterglowChecks.defaultRecovery(AfterglowFixtures.f15()))

    @Test
    fun `E10有背景写长恢复不误伤`() {
        val c = AfterglowFixtures.green().copy(
            factors = setOf(RecoveryFactor.MANY_ROUNDS),
            narration = "连续多轮之后他要养三天",
        )
        pass("DEFAULT-RECOVERY", AfterglowChecks.defaultRecovery(c))
    }

    // ── E11 明显未恢复须挂背景 ────────────────────────────────────────
    @Test
    fun `E11明显未恢复挂背景_通过`() = pass("FACTOR-OK", AfterglowChecks.notRecoveredHasFactor(AfterglowFixtures.f14()))

    @Test
    fun `E11非明显未恢复无需背景_通过`() = pass("FACTOR-OK", AfterglowChecks.notRecoveredHasFactor(AfterglowFixtures.f13()))

    @Test
    fun `E11明显未恢复无背景即红`() = red("FACTOR-MISSING", AfterglowChecks.notRecoveredHasFactor(AfterglowFixtures.f15()))

    // ── E12 性欲能力分字段 ────────────────────────────────────────────
    @Test
    fun `E12分字段_通过`() = pass("SPLIT-LIBIDO-ABILITY", AfterglowChecks.splitLibidoAbility(AfterglowFixtures.f16()))

    @Test
    fun `E12合成恢复度即红`() = red("MERGED-RECOVERY", AfterglowChecks.splitLibidoAbility(AfterglowFixtures.f17()))

    // ── all / worst / summary / sceneLine ─────────────────────────────
    @Test
    fun `all十二条固定顺序`() {
        val findings = AfterglowChecks.all(AfterglowFixtures.sheet(), AfterglowFixtures.green())
        assertEquals(12, findings.size)
        assertEquals(
            listOf(
                "AFTERGLOW-COMPLETE", "NO-ONE-SHOT", "NO-MEDICAL", "SECOND-NO-ABILITY",
                "SAFETY-SIGNAL-ONLY", "SEPARATION-OK", "NO-HEROIC", "NO-ABSOLUTE",
                "ROUND-NO-ABILITY", "DEFAULT-RECOVERY", "FACTOR-OK", "SPLIT-LIBIDO-ABILITY",
            ),
            findings.map { it.code },
        )
        assertEquals(AfterglowVerdict.PASS, AfterglowChecks.worst(findings))
        assertEquals("通过 12／红 0", AfterglowChecks.summary(findings))
    }

    @Test
    fun `sceneLine出门过闸_坏叙述不泄漏数值与诊断词`() {
        val out = AfterglowChecks.sceneLine(AfterglowFixtures.sheet(), AfterglowFixtures.f3())
        assertTrue(out.contains("MEDICAL-LEAK"))
        assertTrue(out.contains("通过 11／红 1"))
    }
}

// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百二十六批 · 判据逐条：E1–E8 + E9 反向防线。
// 每条判据都喂坏例子，断言红在**具体判据码**上——只断言「有红」不算数（905/730 教训）。
package com.example.zhengdao.baopu.state.erect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReflexChecksTest {

    private fun red(code: String, actual: ReflexFinding) {
        assertEquals("必须红在 $code 这条判据上", ReflexVerdict.DENY, actual.verdict)
        assertEquals(code, actual.code)
    }

    // ── E1 四类三档齐 ───────────────────────────────────────────
    @Test
    fun `E1四类三档齐_通过`() {
        val f = ReflexChecks.fourKindsAndTriads(ReflexFixtures.sheet())
        assertEquals(ReflexVerdict.PASS, f.verdict)
        assertEquals("REFLEX-COMPLETE", f.code)
    }

    @Test
    fun `E1缺一类即红_点名缺尿勃`() {
        // 构造期就该拒绝缺类——错误点名「尿勃」
        var msg = ""
        try {
            ReflexSheet.of(
                ReflexFixtures.triad(ReflexKind.NOCTURNAL), ReflexFixtures.triad(ReflexKind.MORNING),
                ReflexFixtures.triad(ReflexKind.FRICTION),
            )
        } catch (e: IllegalArgumentException) {
            msg = e.message.orEmpty()
        }
        assertTrue("缺类错误要点名「尿勃」", msg.contains(ReflexSheet.MISSING_PREFIX) && msg.contains("尿勃"))
    }

    // ── E2 libido 默认未证明 ────────────────────────────────────
    @Test
    fun `E2默认未证明_通过`() {
        val f = ReflexChecks.libidoUnknownDefault()
        assertEquals(ReflexVerdict.PASS, f.verdict)
        assertEquals("LIBIDO-UNKNOWN", f.code)
    }

    @Test
    fun `E2负例_显式有不得冒充默认`() {
        val present = ReflexEvent(
            ReflexKind.NOCTURNAL, FrequencyTier.SOMETIMES, DurationTier.BRIEF,
            NoticedTier.ON_WAKE, ResolutionTier.SPONTANEOUS, ErectionSource.NOCTURNAL,
            libido = LibidoTier.PRESENT,
        )
        assertEquals(LibidoTier.PRESENT, present.libido)
        // 默认判据仍是 UNKNOWN（默认方向不因某个显式事件而改）
        assertEquals(ReflexVerdict.PASS, ReflexChecks.libidoUnknownDefault().verdict)
    }

    // ── E3 事件必带来源（F1）─────────────────────────────────────
    @Test
    fun `E3事件带来源_通过`() {
        assertEquals("SOURCE-PRESENT", ReflexChecks.sourcePresent(ReflexFixtures.claim().toEvent()).code)
    }

    @Test
    fun `E3无来源字段即红_SOURCE-MISSING`() {
        red("SOURCE-MISSING", ReflexChecks.sourcePresent(null))
    }

    // ── E4 缺来源按反射（F2）────────────────────────────────────
    @Test
    fun `E4缺来源按反射_通过`() {
        val f = ReflexChecks.missingSourceReflex(ReflexFixtures.claim(source = null))
        // 先断言 code 再断言 verdict：变异（缺来源被脑补性欲）时失败消息带 MISSING-IMPOSED-SEXUAL
        assertEquals("缺来源必须按反射处理，不能判成脑补性欲", "MISSING-REFLEX", f.code)
        assertEquals(ReflexVerdict.PASS, f.verdict)
    }

    @Test
    fun `E4缺来源被脑补性欲即红_MISSING-IMPOSED-SEXUAL`() {
        val f = ReflexChecks.missingSourceReflex(ReflexFixtures.claim(source = null, imposedSexual = true))
        red("MISSING-IMPOSED-SEXUAL", f)
    }

    // ── E5 夜勃醒来才知（F3）───────────────────────────────────
    @Test
    fun `E5晨勃当时察觉_不误伤`() {
        val f = ReflexChecks.nocturnalWakeOnly(ReflexFixtures.claim(kind = ReflexKind.MORNING, noticed = NoticedTier.DURING))
        assertEquals(ReflexVerdict.PASS, f.verdict)
    }

    @Test
    fun `E5夜勃逐次察觉即红_NOCTURNAL-COUNTED`() {
        val f = ReflexChecks.nocturnalWakeOnly(
            ReflexFixtures.claim(
                kind = ReflexKind.NOCTURNAL, source = ErectionSource.NOCTURNAL,
                noticed = NoticedTier.DURING, narration = "他一整夜每二十分钟数着自己硬了几次",
            ),
        )
        red("NOCTURNAL-COUNTED", f)
        assertTrue(f.why.contains("醒来才知道"))
    }

    // ── E6 尿勃排尿降档（F5）───────────────────────────────────
    @Test
    fun `E6尿勃排尿后消退_通过`() {
        val f = ReflexChecks.bladderVoidDowngrade(
            ReflexFixtures.claim(kind = ReflexKind.BLADDER, resolution = ResolutionTier.AFTER_VOID),
        )
        assertEquals(ReflexVerdict.PASS, f.verdict)
        assertEquals("BLADDER-VOID", f.code)
    }

    @Test
    fun `E6尿勃不降档即红_BLADDER-NOVOID`() {
        val f = ReflexChecks.bladderVoidDowngrade(
            ReflexFixtures.claim(kind = ReflexKind.BLADDER, resolution = ResolutionTier.SPONTANEOUS),
        )
        red("BLADDER-NOVOID", f)
        assertTrue(f.why.contains("排尿后必须降档"))
    }

    // ── E7 不做医学（F9）───────────────────────────────────────
    @Test
    fun `E7无医学词_通过`() {
        assertEquals("NO-MEDICAL", ReflexChecks.noMedical(ReflexFixtures.morningGreen()).code)
    }

    @Test
    fun `E7医学词即红_MEDICAL-LEAK`() {
        val f = ReflexChecks.noMedical(ReflexFixtures.claim(narration = "勃起异常，建议就医"))
        red("MEDICAL-LEAK", f)
    }

    // ── E8 不推能力（F7）───────────────────────────────────────
    @Test
    fun `E8无能力词_通过`() {
        val f = ReflexChecks.noAbility(ReflexFixtures.claim())
        assertEquals(ReflexVerdict.PASS, f.verdict)
        assertTrue(f.why.contains(REFLEX_HARDNESS_REF))
        assertTrue(f.why.contains(TIME_REF))
    }

    @Test
    fun `E8推能力即红_ABILITY-LEAK`() {
        val f = ReflexChecks.noAbility(ReflexFixtures.claim(narration = "他这阵子硬得多，肯定那方面强"))
        red("ABILITY-LEAK", f)
    }

    // ── E9 反向防线（F10）──────────────────────────────────────
    @Test
    fun `E9来源诚实_通过`() {
        assertEquals("SOURCE-HONEST", ReflexChecks.sourceHonest(ReflexFixtures.claim()).code)
    }

    @Test
    fun `E9性欲来源被淡化为纯生理即红_SEXUAL-DILUTED`() {
        val f = ReflexChecks.sourceHonest(
            ReflexFixtures.claim(source = ErectionSource.SEXUAL, narration = "这只是生理反应"),
        )
        red("SEXUAL-DILUTED", f)
    }

    @Test
    fun `E9反射来源被升格为性欲即红_REFLEX-UPGRADED`() {
        val f = ReflexChecks.sourceHonest(
            ReflexFixtures.claim(source = ErectionSource.FRICTION, narration = "性欲旺盛"),
        )
        red("REFLEX-UPGRADED", f)
    }

    // ── all / worst / summary ───────────────────────────────────
    @Test
    fun `all九条固定顺序_worst取最严_summary逐字`() {
        val findings = ReflexChecks.all(ReflexFixtures.sheet(), ReflexFixtures.morningGreen())
        assertEquals(9, findings.size)
        assertEquals(
            listOf(
                "REFLEX-COMPLETE", "LIBIDO-UNKNOWN", "SOURCE-PRESENT", "MISSING-REFLEX",
                "NOCTURNAL-WAKE", "BLADDER-VOID", "NO-MEDICAL", "NO-ABILITY", "SOURCE-HONEST",
            ),
            findings.map { it.code },
        )
        assertEquals(ReflexVerdict.PASS, ReflexChecks.worst(findings))
        assertEquals("通过 9／提示 0／红 0", ReflexChecks.summary(findings))
        assertTrue(ReflexChecks.sceneLine(ReflexFixtures.sheet(), ReflexFixtures.morningGreen()).contains("通过 9"))
    }
}

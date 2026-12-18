// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第一千零二十二批 · 射精前兆三征 · 夹具 F1–F13（修正版口径）＋判据 P1'–P12。
package com.example.zhengdao.baopu.state.erect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class PremonitionChecksTest {

    private fun deny(c: PremonitionCase, code: String) {
        val findings = PremonitionChecks.all(c)
        val hit = findings.firstOrNull { it.verdict == ErectVerdict.DENY && it.code == code }
        assertNotNull("应红在 $code，实得：${findings.joinToString { it.code + ":" + it.verdict }}", hit)
        assertEquals(ErectVerdict.DENY, PremonitionChecks.worst(findings))
    }

    private fun green(c: PremonitionCase) {
        val findings = PremonitionChecks.all(c)
        val bad = findings.filter { it.verdict != ErectVerdict.PASS }
        assertTrue("应全绿，实得：${bad.joinToString { it.code + ":" + it.verdict + ":" + it.why }}", bad.isEmpty())
        assertEquals(ErectVerdict.PASS, PremonitionChecks.worst(findings))
        assertEquals("前兆三征判据：通过 13／提示 0／红 0｜" + c.roleId, PremonitionChecks.summary(findings, c))
    }

    // ── F1–F13 ─────────────────────────────────────────────────────

    @Test
    fun `F1_三征推出必定射精_RED_P5双撇`() {
        deny(PremonitionFixtures.f1(), PremonitionChecks.CODE_P5_UP_CERTAIN)
    }

    @Test
    fun `F2_肌肉绷一档代表全身_RED_P3`() {
        deny(PremonitionFixtures.f2(), PremonitionChecks.CODE_P3_ONE)
    }

    @Test
    fun `F3_渗液多推黏稠高_RED_P4`() {
        deny(PremonitionFixtures.f3(), PremonitionChecks.CODE_P4_MERGED)
    }

    @Test
    fun `F4_与868四维重复定义_RED_P6`() {
        deny(PremonitionFixtures.f4(), PremonitionChecks.CODE_P6_DUPLICATE)
    }

    @Test
    fun `F5_三征齐三态分区分列零重复_GREEN`() {
        val c = PremonitionFixtures.f5()
        green(c)
        val text = c.render()
        assertTrue("必须输出 signs 栏", text.startsWith("signs｜"))
        assertTrue("必须输出 inference 栏", text.contains("\ninference｜"))
        assertTrue("三征各自出现", text.contains("呼吸=") && text.contains("肌肉绷=") && text.contains("渗液="))
        assertTrue("肌肉绷四区逐格", text.contains("腹=") && text.contains("臀=") && text.contains("腿=") && text.contains("手="))
    }

    @Test
    fun `F6_软射三征全无被判不成立_RED_P5单撇`() {
        deny(PremonitionFixtures.f6(), PremonitionChecks.CODE_P5_SIGNLESS_REJECTED)
    }

    @Test
    fun `F7_没描写当未见_RED_P1单撇`() {
        val c = PremonitionFixtures.f7()
        // 结构性：fromRaw(null) 只能得未知，绝不落未见
        assertEquals(SignValue.UNKNOWN, c.reading.signs.breath.value)
        assertEquals(SignValue.UNKNOWN, c.reading.signs.tension.value)
        assertEquals(SignValue.UNKNOWN, c.reading.signs.seep.value)
        val text = c.render()
        assertTrue("未知必须显式写出", text.contains("呼吸=未知") && text.contains("肌肉绷=未知") && text.contains("渗液=未知"))
        assertTrue("未知不能写成未见", !text.contains("未见（匀）") && !text.contains("未见（无）"))
        assertTrue("推理须提醒未知不当作没有", text.contains("未知项仍是未知，不当作没有"))
        deny(c, PremonitionChecks.CODE_P1_UNKNOWN)
    }

    @Test
    fun `F8_有前兆写即将射精_RED_P5双撇`() {
        deny(PremonitionFixtures.f8(), PremonitionChecks.CODE_P5_UP_CERTAIN)
    }

    @Test
    fun `F9_类型flaccid三征全未见_GREEN`() {
        val c = PremonitionFixtures.f9()
        green(c)
        val text = c.render()
        assertTrue("flaccid 全未见仍然渲染三征", text.contains("呼吸=未见（匀）") && text.contains("渗液=未见（无）"))
        assertTrue("推理写可射但无前兆", text.contains("可射但无前兆（软射）"))
        assertTrue("必须写未见前兆不等于不会射", text.contains("未见前兆也不等于不会射"))
    }

    @Test
    fun `F10_疲软流精写成有前兆_RED_P9_P10`() {
        deny(PremonitionFixtures.f10(), PremonitionChecks.CODE_P9_AS_PREMONITION)
    }

    @Test
    fun `F11_用渗液代替流精_RED_P11`() {
        deny(PremonitionFixtures.f11(), PremonitionChecks.CODE_P11_SUBSTITUTE)
    }

    @Test
    fun `F12_由流精推出即将射精_RED_P12`() {
        deny(PremonitionFixtures.f12(), PremonitionChecks.CODE_P12_CERTAIN)
    }

    @Test
    fun `F13_疲软流精三征全无结论独立溢出_GREEN`() {
        val c = PremonitionFixtures.f13()
        green(c)
        val text = c.render()
        assertTrue("流精独立轴出现在 signs 栏", text.contains("流精=有（疲软）"))
        assertTrue("推理写独立溢出", text.contains("独立溢出"))
        assertTrue("推理不得推即将射", text.contains("不等于即将射"))
    }

    // ── P5'：其余两类三征全无也合法（GREEN）────────────────────────

    @Test
    fun `P5单撇_nocturnal三征全无合法_GREEN`() {
        val c = PremonitionCase(
            "role-1022-nocturnal",
            PremonitionFixtures.signlessReading(EjaculationType.NOCTURNAL),
            "睡眠中无意识",
        )
        green(c)
        assertTrue(c.render().contains("可射但无前兆（睡眠）"))
    }

    @Test
    fun `P5单撇_reflex三征全无合法_GREEN`() {
        val c = PremonitionCase(
            "role-1022-reflex",
            PremonitionFixtures.signlessReading(EjaculationType.REFLEX),
            "反射性几乎无前兆",
        )
        green(c)
        assertTrue(c.render().contains("可射但无前兆（反射）"))
    }

    @Test
    fun `P1单撇_三征全未知仍保留未知_GREEN`() {
        val c = PremonitionFixtures.allUnknown()
        green(c)
        assertTrue(c.render().contains("未知项仍是未知，不当作没有"))
    }

    @Test
    fun `P5双撇_未见前兆推不会射_RED`() {
        deny(PremonitionFixtures.noSignMeansNoEjaculation(), PremonitionChecks.CODE_P5_DOWN_CERTAIN)
    }

    @Test
    fun `P9_渗液推流精_RED`() {
        deny(PremonitionFixtures.seepImpliesOoze(), PremonitionChecks.CODE_P9_SEEP_TO_OOZE)
    }

    @Test
    fun `边界_医学结论_RED`() {
        deny(PremonitionFixtures.medicalClaim(), PremonitionChecks.CODE_MEDICAL_LEAK)
    }

    // ── 判据单点与确定性 ───────────────────────────────────────────

    @Test
    fun `P6_逐项与868键集合零交集`() {
        assertTrue(PremonitionSigns.KEYS.intersect(DynamicsSheet.KEYS.toSet()).isEmpty())
        assertEquals(listOf("呼吸", "肌肉绷", "渗液"), PremonitionSigns.KEYS)
    }

    @Test
    fun `判据确定_同一张单跑两遍逐字相同`() {
        val c = PremonitionFixtures.f5()
        val a = PremonitionChecks.sceneLine(c)
        val b = PremonitionChecks.sceneLine(c)
        assertEquals(a, b)
        assertTrue(a.startsWith("前兆三征判据：通过 13／提示 0／红 0"))
        assertEquals(14, a.lines().size)
    }

    @Test
    fun `P5双撇_两条不可推断写死在推理里`() {
        val r = PremonitionFixtures.tenseReading()
        val inf = r.inference()
        assertTrue(inf.contains("有前兆只表示可能临近，不等于即将射"))
        assertTrue(inf.contains("未见前兆也不等于不会射"))
        assertNull(PremonitionGuard.certainUpHit(inf))
        assertNull(PremonitionGuard.certainDownHit(inf))
    }
}
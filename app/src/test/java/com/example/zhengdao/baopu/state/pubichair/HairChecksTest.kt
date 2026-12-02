// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零一十批 · 判据测试：F0 全绿、CX1–CX5 矛盾夹具、S1–S11、A1–A4，每条各有正负两例。
// 断言钉「出了哪条代码＋消息以什么开头」——同一句理由被别的判据顶替时，只比关键词查不出来。
package com.example.zhengdao.baopu.state.pubichair

import com.example.zhengdao.baopu.state.bodyparts.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HairChecksTest {

    private fun codes(f: List<HairFinding>): List<String> = f.map { it.code }

    private fun redLine(code: String): String = "[红] " + code + "："

    private fun assertRed(code: String, findings: List<HairFinding>, token: String? = null) {
        assertTrue("必须有 $code：${codes(findings)}", code in codes(findings))
        val hit = findings.first { it.code == code }
        assertTrue("红要带代码前缀：${hit.line()}", hit.line().startsWith(redLine(code)))
        if (token != null) assertTrue("红要说出具体矛盾「$token」：${hit.line()}", hit.line().contains(token))
    }

    // ── F0 全绿 ───────────────────────────────────────────────────────────

    @Test
    fun F0_三件齐两轴分给档_绿() {
        val findings = HairChecks.review(HairFixtures.full)
        assertTrue("F0 必须一条都不出：${findings.map { it.line() }}", findings.isEmpty())
        assertEquals(Verdict.PASS, HairChecks.verdictOf(findings))
    }

    // ── 矛盾组合表 CX1–CX5 ────────────────────────────────────────────────

    @Test
    fun CX1_无毛加留茬_红() {
        val findings = HairChecks.review(HairFixtures.cx1)
        assertRed(HairChecks.C1_NO_STUBBLE, findings, "留茬必然有毛")
        assertEquals(Verdict.DENY, HairChecks.verdictOf(findings))
    }

    @Test
    fun CX2_剃过加密_红() {
        val findings = HairChecks.review(HairFixtures.cx2)
        assertRed(HairChecks.C2_SHAVED_DENSE, findings, "剃是把毛剃掉")
    }

    @Test
    fun CX3_自然加整齐_红() {
        val findings = HairChecks.review(HairFixtures.cx3)
        assertRed(HairChecks.C3_NATURAL_TIDY, findings, "互斥")
    }

    @Test
    fun CX4_季节写度数_红() {
        val findings = HairChecks.review(HairFixtures.cx4)
        assertRed(HairChecks.C4_SEASON_DEGREE, findings, "±1 档")
        assertRed(HairChecks.S3_NUMERIC, findings, "度数")
    }

    @Test
    fun CX5_刺激照抄sens排序_红() {
        val findings = HairChecks.review(HairFixtures.cx5)
        assertRed(HairChecks.C5_SENS_COPY, findings, "两条轴")
        assertRed(HairChecks.S4_CROSS, findings, "高敏区不等于高刺激区")
    }

    // ── S1 / S2 ───────────────────────────────────────────────────────────

    @Test
    fun S1_缺一件即红并点名哪件() {
        val findings = HairChecks.review(HairFixtures.claim(density = Decl.undeclared()))
        assertRed(HairChecks.S1_COMPLETE, findings, "体毛")
        val hit = findings.first { it.code == HairChecks.S1_COMPLETE }
        assertTrue("要点名缺的是体毛件：${hit.line()}", hit.line().contains("体毛"))
    }

    @Test
    fun S1_三件都缺也红() {
        val allMissing = HairClaim.of()
        val findings = HairChecks.review(allMissing)
        assertRed(HairChecks.S1_COMPLETE, findings, "季节时段")
        assertRed(HairChecks.S1_COMPLETE, findings, "刺激部位")
        assertEquals(1, findings.count { it.code == HairChecks.S1_COMPLETE })
    }

    @Test
    fun S2_缺边界轴即红_两轴不许合成一轴() {
        val findings = HairChecks.review(HairFixtures.claim(edge = Decl.undeclared()))
        assertRed(HairChecks.S2_AXES, findings, "剃过")
    }

    @Test
    fun S2_两轴都在即不红() {
        assertFalse("两轴齐不该出 S2", HairChecks.S2_AXES in codes(HairChecks.review(HairFixtures.full)))
    }

    // ── S3 ────────────────────────────────────────────────────────────────

    @Test
    fun S3_只给档不写度数即不红() {
        assertFalse("全绿样本不该出 S3", HairChecks.S3_NUMERIC in codes(HairChecks.review(HairFixtures.full)))
    }

    @Test
    fun S3_裸阿拉伯数字也红() {
        val bad = HairChecks.review(HairFixtures.claim(seasonTime = HairFixtures.seasonTime(note = "夜间 25 摄氏度")))
        assertRed(HairChecks.S3_NUMERIC, bad, "度数")
    }

    // ── S4 ────────────────────────────────────────────────────────────────

    @Test
    fun S4_高敏区不等于高刺激区_两排序不等同() {
        assertTrue("刺激轴序与 sens 序必须不同", HairCatalog.TRIGGER_ORDER != HairCatalog.sensOrderedSites())
        assertFalse(
            "全绿刺激排序不该被判成照抄",
            HairChecks.S4_CROSS in codes(HairChecks.review(HairFixtures.full)),
        )
    }

    @Test
    fun S4_内板前列腺通道非局部在sens表没有对应区() {
        val orphan = listOf(TriggerSite.INNER_PREPUCE, TriggerSite.PROSTATE_CHANNEL, TriggerSite.NON_LOCAL)
        assertTrue("三处刺激位点在 sens 表无对应区", orphan.all { it.sensZone == null })
        assertFalse("sens 表的耻骨也没有刺激位点", TriggerSite.entries.any { it.sensZone?.label == "耻骨" })
    }

    // ── S5 / S8 ───────────────────────────────────────────────────────────

    @Test
    fun S5_描写带阿拉伯数字即红() {
        val bad = HairChecks.review(HairFixtures.claim(note = "体毛3档"))
        assertRed(HairChecks.S5_GRADE_ONLY, bad, "只给档")
    }

    @Test
    fun S5_全绿样本零数字() {
        assertFalse("全绿样本不该出 S5", HairChecks.S5_GRADE_ONLY in codes(HairChecks.review(HairFixtures.full)))
    }

    @Test
    fun S8_半剃渐变修剪边缘半透明绒状全在闭集外() {
        listOf("半剃", "渐变", "修剪边缘", "半透明", "绒状").forEach { word ->
            val bad = HairChecks.review(HairFixtures.claim(note = word))
            assertRed(HairChecks.S8_FORM_LIMIT, bad, word)
        }
    }

    @Test
    fun S8_四档形态不越界() {
        assertEquals(4, DensityGrade.COUNT)
        assertEquals(4, EdgeGrade.COUNT)
        assertEquals(listOf("无", "稀", "中", "密"), DensityGrade.entries.map { it.label })
        assertEquals(listOf("自然", "整齐", "剃过", "留茬"), EdgeGrade.entries.map { it.label })
    }

    // ── S9 / S10 / S11 ────────────────────────────────────────────────────

    @Test
    fun S9_表外C代码即红() {
        val hit = HairChecks.tableLock(listOf("C-表外代码"))
        assertTrue("表外代码必须被咬住", hit != null)
        assertEquals(HairChecks.S9_TABLE, hit!!.code)
        assertTrue("要点名表外代码：${hit.line()}", hit.line().contains("C-表外代码"))
        assertNull("表内代码不该红", HairChecks.tableLock(listOf(HairChecks.C1_NO_STUBBLE)))
    }

    @Test
    fun S10_未声明即红且不许补默认档() {
        val bad = HairChecks.review(HairFixtures.claim(odor = Decl.undeclared()))
        assertRed(HairChecks.S10_ABSENT, bad, "absent(未声明)")
    }

    @Test
    fun S11_表外即红() {
        val bad = HairChecks.review(HairFixtures.claim(sites = Decl.offTable()))
        assertRed(HairChecks.S11_OFF_TABLE, bad, "absent(表外)")
    }

    // ── A1–A4 反惯性 ──────────────────────────────────────────────────────

    @Test
    fun A1_修剪整齐无声明即红有三条宣称() {
        assertRed(HairChecks.A1_CLAIM, HairChecks.review(HairFixtures.a1), "整齐")
        val smooth = HairChecks.review(HairFixtures.claim(note = "光滑"))
        assertRed(HairChecks.A1_CLAIM, smooth, "光滑")
        val clean = HairChecks.review(HairFixtures.claim(note = "无异味", hygieneNote = null))
        assertRed(HairChecks.A1_CLAIM, clean, "无异味")
    }

    @Test
    fun A1_有对应声明即不红() {
        val trim = HairChecks.review(HairFixtures.claim(edge = Decl.of(EdgeGrade.TIDY), note = "修剪整齐"))
        assertFalse("声明了整齐就不该红：${trim.map { it.line() }}", HairChecks.A1_CLAIM in codes(trim))
        val smooth = HairChecks.review(HairFixtures.claim(edge = Decl.of(EdgeGrade.SHAVED), note = "光滑"))
        assertFalse("声明了剃过就不该红：${smooth.map { it.line() }}", HairChecks.A1_CLAIM in codes(smooth))
        val clean = HairChecks.review(
            HairFixtures.claim(note = "无异味", hygieneNote = "按日清洗并留体味档"),
        )
        assertFalse("体味档与维护说明都在就不该红：${clean.map { it.line() }}", HairChecks.A1_CLAIM in codes(clean))
    }

    @Test
    fun A2_只写下面不落位点即红() {
        val findings = HairChecks.review(HairFixtures.a2)
        assertRed(HairChecks.A2_VAGUE, findings, "阴茎腹侧")
    }

    @Test
    fun A2_落到任一非典型位点即不红() {
        HairCatalog.NON_TYPICAL_SITES.forEach { site ->
            val ok = HairChecks.review(
                HairFixtures.claim(sites = Decl.of(setOf(site)), note = "下面靠" + site.label),
            )
            assertFalse("$site 已在非典型位点表里就不该红：${ok.map { it.line() }}",
                HairChecks.A2_VAGUE in codes(ok))
        }
    }

    @Test
    fun A3_只给规整即红_卷顺与疏密不均都在才不红() {
        assertRed(HairChecks.A3_TIDY_ONLY, HairChecks.review(HairFixtures.a3), "疏密不均")
        val good = HairChecks.review(HairFixtures.claim(note = "形态规整，毛流顺，疏密不均"))
        assertFalse("三样都写了就不该红：${good.map { it.line() }}", HairChecks.A3_TIDY_ONLY in codes(good))
    }

    @Test
    fun A4_缺档或写无味即红() {
        assertRed(HairChecks.A4_ODOR, HairChecks.review(HairFixtures.a4), "缺档报")
        val noOdor = HairChecks.review(HairFixtures.claim(note = "无味"))
        assertRed(HairChecks.A4_ODOR, noOdor, "无味")
    }

    @Test
    fun A4_三档齐且不设无味档() {
        assertEquals(listOf("淡", "中", "重"), OdorGrade.entries.map { it.label })
        assertFalse("无味不许成为档名", OdorGrade.entries.any { it.label == "无味" })
    }

    // ── 三态 ──────────────────────────────────────────────────────────────

    @Test
    fun 三态合成_一红顶万绿() {
        assertEquals(Verdict.DENY, HairChecks.verdictOf(HairChecks.review(HairFixtures.cx1)))
        assertEquals(Verdict.PASS, HairChecks.verdictOf(HairChecks.review(HairFixtures.full)))
    }
}

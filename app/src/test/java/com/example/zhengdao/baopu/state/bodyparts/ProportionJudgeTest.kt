// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百九十五批 · 判据二/五/六：互斥判红、生成后粗自查、对外只给档。
// 每条断言都读"哪一条代码红了"，不读 contains 恒真——同一句 why 会被跨判据顶替（887 的教训）。
package com.example.zhengdao.baopu.state.bodyparts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProportionJudgeTest {

    private fun codes(findings: List<ProportionFinding>): List<String> = findings.map { it.code }

    // ── F6：全齐 ⇒ 一条不出（绿）──────────────────────────────────────────

    @Test
    fun `F6_全齐且都在区间内_一条判定都不出`() {
        val findings = ProportionJudge.checkDeclared(ProportionFixtures.inRange())
        println("── 995 F6 全齐 —— " + ProportionJudge.summary(findings))
        assertTrue("全齐不许出红也不许出须核，实得 $findings", findings.isEmpty())
        assertEquals("汇总口径：过 0／须核 0／红 0", "汇总：过 0／须核 0／红 0", ProportionJudge.summary(findings))
    }

    // ── F1：九头身 + 一百六十二 ⇒ 红 ──────────────────────────────────────

    @Test
    fun `F1_九头身加矮身高_撞九头身门槛判红`() {
        val findings = ProportionJudge.checkDeclared(ProportionFixtures.nineHead())
        println("── 995 F1 九头身 ——\n" + findings.joinToString("\n") { it.line() })
        assertEquals("红一条且码是 HEAD-OVER", listOf(ProportionJudge.CODE_HEAD_OVER), codes(findings).filter { it.startsWith("PROP-HEAD") })
        assertTrue("整体必须含红", findings.any { it.verdict == Verdict.DENY })
        assertEquals("九头身同时越区间 ⇒ 须核一条", 1, findings.count { it.code == ProportionJudge.CODE_RANGE_PREFIX + "HEAD_BODY" })
    }

    /** 互斥的算术侧：八点八头身没过门槛，但一百六十二配八点八头 ⇒ 头高十八点四 ⇒ 红。 */
    @Test
    fun `F1b_八点八头身配一百六十二_头高不到二十判红`() {
        val findings = ProportionJudge.checkDeclared(ProportionFixtures.nineHeadAdjacent())
        println("── 995 F1b 互斥算术 ——\n" + findings.joinToString("\n") { it.line() })
        val deny = findings.filter { it.verdict == Verdict.DENY }
        assertEquals("红只有一条", 1, deny.size)
        assertEquals(ProportionJudge.CODE_HEAD_SMALL, deny.single().code)
    }

    // ── F2：臂展 1.15 倍 ⇒ 红 ─────────────────────────────────────────────

    @Test
    fun `F2_臂展一点一五倍身高判红`() {
        val findings = ProportionJudge.checkDeclared(ProportionFixtures.longArm())
        println("── 995 F2 臂展 ——\n" + findings.joinToString("\n") { it.line() })
        val deny = findings.filter { it.verdict == Verdict.DENY }
        assertEquals("红一条且码是 ARM-LONG", listOf(ProportionJudge.CODE_ARM_LONG), deny.map { it.code })
        assertEquals("越区间另出一条须核", 1, findings.count { it.code == ProportionJudge.CODE_RANGE_PREFIX + "ARM_SPAN" })
    }

    // ── 「头大身短」与五五分：用户原话那两条形状 ──────────────────────────

    @Test
    fun `头大身短_一百七十五配六头身判红`() {
        val findings = ProportionJudge.checkDeclared(ProportionFixtures.bigHead())
        assertEquals(
            "头高二十九点二过二十六 ⇒ HEAD-BIG",
            listOf(ProportionJudge.CODE_HEAD_BIG),
            findings.filter { it.verdict == Verdict.DENY }.map { it.code },
        )
    }

    @Test
    fun `五五分往下_耻骨高比零点四七判红`() {
        val findings = ProportionJudge.checkDeclared(ProportionFixtures.shortLegs())
        assertEquals(
            "耻骨高比低于零点四八 ⇒ PUBIC-LOW",
            listOf(ProportionJudge.CODE_PUBIC_LOW),
            findings.filter { it.verdict == Verdict.DENY }.map { it.code },
        )
    }

    /** 另五条也咬了：手长比越界只出须核（不是红），证明八条走的是同一条区间判据。 */
    @Test
    fun `八条条条能咬_手长比越界出PROP-RANGE-HAND`() {
        val findings = ProportionJudge.checkDeclared(ProportionFixtures.longHand())
        assertEquals(
            listOf(ProportionJudge.CODE_RANGE_PREFIX + "HAND"),
            codes(findings),
        )
        assertEquals("只在区间外说话，不是红", Verdict.NEED_CHECK, findings.single().verdict)
    }

    // ── 判据五：生成后粗自查（半身／宽高比），不做像素测量 ─────────────────

    @Test
    fun `判据五_半身取景只提示不判红`() {
        val findings = ProportionJudge.checkGenerated(ProportionFixtures.inRange(), ProportionFixtures.halfShot())
        assertEquals(listOf(ProportionJudge.CODE_SHOT_HALF), codes(findings))
        assertEquals(Verdict.NEED_CHECK, findings.single().verdict)
    }

    @Test
    fun `判据五_全身取景但宽高比过宽提示压扁`() {
        val wide = GeneratedGeometry(width = 1200, height = 1200, halfShot = false, judged = true)
        assertEquals("近方形 1.0 > 0.75 ⇒ SHOT-WIDE", listOf(ProportionJudge.CODE_SHOT_WIDE), codes(ProportionJudge.checkGenerated(ProportionFixtures.inRange(), wide)))
        assertEquals("正常竖构图不出条目", emptyList<String>(), codes(ProportionJudge.checkGenerated(ProportionFixtures.inRange(), ProportionFixtures.fullShot())))
    }

    @Test
    fun `判据五_没有块或597判不出时一条都不出`() {
        assertEquals(
            "无块 ⇒ 不判（不拿默认身材凑）",
            emptyList<String>(),
            codes(ProportionJudge.checkGenerated(null, ProportionFixtures.halfShot())),
        )
        assertEquals(
            "597 判不出 ⇒ 不硬猜",
            emptyList<String>(),
            codes(ProportionJudge.checkGenerated(ProportionFixtures.inRange(), ProportionFixtures.unknownShot())),
        )
    }

    /** 生成后自查不吃像素：几何入参只有宽高两个整数与两个布尔，同一个输入跑两遍逐字一致。 */
    @Test
    fun `判据五_生成后判据确定_同输入两遍逐字一致`() {
        val a = ProportionJudge.checkGenerated(ProportionFixtures.inRange(), ProportionFixtures.halfShot()).map { it.line() }
        val b = ProportionJudge.checkGenerated(ProportionFixtures.inRange(), ProportionFixtures.halfShot()).map { it.line() }
        assertEquals(a, b)
        assertEquals(1, a.size)
    }

    // ── 判据二：互斥只出一条，不叠报同一件事 ──────────────────────────────

    @Test
    fun `判据二_硬红只出第一条命中的_不叠报`() {
        // 九头身 + 臂展过长：头身比那条先命中，臂展不再重复报红。
        val both = ProportionCatalog.blockOf(stature = 160.0, headBody = 9.2, armSpan = 1.2)
        val deny = ProportionJudge.checkDeclared(both).filter { it.verdict == Verdict.DENY }
        assertEquals("红只一条", 1, deny.size)
        assertEquals(ProportionJudge.CODE_HEAD_OVER, deny.single().code)
    }

    @Test
    fun `判据二_理由里不许出现长度单位与判词`() {
        val text = listOf(
            ProportionJudge.WHY_HEAD_OVER, ProportionJudge.WHY_HEAD_SMALL, ProportionJudge.WHY_HEAD_BIG,
            ProportionJudge.WHY_ARM_LONG, ProportionJudge.WHY_PUBIC_LOW, ProportionJudge.WHY_SHOT_HALF,
            ProportionJudge.WHY_SHOT_WIDE,
        ).joinToString("／")
        assertTrue("七条理由都不许带长度单位", BodyPartGuard.measureHit(text) == null)
        assertTrue("七条理由都不许带判词", ProportionGuard.diagnosisHit(text) == null)
    }
}

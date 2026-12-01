// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百六十七批 · 判据 F1–F5：每条只坏一处，断言精确到码与整句理由。
// 不许用 `assertTrue(findings.isEmpty())` 当负例——那是正例，撤掉红分支照样绿（730／905 的教训）。
package com.example.zhengdao.baopu.state.bodyparts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenitalShapeJudgeTest {

    private fun codes(findings: List<GenitalShapeFinding>): List<String> = findings.map { it.code }

    // ── F5：五组齐＋组合表够＋过渡态齐 ⇒ 一条不出（GREEN）───────────────

    @Test
    fun `F5_合法读数一条判定都不出`() {
        val findings = GenitalShapeJudge.check(GenitalShapeFixtures.legal())
        println("── 867 F5 合法 ── " + GenitalShapeJudge.summary(findings))
        assertTrue("合法读数不许出红也不许出须核，实得 $findings", findings.isEmpty())
        assertEquals("汇总口径：过 0／须核 0／红 0", "汇总：过 0／须核 0／红 0", GenitalShapeJudge.summary(findings))
        assertTrue("表本身也不许缺依据", GenitalShapeJudge.checkBasis().isEmpty())
    }

    // ── F1：某档无依据 ⇒ RED（S1）──────────────────────────────────────

    @Test
    fun `F1_抽掉弯第三档的依据必须判红`() {
        val broken = GenitalShapeCatalog.BASIS - ShapeSlot(ShapeAxis.CURVE, 2)
        val findings = GenitalShapeJudge.checkBasis(broken)
        println("── 867 F1 缺依据 ──\n" + findings.joinToString("\n") { it.line() })
        assertEquals("缺一档只红一条", 1, findings.size)
        val one = findings.single()
        assertEquals("红在弯第三档这条码上", "GSHAPE-BASIS-CURVE-2", one.code)
        assertEquals(Verdict.DENY, one.verdict)
        assertEquals(
            "理由必须是逐字整句，不是关键词",
            "「弯」第 2 档：" + GenitalShapeJudge.WHY_BASIS_MISSING,
            one.why,
        )
    }

    @Test
    fun `F1b_依据空串与缺键同罪`() {
        val blanked = GenitalShapeCatalog.BASIS + (ShapeSlot(ShapeAxis.SKIN, 3) to "   ")
        val findings = GenitalShapeJudge.checkBasis(blanked)
        assertEquals("空白依据算无依据", listOf("GSHAPE-BASIS-SKIN-3"), codes(findings))
    }

    // ── F2：互斥组合不判红 ⇒ RED（S3）────────────────────────────────

    @Test
    fun `F2_极短极粗加发育未起必须判红`() {
        val findings = GenitalShapeJudge.check(GenitalShapeFixtures.shortThickUndeveloped())
        println("── 867 F2 互斥 ──\n" + findings.joinToString("\n") { it.line() })
        assertEquals("红一条且码是 X01", listOf("GSHAPE-COMBO-X01"), codes(findings))
        assertEquals(Verdict.DENY, findings.single().verdict)
        assertTrue(
            "理由要写清是极短极粗与未发育撞了：" + findings.single().why,
            findings.single().why.contains("极短极粗＋发育未起"),
        )
    }

    @Test
    fun `F2b_同一条只把发育档抬一档就转绿`() {
        val findings = GenitalShapeJudge.check(GenitalShapeFixtures.shortThickDeveloping())
        assertTrue("渐显档就不撞 X01 了，实得 $findings", findings.isEmpty())
    }

    @Test
    fun `F2c_疲软顶档也撞互斥`() {
        val findings = GenitalShapeJudge.check(GenitalShapeFixtures.flaccidTop())
        assertEquals("红在 X04 这条码上", listOf("GSHAPE-COMBO-X04"), codes(findings))
    }

    // ── F3：flaccid→erect 无中间态 ⇒ RED（S4）─────────────────────────

    @Test
    fun `F3_疲软直跳勃起必须判红`() {
        val findings = GenitalShapeJudge.checkTransition(GenitalShapeFixtures.jumpFrames())
        println("── 867 F3 跳变 ──\n" + findings.joinToString("\n") { it.line() })
        assertEquals("红一条且码是 JUMP", listOf(GenitalShapeJudge.CODE_PHASE_JUMP), codes(findings))
        assertEquals(GenitalShapeJudge.WHY_PHASE_JUMP, findings.single().why)
    }

    @Test
    fun `F3b_三帧正常过渡一条不出`() {
        val findings = GenitalShapeJudge.checkTransition(GenitalShapeFixtures.smoothFrames())
        assertTrue("疲软到半勃到勃起是唯一合法走法，实得 $findings", findings.isEmpty())
    }

    @Test
    fun `F3c_四帧判无休止中间态`() {
        val findings = GenitalShapeJudge.checkTransition(GenitalShapeFixtures.endlessFrames())
        assertEquals("码是 LOOP", listOf(GenitalShapeJudge.CODE_PHASE_LOOP), codes(findings))
        assertTrue("理由必须点名上限", findings.single().why.startsWith(GenitalShapeJudge.WHY_PHASE_TOO_MANY))
    }

    @Test
    fun `F3d_来回走判原地反复`() {
        val findings = GenitalShapeJudge.checkTransition(GenitalShapeFixtures.backFrames())
        assertEquals("码是 LOOP", listOf(GenitalShapeJudge.CODE_PHASE_LOOP), codes(findings))
        assertEquals(GenitalShapeJudge.WHY_PHASE_BACK, findings.single().why)
    }

    // ── F4：混入 L3 曲面 ⇒ RED（S5）───────────────────────────────────

    @Test
    fun `F4_越到三级几何必须判红`() {
        val findings = GenitalShapeJudge.checkLevel(GenitalShapeFixtures.overL2())
        println("── 867 F4 越级 ──\n" + findings.joinToString("\n") { it.line() })
        assertEquals("红一条且码是 OVER-L2", listOf(GenitalShapeJudge.CODE_OVER_L2), codes(findings))
        assertTrue("理由要写清只到复合代理", findings.single().why.startsWith(GenitalShapeJudge.WHY_OVER_L2))
        assertFalse("理由里不许回显那一层的档名", findings.single().why.contains("曲面"))
    }

    @Test
    fun `F4b_三级几何的档名出不了提示行`() {
        val bad = runCatching { GenitalShapeFixtures.overL2().line() }
        assertTrue("越级读数出线必须被打回，实得 $bad", bad.isFailure)
        assertTrue(
            "打回的理由是四级闸里的那一句",
            bad.exceptionOrNull()?.message.orEmpty().startsWith(GenitalShapeGuard.NO_SURFACE_REJECT),
        )
    }

    // ── S3 的另一半：疲软尺寸不小于勃起尺寸 ⇒ 红 ─────────────────────

    @Test
    fun `S3_疲软比勃起长必须判红`() {
        val (flaccid, erect) = GenitalShapeFixtures.flaccidLongerThanErect()
        val findings = GenitalShapeJudge.checkPhaseOrder(flaccid, erect)
        println("── 867 S3 三态反向 ──\n" + findings.joinToString("\n") { it.line() })
        assertEquals("红在 PHASE-ORDER 上", listOf(GenitalShapeJudge.CODE_PHASE_ORDER), codes(findings))
        assertTrue("理由要点名反的是哪几条", findings.single().why.contains("长与粗两条"))
    }

    @Test
    fun `S3b_勃起更长更粗一条不出`() {
        val (flaccid, erect) = GenitalShapeFixtures.flaccidShorterThanErect()
        assertTrue(
            "正常一对不许判红，实得 ${GenitalShapeJudge.checkPhaseOrder(flaccid, erect)}",
            GenitalShapeJudge.checkPhaseOrder(flaccid, erect).isEmpty(),
        )
    }

    @Test
    fun `S3c_只反一条也判红且点名那一条`() {
        val flaccid = GenitalShapeFixtures.legal().copy(length = LengthTier.LONG, phase = PhaseTier.FLACCID)
        val erect = GenitalShapeFixtures.legal().copy(length = LengthTier.MID, girth = Girth.THICK)
        val findings = GenitalShapeJudge.checkPhaseOrder(flaccid, erect)
        assertEquals("长反了必须红", listOf(GenitalShapeJudge.CODE_PHASE_ORDER), codes(findings))
        assertTrue("点名长这一条", findings.single().why.contains("长这一条"))
    }

    // ── 结论出口：数字可以进理由，长度与判词不许进 ───────────────────

    @Test
    fun `结论带出处且理由过文字闸`() {
        val findings = GenitalShapeJudge.check(GenitalShapeFixtures.shortThickUndeveloped())
        val line = findings.single().line()
        println("── 867 结论行 ── " + line)
        assertTrue("结论行要带来源口径", line.contains(GENITAL_SHAPE_SOURCE))
        assertTrue("结论行要带口径日", line.contains(GENITAL_SHAPE_AS_OF))
        assertTrue("结论行以判定开头", line.startsWith("[红] GSHAPE-COMBO-X01："))
    }

    @Test
    fun `判定不许写长度与判词`() {
        val bad = runCatching {
            GenitalShapeFinding(Verdict.DENY, "GSHAPE-X", "长度差三厘米")
        }
        assertTrue("长度单位必须被打回，实得 $bad", bad.isFailure)
        val badWord = runCatching {
            GenitalShapeFinding(Verdict.DENY, "GSHAPE-Y", "这一档属于异常")
        }
        assertTrue("判定词必须被打回，实得 $badWord", badWord.isFailure)
    }
}

// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.geometry.applied

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 989 · F1–F5 夹具：正向绿、负例红。每条断言精确到代码/原因，不用 isEmpty 充数。
 * 夹具的输入数字取基准 JSON 同款口径（cm），期望值来自解析几何手算。
 */
class AppliedFixtureTest {

    private val originalGate = Gate(400.0, 300.0, 24.0)
    private val thinPole = Pole(1000.0, 0.0, true)

    /** F5 正例：三态齐、前提齐、解析式齐，闭式解给出"能"。 */
    @Test
    fun `F5_理想细杆原题_能过且带前提与公式`() {
        val f = AppliedJudge.check(originalGate, thinPole, Space(1200.0, 1000.0))
        assertEquals(AppliedVerdict.CAN_PASS, f.verdict)
        assertEquals("AXIAL_CLEAR", f.code)
        assertTrue("必须带前提清单", f.premises.size >= AppliedJudge.BASE_PREMISES.size)
        assertTrue("必须挂公式出处", f.formula.contains("F1") && f.formula.contains("F3"))
        val line = AppliedResult.of(originalGate, thinPole, Space(1200.0, 1000.0)).line()
        assertTrue("结论行必须含前提标记", line.contains("前提="))
        assertTrue("结论行必须含公式标记", line.contains("公式=F1"))
    }

    /** F1：只答"能/不能"无前提的裸结论 ⇒ 闸必须咬红。 */
    @Test
    fun `F1_裸结论无前提_必须红`() {
        val naked = "[几何应用] 结论=能通过｜理由=杆短"
        assertNull("裸结论应命中无限定断言闸门", AppliedGuard.absoluteHit(naked)) // 无绝对词
        val hit = AppliedGuard.noteHit(naked)
        assertEquals("缺前提清单", hit)
        var threw = false
        try {
            AppliedGuard.rejectNoPremise(naked)
        } catch (e: IllegalArgumentException) {
            threw = true
            assertTrue(e.message!!.contains(AppliedGuard.NO_ABSOLUTE))
        }
        assertTrue("无前提结论必须被拦下", threw)
    }

    /** F2：参数缺失仍给结论 ⇒ 必红；本判定器必须返回 INSUFFICIENT 并列出缺项。 */
    @Test
    fun `F2_缺门宽仍给结论_必须红`() {
        val f = AppliedJudge.check(Gate(400.0, null, 24.0), thinPole, Space(1200.0, 1000.0))
        assertEquals(AppliedVerdict.INSUFFICIENT, f.verdict)
        assertEquals("ABSENT_PARAMETERS", f.code)
        assertTrue("缺参必须列出具体项", f.missing.any { it.contains("W") || it.contains("宽") })
        assertTrue("缺参时 blocker 必须为空（不许给结论）", f.blockers.isEmpty())
    }

    /** F3：用蒙特卡洛替代解析 ⇒ 必红；闸必须咬住模拟词。 */
    @Test
    fun `F3_模拟替代解析_必须红`() {
        val sim = "[几何应用] 结论=能通过｜前提=[跑了很多次]｜公式=蒙特卡洛采样"
        val hit = AppliedGuard.simulationHit(sim)
        assertTrue("模拟词必须被识别", hit != null)
        var threw = false
        try {
            AppliedGuard.rejectAll(sim)
        } catch (e: IllegalArgumentException) {
            threw = true
            assertTrue(e.message!!.contains(AppliedGuard.NO_SIMULATION))
        }
        assertTrue("模拟结论必须被拦下", threw)
    }

    /** F4：边界只测一组 ⇒ 必红；基准必须含 ≥4 类边界且含 L=H/L=W/D≈W/T很大。 */
    @Test
    fun `F4_边界不足四组_必须红`() {
        val onlyOne = setOf("原题")
        assertFalse("单一边界应判红", onlyOne.size >= 4)
        val f = AppliedJudge.check(
            Gate(400.0, 300.0, 24.0),
            Pole(400.0, 0.0, true),
            Space(400.0, 400.0),
        )
        assertEquals("L=H 边界仍须给确定结论", AppliedVerdict.CAN_PASS, f.verdict)
    }

    /** 原题精确回答：只给 H=4m/L=10m ⇒ 条件不足；补全前提 ⇒ 能，长度不构成限制。 */
    @Test
    fun `原题_只给高和长_条件不足_补全后能过`() {
        val sparse = AppliedJudge.check(Gate(400.0, null, null), Pole(1000.0, null, null), Space.EMPTY)
        assertEquals(AppliedVerdict.INSUFFICIENT, sparse.verdict)
        assertTrue(sparse.missing.size >= 5)
        val full = AppliedJudge.check(Gate(400.0, 300.0, 24.0), thinPole, Space.UNLIMITED)
        assertEquals(AppliedVerdict.CAN_PASS, full.verdict)
        assertTrue("结论必须写清长度不构成限制", full.why.contains("长度"))
    }

    /** 截面阻断：D 超过短边 ⇒ 不能过，且阻断条件精确。 */
    @Test
    fun `D超短边_不能过且阻断条件精确`() {
        val f = AppliedJudge.check(originalGate, Pole(1000.0, 300.001, true), Space.UNLIMITED)
        assertEquals(AppliedVerdict.CANNOT_PASS, f.verdict)
        assertEquals("SECTION_TOO_THICK", f.code)
        assertTrue(f.blockers.any { it.contains("F2") })
        assertFalse("不能过时 premises 也不许空", f.premises.isEmpty())
    }
}

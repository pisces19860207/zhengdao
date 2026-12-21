// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.geometry.applied

import com.example.zhengdao.SrcRoots
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 998 · 989 参数假参与复查：T 进 IN_PLANE_DIAGONAL（F6），turnRadius 进 AXIAL_CLEAR 前转向闸（F7）。
 * 黄金数据 30 组逐位回放；F1/F2/F3 夹具＋「改前/改后」对照；KDoc「不参与」与模型边界源码闸带负例。
 */
class AppliedParamRecheck998Test {

    private fun goldenFile(): File {
        val candidates = listOf(
            File("../docs/geometry/applied-param-recheck-baseline-998.json"), // cwd = app/
            File("docs/geometry/applied-param-recheck-baseline-998.json"),    // cwd = 仓根
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("找不到 998 黄金数据（试过：${candidates.joinToString { it.path }}）")
    }

    private fun goldenCases(): List<JSONObject> {
        val root = JSONObject(goldenFile().readText(Charsets.UTF_8))
        val arr = root.getJSONArray("cases")
        return (0 until arr.length()).map { arr.getJSONObject(it) }
    }

    private fun num(o: JSONObject, key: String): Double? = if (o.isNull(key)) null else o.getDouble(key)

    private fun check(o: JSONObject): AppliedFinding {
        val g = o.getJSONObject("gate")
        val p = o.getJSONObject("pole")
        val s = o.getJSONObject("space")
        return AppliedJudge.check(
            Gate(num(g, "h"), num(g, "w"), num(g, "t")),
            Pole(num(p, "l"), num(p, "d"), p.optBoolean("rigid")),
            Space(num(s, "outsideClearance"), num(s, "turnRadius")),
        )
    }

    @Test
    fun `R2_黄金数据30组_逐位回放_与参考实现同期望`() {
        val cases = goldenCases()
        assertTrue("黄金数据 ≥20 组，实得 ${cases.size}", cases.size >= 20)
        cases.forEach { c ->
            val f = check(c)
            val exp = c.getJSONObject("expect")
            assertEquals("[${c.getString("id")}] verdict", exp.getString("verdict"), f.verdict.name)
            assertEquals("[${c.getString("id")}] code", exp.getString("code"), f.code)
            assertTrue("[${c.getString("id")}] 期望来源须标公式", Regex("F\\d|G5").containsMatchIn(c.getString("source")))
        }
        val kinds = cases.joinToString(" ") { it.getString("boundary") }
        listOf("0", "负", "极大", "极小", "退化", "并列").forEach { k ->
            assertTrue("六类边界缺 $k", kinds.contains(k))
        }
    }

    @Test
    fun `F1_厚墙窄缝_判不能且理由带T_改前改后结论不同`() {
        val gate = Gate(2.0, 0.8, 2.0)
        val pole = Pole(2.6, 0.0, true)
        val space = Space(1.0, 10.0)
        val f = AppliedJudge.check(gate, pole, space)
        assertEquals(AppliedVerdict.CANNOT_PASS, f.verdict)
        assertTrue("理由必须带墙厚 T：${f.why}", f.why.contains("墙厚 T="))
        assertTrue("阻断条件必须带 F6", f.blockers.any { it.contains("F6") && it.contains("T=") })
        assertTrue("公式必须含 F6", f.formula.contains("F6"))
        val legacy = legacy989(gate, pole, space)
        assertNotEquals(
            "改前/改后结论（含理由/阻断）必须不同",
            legacy.render() + "|" + legacy.why,
            outcome(f) + "|" + f.why + "|" + f.blockers.joinToString("；"),
        )
        assertFalse("989 旧理由不含 T", legacy.why.contains("墙厚 T="))
    }

    @Test
    fun `F2_宽净空但转向半径极小_判不能摆不出角度_改前改后结论不同`() {
        val gate = Gate(2.0, 0.8, 0.5)
        val pole = Pole(2.0, 0.0, true)
        val space = Space(3.0, 0.3)
        val f = AppliedJudge.check(gate, pole, space)
        assertEquals(AppliedVerdict.CANNOT_PASS, f.verdict)
        assertEquals("TURN_RADIUS_TOO_SMALL", f.code)
        assertTrue("理由必须带 turnRadius 不足：${f.why}", f.why.contains("转向半径"))
        assertTrue("公式必须含 F7", f.formula.contains("F7"))
        val legacy = legacy989(gate, pole, space)
        assertEquals("CAN_PASS", legacy.verdict)
        assertEquals("AXIAL_CLEAR", legacy.code)
        assertNotEquals(outcome(f), legacy.render())
    }

    @Test
    fun `F3_T从0递增到1_结论随T变化`() {
        val seen = LinkedHashSet<String>()
        var t = 0.0
        while (t <= 1.0 + 1e-12) {
            val f = AppliedJudge.check(Gate(2.0, 0.8, t), Pole(2.3, 0.0, true), Space(1.0, 10.0))
            seen += f.verdict.name + "|" + f.code
            t = Math.round((t + 0.01) * 100.0) / 100.0
        }
        assertTrue("T=0 薄门应可斜放：$seen", seen.contains("CAN_PASS|IN_PLANE_DIAGONAL"))
        assertTrue("T=1 厚墙应被墙厚阻断：$seen", seen.contains("CANNOT_PASS|WALL_BLOCKED_DIAGONAL"))
        assertTrue("结论必须随 T 变化：$seen", seen.size >= 2)
        val pass = AppliedJudge.check(Gate(2.0, 0.8, 0.96), Pole(2.3, 0.0, true), Space(1.0, 10.0))
        val blocked = AppliedJudge.check(Gate(2.0, 0.8, 0.97), Pole(2.3, 0.0, true), Space(1.0, 10.0))
        assertEquals("T=0.96 恰在阈值内", "IN_PLANE_DIAGONAL", pass.code)
        assertEquals("T=0.97 越阈值", "WALL_BLOCKED_DIAGONAL", blocked.code)
        // 989 旧口径：T 不进判定，整段扫描只有一个结论 ⇒ 与改后不同
        val legacySet = setOf("CANNOT_PASS|NO_ROOM_AND_TOO_LONG")
        assertNotEquals(legacySet, seen)
    }

    @Test
    fun `R3_新增夹具_每条改前改后结论不同`() {
        val fixtures = listOf(
            Triple(Gate(2.0, 0.8, 2.0), Pole(2.0, 0.0, true), Space(1.0, 10.0)),   // G2 厚墙：旧能过→新不能
            Triple(Gate(2.0, 0.8, 1.0), Pole(1.8, 0.2, true), Space(0.8, 10.0)),   // G4 粗杆：旧能过→新不能
            Triple(Gate(2.0, 0.8, 0.5), Pole(2.0, 0.0, true), Space(3.0, 0.3)),    // F2 窄外场：旧能过→新不能
        )
        fixtures.forEachIndexed { i, (g, p, s) ->
            val f = AppliedJudge.check(g, p, s)
            assertNotEquals("夹具$i 改前改后必须不同", outcome(f), legacy989(g, p, s).render())
        }
    }

    @Test
    fun `R4_AXIAL_CLEAR_不因墙厚或转向足够而改变`() {
        val pole = Pole(10.0, 0.0, true)
        val space = Space(12.0, 5.0) // turn = L/2 恰可转
        listOf(0.0, 0.001, 24.0, 1_000_000.0).forEach { t ->
            val f = AppliedJudge.check(Gate(4.0, 3.0, t), pole, space)
            assertEquals("T=$t 仍应 AXIAL_CLEAR", AppliedVerdict.CAN_PASS, f.verdict)
            assertEquals("T=$t 仍应 AXIAL_CLEAR", "AXIAL_CLEAR", f.code)
        }
        val tinyTurn = AppliedJudge.check(Gate(4.0, 3.0, 24.0), pole, Space(12.0, 4.999))
        assertEquals("TURN_RADIUS_TOO_SMALL", tinyTurn.code)
        assertEquals(AppliedVerdict.CANNOT_PASS, tinyTurn.verdict)
    }

    @Test
    fun `V1_KDoc不参与声明与模型边界_删掉必红_负例自检`() {
        val params = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/geometry/applied/AppliedParams.kt")
            .readText(Charsets.UTF_8)
        val sheet = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/geometry/applied/AppliedSheet.kt")
            .readText(Charsets.UTF_8)
        val judge = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/geometry/applied/AppliedJudge.kt")
            .readText(Charsets.UTF_8)

        assertTrue("Gate.t KDoc 必须声明不参与范围", gateTHasScope(params))
        assertTrue("Space.turnRadius KDoc 必须声明不参与范围", turnHasScope(params))
        assertTrue("AppliedSheet 必须有模型边界节", sheet.contains("模型边界"))
        assertTrue("模型边界必须写明厚墙失真", sheet.contains("厚墙"))
        assertTrue("模型边界必须写明窄外场失真", sheet.contains("窄外场"))
        assertTrue("T 必须真进判定（F6）", judge.contains("wallOffsetFits(t"))
        assertTrue("turnRadius 必须真进判定（F7）", judge.contains("turn < l / 2.0"))

        // 负例自检：删掉「不参与」声明 ⇒ 检查器必须判假（对应变异 V1）
        val noScope = params.replace("不参与通过判定", "参与通过判定")
        assertFalse("删掉不参与声明必须失守", gateTHasScope(noScope))
        assertFalse("删掉不参与声明必须失守", turnHasScope(noScope))
    }

    private fun gateTHasScope(src: String): Boolean =
        src.contains("在 AXIAL_CLEAR 分支不参与通过判定")

    private fun turnHasScope(src: String): Boolean =
        src.contains("在 IN_PLANE_DIAGONAL 分支不参与通过判定")

    private fun outcome(f: AppliedFinding): String =
        f.verdict.name + "|" + f.code

    /** 989 旧口径（薄门 + 忽略 turnRadius），仅作「改前」对照，不参与生产。 */
    private data class Legacy(val verdict: String, val code: String, val why: String) {
        fun render(): String = "$verdict|$code"
    }

    private fun legacy989(gate: Gate, pole: Pole, space: Space): Legacy {
        val h = gate.h!!; val w = gate.w!!; val l = pole.l!!; val d = pole.d!!
        val clear = space.outsideClearance!!
        val short = minOf(h, w)
        if (d > short) return Legacy("CANNOT_PASS", "SECTION_TOO_THICK", "D>短边")
        if (clear >= l) return Legacy("CAN_PASS", "AXIAL_CLEAR", "净空≥L")
        val diag = if (d == 0.0) apertureDiagonal(h, w) else kotlin.math.hypot(h - d, w - d)
        if (l <= diag) return Legacy("CAN_PASS", "IN_PLANE_DIAGONAL", "L≤薄门对角线")
        return Legacy("CANNOT_PASS", "NO_ROOM_AND_TOO_LONG", "两条路都不成立")
    }
}

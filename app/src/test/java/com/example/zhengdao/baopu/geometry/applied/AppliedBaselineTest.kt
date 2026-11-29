// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.geometry.applied

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 989 · M5 基准回放：直接读 docs/geometry/applied-gate-baseline-989.json，逐组喂 [AppliedJudge]。
 * 基准是唯一真相源，期望值来自解析几何手算（source 列），不是主实现输出。
 * 984 可用同一份 JSON 回放：本测试证明格式可读、判定可复现。
 */
class AppliedBaselineTest {

    private fun baselineFile(): File {
        val candidates = listOf(
            File("../docs/geometry/applied-gate-baseline-989.json"), // cwd = app/
            File("docs/geometry/applied-gate-baseline-989.json"),    // cwd = 仓根
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("找不到基准 JSON（试过：${candidates.joinToString { it.path }}）")
    }

    private fun cases(): List<JSONObject> {
        val root = JSONObject(baselineFile().readText(Charsets.UTF_8))
        val arr = root.getJSONArray("cases")
        return (0 until arr.length()).map { arr.getJSONObject(it) }
    }

    private fun num(o: JSONObject, key: String): Double? {
        if (o.isNull(key)) return null
        return o.getDouble(key)
    }

    @Test
    fun `G6_全部基准逐组回放_期望值与代码一致`() {
        val cases = cases()
        assertTrue("基准至少 15 组，实得 ${cases.size}", cases.size >= 15)
        cases.forEach { c ->
            val gateObj = c.getJSONObject("gate")
            val poleObj = c.getJSONObject("pole")
            val spaceObj = c.getJSONObject("space")
            val gate = Gate(num(gateObj, "h"), num(gateObj, "w"), num(gateObj, "t"))
            val pole = Pole(num(poleObj, "l"), num(poleObj, "d"), poleObj.optBoolean("rigid"))
            val space = Space(num(spaceObj, "outsideClearance"), num(spaceObj, "turnRadius"))
            val finding = AppliedJudge.check(gate, pole, space)
            val exp = c.getJSONObject("expect")
            assertEquals(
                "[${c.getString("id")}] verdict",
                exp.getString("verdict"),
                finding.verdict.name,
            )
            assertEquals(
                "[${c.getString("id")}] code",
                exp.getString("code"),
                finding.code,
            )
            val src = c.getString("source")
            assertTrue(
                "[${c.getString("id")}] 期望值必须标注来源（公式号 F/G 或边界纪律声明）",
                Regex("[FG]\\d|边界|G5").containsMatchIn(src),
            )
        }
    }

    @Test
    fun `G4_边界类别覆盖至少四类`() {
        val kinds = cases().map { it.getString("boundary") }.toSet()
        assertTrue("边界类别不足四类：$kinds", kinds.size >= 4)
        val mustHave = listOf("边界 L=H", "边界 L=W", "边界 D≈W", "极大 T")
        mustHave.forEach { assertTrue("缺边界类 $it", kinds.any { k -> k.contains(it) }) }
    }

    @Test
    fun `G1_三态在基准中齐备`() {
        val verdicts = cases().map { it.getJSONObject("expect").getString("verdict") }.toSet()
        assertEquals("三态必须齐", setOf("CAN_PASS", "CANNOT_PASS", "INSUFFICIENT"), verdicts)
    }
}

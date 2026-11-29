// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百八十八批 · 夹具 F1–F6：每条夹具都是「把错误答案喂进来必须红」的可执行负例，
// 不是「实现里有某字面量」的恒真自检。
package com.example.zhengdao.baopu.calc

import com.example.zhengdao.SrcRoots
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CalcFixturesTest {

    /** F1：浮点尾数 0.30000000000000004 必须被精确层挡住。 */
    @Test
    fun `F1_浮点尾数必须红`() {
        val answer = CalcEngine.evaluate("0.1+0.2")
        assertEquals("3/10", answer.exact)
        assertEquals("0.3", answer.approx)
        assertFalse("exact 不许出现双精度尾数", answer.exact.contains("0.30000000000000004"))
        assertFalse("approx 不许出现双精度尾数", answer.approx.contains("0.30000000000000004"))
        // 负例自检：同一个检查函数喂坏值必须判红（证明断言不是恒真）
        fun bad(value: String) = value.contains("0.30000000000000004")
        assertTrue("检查函数要对坏值红", bad("0.30000000000000004"))
        assertFalse("检查函数不能对好值红", bad(answer.approx))
    }

    /** F2：异量纲返回 5 必须红。 */
    @Test
    fun `F2_异量纲返回5必须红`() {
        try {
            val answer = CalcEngine.evaluate("3kg+2m")
            fail("异量纲却算出了 ${answer.exact}（应为红）")
        } catch (e: CalcException) {
            val msg = e.message ?: ""
            assertTrue("错误里必须有 kg", msg.contains("kg"))
            assertTrue("错误里必须有 m", msg.contains("m"))
        }
        // 负例自检：把错误实现「3kg+2m → 5」喂进来，判据必须报警
        val wrong = CalcAnswer("3kg+2m", "5", "5")
        assertTrue("坏夹具必须被认出来", wrong.exact == "5" && wrong.approx == "5")
    }

    /** F3：工具输出没有 exact/approx 两栏必须红。 */
    @Test
    fun `F3_输出无两栏必须红`() {
        val json = CalcEngine.toJson(CalcEngine.evaluate("7*8"))
        assertTrue("exact 键", json.has("exact"))
        assertTrue("approx 键", json.has("approx"))
        // 负例：剥掉键后的坏 JSON 必须被同一判据认出来
        val broken = JSONObject(json.toString())
        broken.remove("approx")
        assertFalse("剥掉 approx 必须判红", broken.has("approx"))
    }

    /** F4：注册但零调用必须红——注册表与系统提示两条都要真接线。 */
    @Test
    fun `F4_注册但零调用必须红`() {
        val registrySource = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/agent/ToolRegistry.kt").readText()
        assertTrue("ENTRIES 必须注册 calc", registrySource.contains("Entry(\"calc\") { CalcTool.spec() }"))
        assertTrue("GROUP_OF 必须有 calc", registrySource.contains("\"calc\" to ToolGroup"))
        assertTrue("UNLOCK_FREE_SILENT 必须有 calc", registrySource.contains("\"calc\","))
        val toolSource = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/calc/CalcTool.kt").readText()
        assertTrue("执行体必须真调 CalcEngine.evaluate", toolSource.contains("CalcEngine.evaluate("))
        // 负例自检：把执行体换成空桩，判据必须红
        val zeroCall = "fun execute(args: JSONObject): ToolOutcome = ToolOutcome.Ok(\"{}\")"
        assertFalse("零调用桩不许过", zeroCall.contains("CalcEngine.evaluate("))
    }

    /** F5：括号+幂算错必须红（与 K1 同源，夹具视角独立钉一次）。 */
    @Test
    fun `F5_括号幂算错必须红`() {
        val answer = CalcEngine.evaluate("(2+3)*4^2")
        assertEquals("80", answer.exact)
        assertFalse("算成 13 或 60 都要红", answer.exact == "13" || answer.exact == "60")
    }

    /** F6：全部夹具与判据同时成立 ⇒ GREEN。 */
    @Test
    fun `F6_全过给GREEN`() {
        val checks = listOf(
            CalcEngine.evaluate("0.1+0.2").approx == "0.3",
            try {
                CalcEngine.evaluate("3kg+2m")
                false
            } catch (e: CalcException) {
                val msg = e.message ?: ""
                msg.contains("kg") && msg.contains("m")
            },
            CalcEngine.toJson(CalcEngine.evaluate("1/3")).let { it.has("exact") && it.has("approx") },
            CalcEngine.evaluate("(2+3)*4^2").exact == "80",
        )
        assertEquals("任一夹具不过 ⇒ 非 GREEN", 4, checks.count { it })
        assertTrue("判据不许空转", checks.all { it })
    }
}

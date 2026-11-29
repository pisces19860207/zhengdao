// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百八十八批 · K1 真解析 / K2 两栏 / K3 异量纲 / K4 标注 / K7 手算对拍 ≥20 例。
// 期望值全部由**手算**写出（不是拿实现反填），含 0、负数、大数、循环小数、单位混算。
package com.example.zhengdao.baopu.calc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CalcEngineTest {

    /** 手算对拍表：expression → (exact 栏, approx 栏)。 */
    private val cases: List<Triple<String, String, String>> = listOf(
        Triple("7*8", "56", "56"),                                   // 01 四则
        Triple("0.1+0.2", "3/10", "0.3"),                             // 02 浮点陷阱
        Triple("1/3", "1/3", "0.333333333333"),                       // 03 循环小数两栏
        Triple("2/3", "2/3", "0.666666666667"),                       // 04 循环小数四舍五入
        Triple("0", "0", "0"),                                        // 05 零
        Triple("0-7", "-7", "-7"),                                    // 06 负数
        Triple("-3*(-8)", "24", "24"),                                // 07 负负得正
        Triple("(2+3)*4^2", "80", "80"),                              // 08 括号+幂（F5）
        Triple("2^10", "1024", "1024"),                               // 09 幂
        Triple("2^0", "1", "1"),                                      // 10 零次幂
        Triple("10/4", "5/2", "2.5"),                                 // 11 有限小数
        Triple("1/7", "1/7", "0.142857142857"),                        // 12 长循环节
        Triple("1000000000000*1000000000000", "1000000000000000000000000", "1000000000000000000000000"), // 13 大数
        Triple("50%", "1/2", "0.5"),                                  // 14 百分号
        Triple("200*10%", "20", "20"),                                // 15 百分号参与乘法
        Triple("3.5kg+200g", "37/10kg", "3.7kg"),                     // 16 同量纲单位混算
        Triple("1km+250m", "5/4km", "1.25km"),                        // 17 公制换算
        Triple("2h+30min", "5/2h", "2.5h"),                           // 18 时间换算
        Triple("sqrt(16)", "4", "4"),                                 // 19 完全平方开方
        Triple("sqrt(2)", "√2", "1.414213562373"),                    // 20 无理数开方两栏
        Triple("round(1/3,4)", "3333/10000", "0.3333"),               // 21 四舍五入
        Triple("10-3-2", "5", "5"),                                   // 22 左结合
        Triple("2+3*4", "14", "14"),                                  // 23 乘优先于加（真解析）
        Triple("1/2+1/3", "5/6", "0.833333333333"),                   // 24 分数加法
    )

    @Test
    fun `K7_手算对拍24例_exact与approx双栏全过`() {
        assertEquals("对拍表至少 20 例", true, cases.size >= 20)
        cases.forEach { (expression, exact, approx) ->
            val got = CalcEngine.evaluate(expression)
            assertEquals("exact 栏 $expression", exact, got.exact)
            assertEquals("approx 栏 $expression", approx, got.approx)
        }
    }

    @Test
    fun `K1_真解析_优先级与括号不是字符串替换`() {
        // 正则替换式实现会把 2+3*4 按左结合算成 20；真解析必须是 14。
        assertEquals("14", CalcEngine.evaluate("2+3*4").exact)
        assertEquals("20", CalcEngine.evaluate("(2+3)*4").exact)
        assertEquals("80", CalcEngine.evaluate("(2+3)*4^2").exact)
        // 幂右结合：2^(3^2)=512，而非 (2^3)^2=64
        assertEquals("512", CalcEngine.evaluate("2^3^2").exact)
    }

    @Test
    fun `K1_非法表达式报人话不返回半截结果`() {
        listOf("", "1+", "(1+2", "2^^3", "1/0", "foo(2)", "3@4", "2 3").forEach { bad ->
            try {
                CalcEngine.evaluate(bad)
                fail("非法表达式「$bad」竟然算出了结果")
            } catch (e: CalcException) {
                val msg = e.message ?: ""
                assertTrue("报错要有人话：$msg", msg.isNotBlank())
            }
        }
    }

    @Test
    fun `K2_除不尽给精确分数加小数两栏`() {
        val third = CalcEngine.evaluate("1/3")
        assertEquals("1/3", third.exact)
        assertEquals("0.333333333333", third.approx)
        assertNotEquals("两栏不许相同（否则就是拿近似冒充精确）", third.exact, third.approx)
    }

    @Test
    fun `K3_异量纲报错并点名两个单位`() {
        try {
            CalcEngine.evaluate("3kg+2m")
            fail("异量纲相加必须报错")
        } catch (e: CalcException) {
            val text = e.message ?: ""
            assertTrue("要说清 kg：$text", text.contains("kg"))
            assertTrue("要说清 m：$text", text.contains("m"))
            assertTrue("要说明量纲不同：$text", text.contains("量纲不同"))
            assertTrue("不许猜换算：$text", text.contains("不猜"))
        }
    }

    @Test
    fun `K3_同量纲可加_跨单位归一到左值单位`() {
        assertEquals("37/10kg", CalcEngine.evaluate("3.5kg+200g").exact)
        assertEquals("3.7kg", CalcEngine.evaluate("3.5kg+200g").approx)
        // 反过来写也成立（归一到右值单位）
        assertEquals("3700g", CalcEngine.evaluate("200g+3.5kg").exact)
    }

    @Test
    fun `K4_输出标注exact与approx两键`() {
        val json = CalcEngine.toJson(CalcEngine.evaluate("1/3"))
        assertTrue("缺 exact 键", json.has("exact"))
        assertTrue("缺 approx 键", json.has("approx"))
        assertEquals("1/3", json.getString("exact"))
        assertEquals("0.333333333333", json.getString("approx"))
        val text = CalcEngine.toText(CalcEngine.evaluate("1/3"))
        assertTrue("人话输出也要带两栏标注：$text", text.contains("exact") && text.contains("approx"))
    }

    @Test
    fun `K1_零除与上限都按人话拒`() {
        try {
            CalcEngine.evaluate("1/0")
            fail("零除必须报错")
        } catch (e: CalcException) {
            assertTrue((e.message ?: "").contains("0"))
        }
        try {
            CalcEngine.evaluate("1+".repeat(300))
            fail("超长表达式必须报错")
        } catch (e: CalcException) {
            assertTrue((e.message ?: "").contains("太长"))
        }
    }
}

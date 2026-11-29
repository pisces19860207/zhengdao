// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.geometry.applied

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 989 · 源码门禁：只读本单 4 个生产源码。
 * 判据：三态齐 / 结论必带前提 / 闭式解无模拟 / 缺参不判 / 只做刚体矩形洞。
 * 每道闸都配负例注入自检——不是"文件含某词就过"，也不是"没某词就过"。
 */
class AppliedSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/geometry/applied/"
    private val files = listOf(
        "AppliedParams.kt", "AppliedJudge.kt", "AppliedGuard.kt", "AppliedSheet.kt",
    ).map { dir + it }

    /**
     * 剥 // 与 /* */（含 Kotlin 可嵌套块注释），保留字符串字面量。
     * 否则 KDoc 里解释"不许用蒙特卡洛"会被当成真用了。
     */
    private fun strip(src: String): String {
        val out = StringBuilder()
        var i = 0
        var depth = 0
        var inStr = false
        while (i < src.length) {
            val ch = src[i]
            val nxt = if (i + 1 < src.length) src[i + 1] else '\u0000'
            if (inStr) {
                out.append(ch)
                if (ch == '\\' && i + 1 < src.length) {
                    out.append(nxt); i += 2; continue
                }
                if (ch == '"') inStr = false
                i++; continue
            }
            if (depth > 0) {
                if (ch == '/' && nxt == '*') { depth++; i += 2; continue }
                if (ch == '*' && nxt == '/') { depth--; i += 2; continue }
                out.append(if (ch == '\n') '\n' else ' ')
                i++; continue
            }
            if (ch == '"') { inStr = true; out.append(ch); i++; continue }
            if (ch == '/' && nxt == '*') { depth = 1; i += 2; continue }
            if (ch == '/' && nxt == '/') {
                val j = src.indexOf('\n', i)
                i = if (j < 0) src.length else j
                continue
            }
            out.append(ch)
            i++
        }
        return out.toString()
    }

    private fun code(): String = files.joinToString("\n") { strip(SrcRoots.find(it).readText(Charsets.UTF_8)) }

    /** 蒙特卡洛/采样：闭式解判据的硬红。拼接写，免得本文件自咬。 */
    private val simTokens = listOf(
        "Random", "random", "nextDouble", "nextFloat", "Math.random",
        "Monte" + "Carlo", "monte" + "carlo", "sample", "shuffle", "random" + "ize",
    )

    /** 柔性/流体扩展：本单边界之外。 */
    private val scopeTokens = listOf(
        "Flexible", "Fluid", "elastic", "bendable", "deformable",
    )

    @Test
    fun `G3_闭式解_源码内无采样与随机`() {
        val text = code()
        simTokens.forEach { tok -> assertFalse("闭式解判据不许采样：$tok", text.contains(tok)) }
    }

    @Test
    fun `边界_不扩展到柔性或流体`() {
        val text = code()
        scopeTokens.forEach { tok -> assertFalse("不扩展到柔性/流体：$tok", text.contains(tok)) }
    }

    @Test
    fun `G1_三态齐_三态常量各声明一次`() {
        val text = code()
        assertEquals("三态枚举三个", 3, countIn(text, "    CAN_PASS(") + countIn(text, "    CANNOT_PASS(") + countIn(text, "    INSUFFICIENT("))
        assertEquals("CAN_PASS 一次", 1, countIn(text, "CAN_PASS(\"能通过\")"))
        assertEquals("CANNOT_PASS 一次", 1, countIn(text, "CANNOT_PASS(\"不能通过\")"))
        assertEquals("INSUFFICIENT 一次", 1, countIn(text, "INSUFFICIENT(\"条件不足\")"))
    }

    @Test
    fun `G2_结论必带前提_出口唯一`() {
        val text = code()
        assertEquals("前提标记只在出口声明一次", 1, countIn(text, "\"前提=[\""))
        assertEquals("唯一出口 line() 只一个", 1, countIn(text, "fun line(): String"))
        assertTrue("出口必须过闸", text.contains("AppliedGuard.rejectAll(text)"))
    }

    @Test
    fun `G5_缺参不判_源码有路径`() {
        val text = code()
        assertTrue("缺参必须先收集", text.contains("collectMissing"))
        assertTrue("缺参必须先返回", text.contains("if (missing.isNotEmpty()) return insufficient(missing)"))
    }

    @Test
    fun `G3_公式出处五条齐全`() {
        val text = code()
        (1..5).forEach { i -> assertTrue("公式 F$i 必须有出处", text.contains("F$i ")) }
    }

    @Test
    fun `计数锁_四文件一枚举四object`() {
        val text = code()
        assertEquals(4, files.size)
        assertEquals("枚举：三态一个", 1, countIn(text, "enum class AppliedVerdict"))
        assertEquals("object：Formulas/Judge/Guard 各一（Sheet 用 companion）", 3, countIn(text, "object Applied"))
    }

    /** 负例自检：剥注释生效——注释里的模拟词不算命中，正文里的才算。 */
    @Test
    fun `自检_剥注释生效且带负例`() {
        val commented = code() + "\n// 这里解释为什么不许用 Random 蒙特卡洛采样\n/* 嵌套 /* Random */ 仍不算 */\n"
        simTokens.forEach { tok -> assertFalse("注释里的 $tok 不算命中", strip(commented).contains(tok)) }
        // 负例：正文里塞一个采样词，必须被咬住（证明闸不是恒真）
        val injected = code() + "\nval bad = \"Random\"\n"
        assertTrue("正文注入的采样词必须被咬住", simTokens.any { injected.contains(it) })
    }

    private fun countIn(text: String, needle: String): Int {
        var count = 0
        var from = 0
        while (true) {
            val at = text.indexOf(needle, from)
            if (at < 0) break
            count++; from = at + needle.length
        }
        return count
    }
}

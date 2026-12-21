// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十一批 · 源码门禁（硬规七）：剥注释扫真代码——全 internal、零 IO/时钟/装配/
// 裁决、零新增公开面、规则可解释、阈值档与三段判据在场。每道闸配负例注入自检，不是恒真。
package com.example.zhengdao.baopu.predictive

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PredictiveSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/predictive/"
    private val files = listOf(
        "PredictiveTiers.kt", "PredictiveModel.kt", "PredictiveCoding.kt", "PredictiveReporter.kt",
    )
    private val sources: List<Pair<String, String>> = files.map { it to SrcRoots.find(dir + it).readText() }

    private fun code(): String = sources.joinToString("\n") { (_, src) -> stripComments(src) }
    private fun codeOf(name: String): String = stripComments(SrcRoots.find(dir + name).readText())

    /** 硬规七：非 internal/private 的顶层声明 = 新增公开面（本包全 internal）。只匹配行首无缩进的顶层声明。 */
    private val publicDecl = Regex(
        """(?m)^(?=[^\s])(?!internal\b)(?!private\b)(class|object|interface|enum class|typealias|data class|sealed class|fun|val|var)\s+\w+""",
    )

    /** 零 IO / 时钟 / 装配 / 随机 / 浮点自算。 */
    private val impureTokens = listOf(
        "java.io", "File(", "SharedPreferences", "getenv", "currentTimeMillis", "nanoTime",
        "Random", "ZhengdaoApp", "Wiring", "BaopuSql", "toDouble", "toFloat", "Math.", "sqrt", "pow(",
    )

    /** 只报不裁决：不得成词（输出行只给差异，不给 verdict）。 */
    private val verdictTokens = listOf("裁决", "判定", "处置", "通过", "否决", "打回", "VERDICT", "veto", "apply(", "SimLevel")

    @Test
    fun `硬规七_全internal零公开面`() {
        val text = code()
        val leaked = publicDecl.findAll(text).map { it.value }.toList()
        assertTrue("本包不得有非 internal/private 的顶层声明：$leaked", leaked.isEmpty())
        // 正向：四类顶层声明确实在场（防闸空转——不是因为没声明才零匹配）
        assertTrue("internal 声明须在场", text.contains("internal object PredictiveCoding"))
        assertTrue("internal 枚举须在场", text.contains("internal enum class SurpriseTier"))
    }

    @Test
    fun `硬规七_零IO零时钟零装配零随机零浮点`() {
        val text = code()
        impureTokens.forEach { tok -> assertFalse("不得成词：$tok", text.contains(tok)) }
    }

    @Test
    fun `只报不裁决_源码与输出行无裁决词`() {
        val text = code()
        verdictTokens.forEach { tok -> assertFalse("不得成词：$tok", text.contains(tok)) }
    }

    @Test
    fun `R1_三段判据与四档在场`() {
        val c = codeOf("PredictiveCoding.kt")
        listOf("fun predict", "fun surprise", "fun reportLine").forEach { tok ->
            assertTrue("三段判据须在场：$tok", c.contains(tok))
        }
        val t = codeOf("PredictiveTiers.kt")
        listOf("NONE", "LOW", "MID", "HIGH", "UNKNOWN", "REPORT_TIER").forEach { tok ->
            assertTrue("惊异档须在场：$tok", t.contains(tok))
        }
    }

    @Test
    fun `R2_阈值档为HIGH且低档不刷屏在场`() {
        val t = codeOf("PredictiveTiers.kt")
        assertTrue("阈值档须为 HIGH", t.contains("REPORT_TIER: SurpriseTier = SurpriseTier.HIGH"))
        val r = codeOf("PredictiveReporter.kt")
        assertTrue("低惊异抑制计数须在场", r.contains("suppressed++"))
        assertTrue("report 时才上行须在场", r.contains("reading.report"))
    }

    @Test
    fun `R4_冲突缺数据判UNKNOWN不硬算在场`() {
        val c = codeOf("PredictiveCoding.kt")
        assertTrue("冲突判据须在场", c.contains("conflicted"))
        assertTrue("UNKNOWN 出口须在场", c.contains("SurpriseTier.UNKNOWN"))
        assertTrue("无共同维判 UNKNOWN 须在场", c.contains("common.isEmpty()"))
    }

    @Test
    fun `防闸空转_四份主源码都真被读到`() {
        assertEquals(4, sources.size)
        sources.forEach { (name, src) ->
            assertTrue("$name 剥注释后须有代码（闸空转）", stripComments(src).trim().length > 200)
        }
    }

    // ── 闸有牙：负例注入自检 ─────────────────────────────────────────────
    @Test
    fun `闸自检_装配IO裁决词注入成词必被咬住`() {
        val poisoned = stripComments("val s = \"File( currentTimeMillis Random 裁决 veto \"")
        assertTrue(impureTokens.any { poisoned.contains(it) })
        assertTrue(verdictTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val only = stripComments("// File( currentTimeMillis 裁决 veto\nval ok = 1\n/* Random 判回 */")
        assertFalse(impureTokens.any { only.contains(it) })
        assertFalse(verdictTokens.any { only.contains(it) })
    }

    @Test
    fun `闸自检_公开面注入必被咬住`() {
        val poisoned = "class Leaked {}"
        assertTrue(publicDecl.containsMatchIn(poisoned))
        assertFalse(poisoned.trimStart().startsWith("internal "))
    }

    @Test
    fun `闸自检_嵌套块注释与字符串分别处理`() {
        val nested = stripComments("/* 外 /* 内 */ 尾 */ val ok = 1")
        assertFalse(nested.contains("内"))
        assertTrue(nested.contains("val ok = 1"))
        val inString = stripComments("val s = \"裁决\"")
        assertTrue("字符串不剥：门禁仍能扫到字面量", inString.contains("裁决"))
    }

    /** 行/块注释整段换空格（保留换行）；字符串原样保留。Kotlin 块注释可嵌套。 */
    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> i = skipLine(src, i, out)
                two == "/*" -> i = skipBlock(src, i, out)
                src[i] == '"' -> i = copyString(src, i, out)
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        out.append("  ")
        while (i < src.length && src[i] != '\n') { out.append(' '); i++ }
        return i
    }

    private fun skipBlock(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        var depth = 1
        out.append("  ")
        while (i < src.length && depth > 0) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            if (two == "/*") { depth++; out.append("  "); i += 2 }
            else if (two == "*/") { depth--; out.append("  "); i += 2 }
            else { if (src[i] != '\n') out.append(' ') else out.append('\n'); i++ }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(src[i]); i++
        while (i < src.length) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < src.length) { out.append(src[i + 1]); i += 2; continue }
            if (src[i] == '"') { i++; break }
            i++
        }
        return i
    }
}

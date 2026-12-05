package com.example.zhengdao.baopu.state.need

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第一千一百四十五批 · 源码形状闸（R1／R4 的机器落点）＋ 730／658 未动 canary。
 *
 * 三条纪律：
 * ① 判据带**负例**：解析器对坏例子必须喊，对好例子不喊（只写正例＝恒真）。
 * ② 撞名判在**声明**上，不判在注释上（本包注释里正常会提到 ThermalBand 作对照）。
 * ③ 730／658／impact 的档位行留一条 canary：谁动了，这里就红，逼着回头复核。
 */
class NeedSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/need/"
    private val files = listOf("NeedGrades.kt", "NeedCatalog.kt", "NeedGuard.kt", "NeedSheet.kt").map { dir + it }

    private fun code(): String = files.joinToString("\n") { stripComments(SrcRoots.find(it).readText()) }

    @Test
    fun `边界_四个生产文件全部存在`() {
        files.forEach { assertTrue(it, SrcRoots.find(it).exists()) }
    }

    @Test
    fun `边界_零IO零随机零时钟零装配零落库`() {
        val text = code()
        listOf(
            "Random", "currentTimeMillis", "nanoTime", "java.io", "readText", "getenv", "File(", "URL",
            "RunEngine", "Wiring", "Assembler", "ZhengdaoApp", "BaopuSql", "Context",
        ).forEach { assertFalse("纯函数层不得出现 $it", text.contains(it)) }
    }

    @Test
    fun `边界_顶层声明全internal_公开面零变化`() {
        files.forEach { path ->
            val text = SrcRoots.find(path).readText()
            val decls = text.lines()
                .filter { it.isNotBlank() && !it.first().isWhitespace() }
                .filter { DECL_LINE.containsMatchIn(it) }
            assertTrue(path + " 没有顶层声明？", decls.isNotEmpty())
            decls.forEach { assertTrue("$path 有非 internal 顶层声明：$it", it.startsWith("internal ")) }
        }
    }

    @Test
    fun `边界_不引730_658_impact_只许引805那把尺子`() {
        val imports = code().lineSequence().map { it.trim() }
            .filter { it.startsWith("import com.example.") }.toList()
        assertEquals(listOf("import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard"), imports)
        // 只借 805 的判词尺子，不引它们的类型、不复制它们的表。
        assertFalse(code().contains("state.thermo"))
        assertFalse(code().contains("state.physiology"))
        assertFalse(code().contains("state.impact"))
    }

    @Test
    fun `R4_真源码里没有与730_658同名的声明`() {
        val text = code()
        val declared = NeedGuard.declaredNames(text)
        assertEquals(emptyList<String>(), declared.filter { it in NeedCatalog.FOREIGN_NAMES })
        // 三个维度确实被声明出来了（不是只写在注释里）。
        NeedGuard.REQUIRED_DIMS.forEach { assertTrue("缺声明 " + it, it in declared) }
        // 名册本身是字符串字面量，允许出现名字；但「声明它」不许。
        assertFalse(text.contains("enum class ThermalBand"))
        assertFalse(text.contains("enum class Fatigue"))
    }

    @Test
    fun `R4_撞名只在声明上判_注释与字符串不算但声明算`() {
        // 负例：注释里提到 730 的 ThermalBand，剥完注释后不该算撞名。
        val commented = stripComments("// 730 的 ThermalBand 是局部温湿，与本单不同物\ninternal enum class HungerTier(val level: Int)")
        assertFalse("ThermalBand" in NeedGuard.declaredNames(commented))
        // 正例对照：同一个名字写成声明，必须被认出来（解析器不是恒空）。
        val declared = stripComments("internal enum class ThermalBand(val level: Int, val label: String)")
        assertTrue("ThermalBand" in NeedGuard.declaredNames(declared))
        // 字符串里出现名字也不算撞名（名册正是这么写的）。
        val inString = stripComments("val n = \"ThermalBand\"")
        assertEquals(emptyList<String>(), NeedGuard.declaredNames(inString).filter { it in NeedCatalog.FOREIGN_NAMES })
    }

    @Test
    fun `canary_730与658与impact的档位行一字未动`() {
        val thermo = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/thermo/ThermoGrades.kt").readText()
        assertTrue(
            "730 的 ThermalBand 声明被改了：本单不许动 730",
            thermo.contains("internal enum class ThermalBand(val level: Int, val label: String) {"),
        )
        val physio = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/physiology/PhysioGrades.kt").readText()
        assertTrue(
            "658 的 Fatigue 档被改了：本单不许动 658",
            physio.contains("internal enum class Fatigue("),
        )
        val impact = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/impact/ImpactGrades.kt").readText()
        assertTrue(
            "impact 的 RecoveryTier 被改了：本单不许动它",
            impact.contains("internal enum class RecoveryTier(val level: Int, val label: String, val budgetRounds: Int) {"),
        )
    }

    @Test
    fun `边界_档位层没有浮点也没有字节级类型`() {
        val text = code()
        listOf("Double", "Float", "BigDecimal").forEach { assertFalse("档位层不得出现 " + it, text.contains(it)) }
    }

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

    companion object {
        /** 顶层声明首行：允许带可见性修饰符，断言时再逐行要求是 internal。 */
        private val DECL_LINE = Regex(
            "^(public |internal |private |protected )?" +
                "(enum class|object|data class|class|interface|fun|const val|val|var|typealias)\\b",
        )
    }
}

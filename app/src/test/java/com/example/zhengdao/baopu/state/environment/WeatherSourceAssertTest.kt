// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.state.environment

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第一千一百四十四批 · 源码形状闸（R1／R3／R4／R5／R6）＋ 657 未动 canary（夹具 F2）。
 *
 * 三条纪律：
 * ① 判据带负例：解析器对坏例子必须喊、对好例子不喊（只写正例＝恒真）。
 * ② 撞名判在**声明**上，不判在注释上（本包注释里正常会提到 657 作对照）。
 * ③ 657 的风级/日照/湿度档位行逐字 canary：谁动了，这里就红，逼着回头复核。
 */
class WeatherSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/environment/"
    private val files = listOf("WeatherGrades.kt", "WeatherCatalog.kt", "WeatherGuard.kt", "WeatherSheet.kt")
        .map { dir + it }

    /** 真源码（剥注释后判定声明形状；字面量检查用原文）。 */
    private fun code(): String = files.joinToString("\n") { strip(SrcRoots.find(it).readText()) }

    @Test
    fun `边界_四个生产文件全部存在`() {
        files.forEach { assertTrue(it, SrcRoots.find(it).exists()) }
    }

    @Test
    fun `R6_顶层声明全internal_公开面零变化`() {
        files.forEach { path ->
            val decls = SrcRoots.find(path).readText().lines()
                .filter { it.isNotBlank() && !it.first().isWhitespace() }
                .filter { TOP_DECL.containsMatchIn(it) }
            assertTrue(path + " 没有顶层声明？", decls.isNotEmpty())
            decls.forEach { assertTrue("$path 有非 internal 顶层声明：$it", it.startsWith("internal ")) }
        }
        val all = files.sumOf { path ->
            SrcRoots.find(path).readText().lines().count { TOP_DECL.containsMatchIn(it) }
        }
        assertEquals("本批 12 个顶层声明（8 枚举/常量＋1 目录＋1 判据＋2 出口）", 12, all)
    }

    @Test
    fun `边界_纯档位层零IO零随机零时钟零装配`() {
        val text = code()
        listOf("Random", "currentTimeMillis", "nanoTime", "java.io", "readText", "getenv", "File(", "URL",
            "RunEngine", "Wiring", "Assembler", "ZhengdaoApp", "BaopuSql", "Context",
        ).forEach { assertFalse("档位层不得出现 $it", text.contains(it)) }
    }

    @Test
    fun `边界_无浮点无字节级类型_只给档`() {
        val text = code()
        listOf("Double", "Float", "BigDecimal").forEach { assertFalse("档位层不得出现 $it", text.contains(it)) }
    }

    @Test
    fun `R1_真源码三维齐`() {
        val declared = WeatherGuard.declaredNames(code())
        WeatherGuard.REQUIRED_DIMS.forEach { assertTrue("缺声明 $it", it in declared) }
        assertEquals(emptyList<Any>(), WeatherGuard.nameProblems(code())
            .filter { it.verdict == WeatherVerdict.RED })
    }

    @Test
    fun `R5_真源码三枚举与1142同批风格一致`() {
        val f = WeatherGuard.styleProblems(code())
        assertEquals(listOf(WeatherCodes.OK_STYLE), f.map { it.code })
        assertEquals(emptyList<Any>(), f.filter { it.verdict == WeatherVerdict.RED })
    }

    @Test
    fun `R4_真源码里没有657类型名的声明`() {
        val declared = WeatherGuard.declaredNames(code())
        assertEquals(emptyList<Any>(), declared.filter { it in WeatherCatalog.W657_NAMES })
        // 负例：注释里提到 657 的类型名不算声明。
        val commented = strip("// WindTable 是 657 的风级表\ninternal enum class Temperature(")
        assertEquals(emptyList<Any>(), WeatherGuard.declaredNames(commented).filter { it in WeatherCatalog.W657_NAMES })
        // 正例对照：同一个名字写成声明必须被认出来（解析器不是恒空）。
        assertTrue("WindTable" in WeatherGuard.declaredNames("internal enum class WindTable("))
    }

    @Test
    fun `R4_canary_真读盘确认657风级日照湿度档位行一字未动`() {
        val sources = WeatherCatalog.W657_CANARY.keys.associateWith { SrcRoots.find(it).readText() }
        val f = WeatherGuard.canary657(sources)
        assertEquals(listOf(WeatherCodes.OK_657), f.map { it.code })
        assertEquals(emptyList<Any>(), f.filter { it.verdict == WeatherVerdict.RED })
        assertEquals(3, sources.size)
    }

    @Test
    fun `R3_真源码四个生产文件无度数雨量单位字面量`() {
        files.forEach { path ->
            val raw = SrcRoots.find(path).readText()
            listOf("\u2103", "\u00B0C", "\u6beb\u7c73").forEach { unit ->
                assertFalse("$path 出现读数单位：$unit", raw.contains(unit, ignoreCase = true))
            }
            // 拉丁单位要按整词判：summary 里的 mm 不是雨量单位（805 的度量闸同口径）。
            assertFalse("$path 出现雨量单位", Regex("\\bmm\\b", RegexOption.IGNORE_CASE).containsMatchIn(raw))
        }
    }

    @Test
    fun `剥注释_嵌套块注释与字符串都处理对`() {
        val s = strip("/* 外 /* 内 */ 还是注释 */ internal enum class Temperature(")
        assertEquals(listOf("Temperature"), WeatherGuard.declaredNames(s))
        // 字符串里的名字不算声明（剥注释保留字符串，判据只认 class 声明形）。
        val inString = strip("val n = \"Disaster\"")
        assertEquals(emptyList<Any>(), WeatherGuard.declaredNames(inString))
        val line = strip("// internal enum class X(\ninternal enum class Precipitation(")
        assertEquals(listOf("Precipitation"), WeatherGuard.declaredNames(line))
    }

    companion object {
        /** 顶层声明行：class / enum class / object / const val / data class。 */
        private val TOP_DECL = Regex("^(internal )?(data class|enum class|class|object|const val) ")

        /** 剥注释：Kotlin 块注释可嵌套，字符串/字符字面量原样保留。 */
        private fun strip(src: String): String {
            var out = ""
            var i = 0
            var depth = 0
            var quote = '\u0000'
            var esc = false
            while (i < src.length) {
                val c = src[i]
                val n = if (i + 1 < src.length) src[i + 1] else '\u0000'
                if (esc) { if (quote != '\u0000') out += c; esc = false; i++; continue }
                if (quote != '\u0000' && c == '\\') { out += c; esc = true; i++; continue }
                if (quote != '\u0000') { out += c; if (c == quote) quote = '\u0000'; i++; continue }
                if (depth > 0) {
                    if (c == '/' && n == '*') { depth++; i += 2; continue }
                    if (c == '*' && n == '/') { depth--; i += 2; continue }
                    i++
                    continue
                }
                if (c == '/' && n == '/') { while (i < src.length && src[i] != '\n') i++; continue }
                if (c == '/' && n == '*') { depth = 1; i += 2; continue }
                if (c == '"' || c == '\'') { quote = c; out += c; i++; continue }
                out += c
                i++
            }
            return out
        }
    }
}

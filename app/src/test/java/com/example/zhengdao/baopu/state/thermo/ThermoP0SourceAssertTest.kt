// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 913＋912 · 源码门禁：七件契约声明齐 / 环境七项无缺省 / 外层无物理数值字段 /
// Config 唯一起源与 ○ 标记 / 五条声明在文件头 / 新文件不重定义旧七机制。
package com.example.zhengdao.baopu.state.thermo

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermoP0SourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/thermo/"
    private val newFiles = listOf(
        "ThermoModelConfig.kt",
        "ThermoContracts.kt",
        "ThermoMechanismState.kt",
        "ThermoStateContracts.kt",
        "ThermoBoundary.kt",
        "ThermoLegacySwitch.kt",
        "ThermoP0.kt",
    )

    private fun text(file: String): String = SrcRoots.find(dir + file).readText()

    @Test
    fun `门禁_七件契约声明齐`() {
        val contracts = text("ThermoContracts.kt")
        val state = text("ThermoStateContracts.kt")
        val mechanism = text("ThermoMechanismState.kt")
        assertTrue(contracts.contains("internal sealed interface Presence"))
        assertTrue(contracts.contains("internal data class EnvironmentSnapshot("))
        assertTrue(contracts.contains("internal data class ExposureContext("))
        assertTrue(mechanism.contains("internal data class MechanismState("))
        assertTrue(mechanism.contains("internal value class Fixed100"))
        assertTrue(state.contains("internal data class ExposureResult("))
        assertTrue(state.contains("internal data class StateSnapshot("))
        assertTrue(text("ThermoModelConfig.kt").contains("internal object ThermoModelConfig"))
        assertTrue(text("ThermoLegacySwitch.kt").contains("internal object LegacySwitch"))
        assertTrue(text("ThermoBoundary.kt").contains("internal object BeatReference"))
        assertTrue(text("ThermoBoundary.kt").contains("internal object NumericalBan"))
        assertTrue(text("ThermoBoundary.kt").contains("internal object MagnitudeGuard"))
    }

    @Test
    fun `门禁_EnvironmentSnapshot七项必填无缺省赋值`() {
        val src = text("ThermoContracts.kt")
        val start = src.indexOf("internal data class EnvironmentSnapshot(")
        assertTrue(start >= 0)
        val end = src.indexOf(") {", start)
        assertTrue(end > start)
        val block = src.substring(start, end)
        listOf(
            "val thermal:", "val humidity:", "val wind:", "val radiation:",
            "val clothing:", "val activity:", "val exposureDuration:",
        ).forEach { field ->
            assertTrue("缺字段:$field", block.contains(field))
        }
        assertFalse("七项不得带缺省赋值", block.contains("="))
    }

    @Test
    fun `门禁_外层契约无物理数值字段与单位`() {
        val outer = listOf("ThermoContracts.kt", "ThermoStateContracts.kt")
            .joinToString("\n") { stripStrings(stripComments(text(it))) }
        listOf("Double", "Float", "BigDecimal", "Fixed100", "MechanismState", "ThermoState").forEach { banned ->
            assertFalse("外层不得出现内部类型/浮点:$banned", outer.contains(banned))
        }
        val unitTokens = listOf("℃", "°C", "焦耳", "瓦", "毫升", "ml", "秒", "分钟", "温度")
        unitTokens.forEach { unit ->
            assertFalse("外层源码不得写单位/时间词:$unit", outer.contains(unit))
        }
        val fieldNameBan = Regex(
            "(?i)\\b(?:tempC|celsius|kelvin|joule|watt|seconds?|minutes?|temperature|fixedPoint|rawMilli|filmMilli)\\b",
        )
        assertFalse("外层字段名不得带物理量名", fieldNameBan.containsMatchIn(outer))
    }

    @Test
    fun `门禁_Config集中常量并标工程参数_魔法数字不散落`() {
        val config = text("ThermoModelConfig.kt")
        assertTrue("Config 必须标 ○ 工程参数", config.contains("○ 工程参数"))
        listOf(
            "const val DELTA_TIME_TICKS = 1",
            "const val SUBSTEP_LIMIT = 6",
            "const val TAU_LOAD_TICKS = 1",
            "const val TAU_RECOVER_TICKS = 3",
            "const val GRADE_MAX = 3",
            "const val FIXED_MAX = 100",
            "const val MAX_MAGNITUDE_JUMP = 2",
            "const val LEGACY_ENABLED_DEFAULT = true",
            "const val NEW_CONTRACT_ENABLED_DEFAULT = false",
        ).forEach { decl -> assertTrue("Config 缺声明:$decl", config.contains(decl)) }

        val suspicious = Regex("(?<![A-Za-z0-9_])(?:0\\.1|60|30|200|300|500|1000|3000)(?![A-Za-z0-9_])")
        newFiles.filter { it != "ThermoModelConfig.kt" }.forEach { file ->
            val code = stripStrings(stripComments(text(file)))
            val hit = suspicious.find(code)
            assertTrue("$file 不得散落魔法数字:${hit?.value}", hit == null)
        }
    }

    @Test
    fun `门禁_新文件不重定义旧七机制`() {
        val all = newFiles.joinToString("\n") { stripStrings(stripComments(text(it))) }
        listOf(
            "object MechanismTable", "data class MechanismSpec", "object MechanismIds",
            "object ThermoSolver", "object ThermoEval", "object ThermoInit",
        ).forEach { symbol ->
            assertFalse("新契约不得重定义:$symbol", all.contains(symbol))
        }
    }

    @Test
    fun `门禁_五条声明在文件头且缺一即红`() {
        listOf("ThermoBoundary.kt", "Thermo.kt").forEach { file ->
            val header = text(file).substringBefore("package ")
            assertTrue("$file 文件头必须含五条声明", NoClaimBoundary.missing(header).isEmpty())
            NoClaimBoundary.STATEMENTS.forEach { statement ->
                val mutated = header.replace(statement, "")
                assertTrue("$file 文件头删一条应红:$statement", NoClaimBoundary.missing(mutated).contains(statement))
            }
        }
    }

    @Test
    fun `门禁_渲染出口不写单位与物理量`() {
        val source = text("ThermoP0.kt")
        val start = source.indexOf("internal object SnapshotRenderer")
        assertTrue(start >= 0)
        val renderer = stripStrings(stripComments(source.substring(start)))
        listOf("℃", "焦耳", "瓦", "毫升", "秒", "分钟", "温度", "Double", "Float").forEach { banned ->
            assertFalse("渲染出口不得出现:$banned", renderer.contains(banned))
        }
    }

    /** 剥行注释与可嵌套块注释（保留字符串，供后续 stripStrings）。 */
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

    /** 把字符串字面量内容替换为空，只留语法骨架。 */
    private fun stripStrings(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            if (src[i] == '"') {
                out.append("\"\"")
                i++
                while (i < src.length && src[i] != '"') {
                    if (src[i] == '\\' && i + 1 < src.length) i += 2 else i++
                }
                if (i < src.length) i++
            } else {
                out.append(src[i]); i++
            }
        }
        return out.toString()
    }
}

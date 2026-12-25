// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 914 · P1 内核源码门禁：内核接口齐 / 公式在 / 配置集中 / 默认只接 fixture /
// 无随机无时钟无 IO / 不改旧七机制；带负例自检证明门禁有牙。
package com.example.zhengdao.baopu.state.thermo

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermoEvolveSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/thermo/"
    private val newFiles = listOf(
        "ThermoEvolveModel.kt",
        "ThermoMechanism.kt",
        "ThermoEvolver.kt",
    )

    private fun code(file: String): String =
        stripStrings(stripComments(SrcRoots.find(dir + file).readText()))

    private fun kernelCode(): String = newFiles.joinToString("\n") { code(it) }

    @Test
    fun `门禁_内核六口齐_公式与等长子步在`() {
        val text = code("ThermoEvolver.kt")
        listOf(
            "fun advance(",
            "fun recover(",
            "fun trend(",
            "fun replay(",
            "fun boundary(",
            "fun snapshot(",
            "exp(",
            "1.0 - exp(",
            "splitSubsteps(",
            "alphaOf(",
        ).forEach { anchor -> assertTrue("缺内核锚点:$anchor", text.contains(anchor)) }
        assertTrue(code("ThermoEvolveModel.kt").contains("tauLoadTicks"))
        assertTrue(code("ThermoEvolveModel.kt").contains("tauRecoverTicks"))
    }

    @Test
    fun `门禁_默认只接fixture_不引用真实七机制`() {
        val text = kernelCode()
        listOf("MechanismTable", "MechanismIds", "ThermoSolver", "ThermoRules", "ThermoEval").forEach {
            assertFalse("内核不得引用真实机制:$it", text.contains(it))
        }
        assertTrue(code("ThermoEvolver.kt").contains("FixtureMechanisms.ALL"))
        val impl = Regex("class\\s+(\\w+)\\s*:[^{\\n]*ThermoMechanism")
        val names = impl.findAll(code("ThermoMechanism.kt")).map { it.groupValues[1] }.toList()
        assertTrue("必须有实现者", names.isNotEmpty())
        assertTrue("实现者必须全为 Fixture:$names", names.all { it.startsWith("Fixture") })
        val negative = "class RealHeat : ThermoMechanism"
        assertTrue(impl.findAll(negative).map { it.groupValues[1] }.any { !it.startsWith("Fixture") })
    }

    @Test
    fun `门禁_纯确定性_无随机无系统时钟无IO`() {
        val text = kernelCode()
        listOf("Random", "currentTimeMillis", "nanoTime", "java.io", "System.", "android.", "readText", "getenv").forEach {
            assertFalse("内核不得出现:$it", text.contains(it))
        }
        assertTrue(stripComments("val t = System.current" + "TimeMillis()").contains("System."))
    }

    @Test
    fun `门禁_参数集中在ThermoModelConfig并含P1常量`() {
        val config = code("ThermoModelConfig.kt")
        listOf(
            "EVOLVE_MODEL_VERSION",
            "EVOLVE_FIXED_SCALE",
            "EVOLVE_FIXED_MAX",
            "EVOLVE_TICK_SCALE",
            "EVOLVE_MAX_SUBSTEP_MILLI_TICKS",
            "EVOLVE_MAX_STEP_CHANGE_UNITS",
            "EVOLVE_TREND_STABLE_UNITS",
            "EVOLVE_BASELINE_UNITS",
        ).forEach { name -> assertTrue("Config 缺:$name", config.contains("const val $name")) }
        val model = code("ThermoEvolveModel.kt")
        listOf("TAU_LOAD_TICKS", "TAU_RECOVER_TICKS", "EVOLVE_MAX_SUBSTEP_MILLI_TICKS", "TREND_WINDOW_TICKS").forEach {
            assertTrue("默认值必须引用 Config:$it", model.contains(it))
        }
    }

    @Test
    fun `门禁_对外出口只沿SnapshotRenderer_无物理单位`() {
        val renderPart = code("ThermoEvolver.kt").substringAfter("fun render(")
        assertTrue(renderPart.contains("SnapshotRenderer.render"))
        listOf("℃", "焦耳", "毫升", "秒", "分钟", "Double").forEach {
            assertFalse("渲染出口不得出现:$it", renderPart.substringBefore("private fun mechanismLabel").contains(it))
        }
    }

    /** 剥行/块注释（可嵌套）；字符串保留，再由 stripStrings 去内容。 */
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
            else { if (src[i] != '\n') out.append(' '); else out.append('\n'); i++ }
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

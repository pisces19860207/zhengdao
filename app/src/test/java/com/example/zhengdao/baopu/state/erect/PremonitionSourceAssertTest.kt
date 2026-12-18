// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零二十二批 · 源码门禁（硬规七）：只读本单 5 个生产源码，钉住边界与计数锁。
// 闸文件 PremonitionGuard 不在此列：它的字典按定义含计量／医学字面量（与 805/810/868 同构），
// 它的正确性由 PremonitionReadingTest 的负例注入覆盖。
//
// 硬规七：本单全部顶层声明一律 internal ⇒ 公开面零变化（入口覆盖与 public 面注册表都不用动）。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class PremonitionSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/erect/"
    private val files = listOf(
        "PremonitionSource.kt", "PremonitionGrades.kt", "PremonitionReading.kt",
        "PremonitionSheet.kt", "PremonitionChecks.kt",
    ).map { dir + it }

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    private fun rawAll(): String = files.joinToString("\n") { source(it) }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private val ioTokens = listOf(
        "java.io", "InputStream", "OutputStream", "readText", "File(", "Files.",
        "Bitmap", "ImageDecoder", "Camera", "MediaStore", "ContentResolver", "openFile",
    )

    /** 零随机、零真实时钟读取（允许只读引用 730 的常量对象 ThermoClock）。 */
    private val clockRandomTokens = listOf(
        "Random", "currentTimeMillis", "nanoTime", "Math.random", "java.util.Date",
        "RealClock", "Clock.System", "java.time.",
    )

    private val measureTokens = listOf(
        "秒", "分钟", "小时", "毫秒", "倍" + "数",
        "c" + "m", "m" + "m", "厘" + "米", "毫" + "米", "inc" + "h",
        "%", "％", "百分比", "°",
    )

    private val wiringTokens = listOf(
        "RunEngine", "ZhengdaoApp", "ContextAssembler", "RiskMatrix", "insert(",
        "gatePass", "BaopuSql", "StateSummary", "GROUP_OF", "ENTRIES",
    )

    private val declHeads = setOf(
        "class", "data", "enum", "sealed", "abstract", "open", "object", "interface",
        "fun", "val", "var", "const", "typealias", "annotation", "inline", "value",
    )

    @Test
    fun D7_顶层声明一律internal_公开面零变化() {
        val leaked = publicTopLevels(code())
        assertTrue("硬规七：不许有顶层 public 声明：$leaked", leaked.isEmpty())
        val count = code().lines().count { it.startsWith("internal ") }
        assertTrue("应有一批 internal 顶层声明，实得 $count", count >= 18)
        // 负例：不带 internal 的顶层类必须被检出
        assertTrue(publicTopLevels("class Sneaky\ninternal object Fine").contains("class Sneaky"))
        assertTrue(publicTopLevels("internal object Fine").isEmpty())
    }

    @Test
    fun 零IO零随机零真实时钟零Android() {
        val body = code()
        ioTokens.forEach { assertFalse("禁 IO token：$it", body.contains(it)) }
        clockRandomTokens.forEach { assertFalse("禁随机/真实时钟 token：$it", body.contains(it)) }
        assertFalse(body.contains("import android"))
        assertTrue("呼吸档须只读引用 730 ThermoClock", body.contains("import com.example.zhengdao.baopu.state.thermo.ThermoClock"))
        assertFalse("不准绕道 real clock", body.contains("RealClock"))
    }

    @Test
    fun 零装配_只做纯读数() {
        val body = code()
        wiringTokens.forEach { assertFalse("禁装配 token：$it", body.contains(it)) }
        assertFalse("本包不反向 import simulate/worldmodel", body.contains("state.simulate") || body.contains("worldmodel"))
        assertTrue("负例自检：RunEngine 必须被检出", wiringTokens.any { "RunEngine".contains(it) })
    }

    @Test
    fun D5_禁计量种点值() {
        val body = code()
        measureTokens.forEach { unit ->
            assertFalse("禁计量 token：$unit", hasUnit(body, unit))
        }
        // 负例：注入「三秒」必须被检出
        assertTrue(hasUnit("等三" + "秒", "秒"))
        assertFalse("缩写作为词根不误伤（Symmetry）", hasUnit("Symmetry", "m" + "m"))
    }

    @Test
    fun P2_呼吸档引用730实现侧口径而不是726() {
        val raw = rawAll()
        val body = code()
        assertTrue(raw.contains("730"))
        assertTrue(raw.contains("ThermoClock"))
        assertTrue(body.contains("recoveryBeats"))
        assertTrue(body.contains("PREMONITION_BREATH_REF_730"))
        assertFalse("本单不得出现旧口径 726", raw.contains("726"))
        assertFalse("本单不得写沿用 726", raw.contains("沿用 726"))
    }

    @Test
    fun P4_渗液不依赖780黏稠枚举() {
        val body = code()
        assertFalse("不得把渗液并到 780 的枚举类型上", body.contains("ViscosityGrade"))
        assertFalse("不得 import 780 所在 fluid 包的枚举", body.contains("import com.example.zhengdao.baopu.state.fluid"))
        assertTrue(body.contains("enum class SeepTier"))
    }

    @Test
    fun P6_不重定义868四维() {
        val body = code()
        listOf("RiseRate", "HoldMode", "FallType", "MidState").forEach { name ->
            assertFalse("不得重定义 868 的 $name", body.contains("enum class $name"))
        }
        assertTrue(body.contains("DynamicsSheet.KEYS"))
        assertTrue(PremonitionSigns.KEYS.intersect(DynamicsSheet.KEYS.toSet()).isEmpty())
    }

    @Test
    fun 接线与对外边界在源码里可核() {
        val sim = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt").readText()
        val wm = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt").readText()
        assertTrue(sim.contains("fun semenPremonition(c: PremonitionCase): String = PremonitionChecks.sceneLine(c)"))
        assertTrue(wm.contains("fun semenPremonition(c: PremonitionCase): String = SimStep.semenPremonition(c)"))
        assertTrue(sim.contains("不进八阶段"))
        // 本包源码只依赖 wording 闸，不依赖 868/810/926/780 的具体类型
        val body = code()
        listOf("ErectReading", "ReflexKind", "ViscosityGrade", "DynamicsGrades").forEach {
            assertFalse("本包不直接反向依赖 $it", body.contains(it))
        }
    }

    // ── 工具（与 868 源码闸同口径）──────────────────────────────────

    private fun publicTopLevels(text: String): List<String> =
        text.lines()
            .filter { it.isNotEmpty() && !it[0].isWhitespace() }
            .filter { line -> head(line) in declHeads }
            .filterNot { it.startsWith("internal") || it.startsWith("private") }

    private fun head(line: String): String =
        line.substringBefore(' ').substringBefore('(').substringBefore('<')

    private fun hasUnit(text: String, unit: String): Boolean {
        var i = text.indexOf(unit, ignoreCase = true)
        while (i >= 0) {
            val after = i + unit.length
            val asciiLetter = after < text.length && (text[after] in 'a'..'z' || text[after] in 'A'..'Z')
            if (!asciiLetter) return true
            i = text.indexOf(unit, i + 1, ignoreCase = true)
        }
        return false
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
                else -> {
                    out.append(src[i]); i++
                }
            }
        }
        return out.toString()
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        out.append("  ")
        while (i < src.length && src[i] != '\n') {
            out.append(' ')
            i++
        }
        return i
    }

    private fun skipBlock(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        var depth = 1
        out.append("  ")
        while (i < src.length && depth > 0) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            if (two == "/*") {
                depth++; out.append("  "); i += 2
            } else if (two == "*/") {
                depth--; out.append("  "); i += 2
            } else {
                out.append(if (src[i] == '\n') '\n' else ' ')
                i++
            }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(src[i])
        i++
        while (i < src.length) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < src.length) {
                out.append(src[i + 1]); i += 2; continue
            }
            if (src[i] == '"') {
                i++; break
            }
            i++
        }
        return i
    }
}
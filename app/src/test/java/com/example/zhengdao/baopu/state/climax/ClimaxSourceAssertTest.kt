// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百八十四批 · 源码门禁（硬规七）：只读本单 5 个生产源码，钉住边界、引用与计数锁。
// 闸文件 ClimaxGuard 不在此列：它的字典按定义含被拦字面量，正确性由判据测试的负例注入覆盖。
//
// 硬规七：本单全部顶层声明一律 internal ⇒ 公开面零变化。
package com.example.zhengdao.baopu.state.climax

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class ClimaxSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/climax/"
    private val files = listOf(
        "ClimaxSource.kt", "ClimaxGrades.kt", "ClimaxReading.kt", "ClimaxChecks.kt",
    ).map { dir + it }
    private val allFiles = files + (dir + "ClimaxGuard.kt")

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    private fun allCode(): String = allFiles.joinToString("\n") { stripComments(source(it)) }

    private fun rawAll(): String = files.joinToString("\n") { source(it) }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private val ioTokens = listOf(
        "java.io", "InputStream", "OutputStream", "readText", "File(", "Files.",
        "Bitmap", "ImageDecoder", "Camera", "MediaStore", "ContentResolver", "openFile",
    )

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
        "gatePass", "BaopuSql", "StateSummary", "GROUP_OF",
    )

    private val declHeads = setOf(
        "class", "data", "enum", "sealed", "abstract", "open", "object", "interface",
        "fun", "val", "var", "const", "typealias", "annotation", "inline", "value",
    )

    @Test
    fun D7_顶层声明一律internal_公开面零变化() {
        val leaked = publicTopLevels(allCode())
        assertTrue("硬规七：不许有顶层 public 声明：$leaked", leaked.isEmpty())
        val count = allCode().lines().count { it.startsWith("internal ") }
        assertTrue("应有一批 internal 顶层声明，实得 $count", count >= 20)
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
    }

    @Test
    fun 零装配_只做纯读数() {
        val body = code()
        wiringTokens.forEach { assertFalse("禁装配 token：$it", body.contains(it)) }
        assertFalse("本包不反向 import simulate/worldmodel",
            body.contains("state.simulate") || body.contains("worldmodel"))
    }

    @Test
    fun D5_禁计量种点值() {
        val body = code()
        measureTokens.forEach { unit ->
            assertFalse("禁计量 token：$unit", hasUnit(body, unit))
        }
        assertTrue(hasUnit("等三" + "秒", "秒"))
        assertFalse("缩写作为词根不误伤（Symmetry）", hasUnit("Symmetry", "m" + "m"))
    }

    @Test
    fun 只引用不重定义_735两型三分类与734节律与658疲劳() {
        val body = code()
        // 735：直接 import，不重定义两型与三分类
        assertTrue(body.contains("import com.example.zhengdao.baopu.state.prostate.ExpulsionKind"))
        assertTrue(body.contains("import com.example.zhengdao.baopu.state.prostate.TriggerClass"))
        assertFalse(body.contains("enum class ExpulsionKind"))
        assertFalse(body.contains("enum class TriggerClass"))

        // 734：直接引用 SensitivityCurve／SensitivityGrade，不重定义节律曲线
        assertTrue(body.contains("import com.example.zhengdao.baopu.state.stimulus.SensitivityCurve"))
        assertTrue(body.contains("import com.example.zhengdao.baopu.state.stimulus.SensitivityGrade"))
        assertFalse(body.contains("enum class SensitivityGrade"))
        assertFalse(body.contains("object SensitivityCurve"))
        assertFalse("不改 734 的节律规则", body.contains("SATURATION_THRESHOLD"))

        // 658：直接用 Fatigue 枚举，不重造疲劳档
        assertTrue(body.contains("import com.example.zhengdao.baopu.state.physiology.Fatigue"))
        assertFalse(body.contains("enum class Fatigue"))

        // 810／926／1022 只登记引用，不复制其判定
        assertFalse(body.contains("enum class HardnessTier"))
        assertFalse(body.contains("enum class ReflexKind"))
        assertFalse(body.contains("object PremonitionChecks"))
    }

    @Test
    fun 未合件写absentpending_不自算() {
        val raw = rawAll()
        assertTrue(raw.contains("absent(pending:781)"))
        assertTrue(raw.contains("absent(pending:957)"))
        assertFalse("748 已合入，生产链路不得残留 pending:748", raw.contains("absent(pending:748)"))
        // 781 未合：本包不定义 pleasure 档位枚举，也不在依据链里伪造 781 条目
        val body = code()
        assertFalse(body.contains("enum class Pleasure"))
        assertFalse(body.contains("PleasureGrade"))
        assertFalse("781 未合不入依据链", body.contains("EvidenceSource.E781, \""))
        // 只有固定标注原句
        assertTrue(raw.contains("个体差异优先于规则"))
    }

    @Test
    fun 边界词在源码里可核_非医疗_不预测时间次数_不做行为指导() {
        val raw = rawAll()
        assertTrue(raw.contains("非医疗判断"))
        assertTrue(raw.contains("不预测时间与次数"))
        assertTrue(raw.contains("不做行为指导"))
        // 新包不碰伤情包
        assertFalse(code().contains("state.injury"))
    }

    @Test
    fun 接线与对外边界在源码里可核() {
        val sim = source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val wm = source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        assertTrue(sim.contains("fun climaxVerdict(c: ClimaxCase): String = ClimaxChecks.sceneLine(c)"))
        assertTrue(wm.contains("fun climaxVerdict(c: ClimaxCase): String = SimStep.climaxVerdict(c)"))
        assertTrue(sim.contains("不进八阶段"))
        assertTrue(wm.contains("state/simulate/SimStep.kt:climaxVerdict"))
    }

    @Test
    fun 三因子与依据闭集计数锁() {
        assertEquals(4, EjacVariance.COUNT)
        assertEquals(5, PreferenceFit.COUNT)
        assertEquals(3, ClimaxTriState.COUNT)
        assertEquals(4, EvidenceSource.COUNT)
        assertEquals(setOf("735", "734", "781", "658"), EvidenceSource.BATCHES)
        assertEquals(5, ClimaxContext.DIMENSIONS)
        assertEquals(
            listOf("likely", "possible", "unlikely"),
            ClimaxTriState.entries.map { it.id },
        )
    }

    // ── 工具（与 1022／868 源码闸同口径）──────────────────────────────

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
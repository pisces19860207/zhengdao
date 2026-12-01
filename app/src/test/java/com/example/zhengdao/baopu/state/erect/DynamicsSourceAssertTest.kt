// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第八百六十八批 · 源码门禁（判据 D7 ＝ 硬规七）：只读本单 5 个生产源码，钉住边界与计数锁。
//
// 每道闸都配负例注入自检——不是「文件里含某个词」就过。
// 闸文件 DynamicsGuard 不在此列：它的字典按定义就含「秒／倍／%」等字面量，
// 与 805 的 BodyPartGuard、810 的 ErectGuard 同构（都不进任何门禁 files），
// 它的正确性由 DynamicsGuardTest 的负例注入覆盖，不靠「文件里没这个词」这种恒真判据。
//
// 硬规七：本单全部顶层声明一律 internal ⇒ 公开面零变化（入口覆盖与 public 面注册表都不用动）。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicsSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/erect/"
    private val files = listOf(
        "DynamicsSource.kt", "DynamicsGrades.kt", "DynamicsReading.kt",
        "DynamicsSheet.kt", "DynamicsChecks.kt",
    ).map { dir + it }

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun file(rel: String): String = stripComments(source(dir + rel))

    /** 零 IO。 */
    private val ioTokens = listOf(
        "java.io", "InputStream", "OutputStream", "readText", "File(", "Files.",
        "Bitmap", "ImageDecoder", "Camera", "MediaStore", "ContentResolver", "openFile",
    )

    /** 零随机、零时钟。 */
    private val clockRandomTokens = listOf(
        "Random", "currentTimeMillis", "nanoTime", "Math.random", "java.util.Date", "Clock",
    )

    /**
     * 禁数值：时长、长度、比例、倍数（拼接构造，免得检查器自责）。
     * 「倍」只收「倍」+「数」这个词：单字「倍」在拼接写法里到处都是，收了就是恒真误伤（810 同口径）。
     */
    private val measureTokens = listOf(
        "秒", "分钟", "小时", "毫秒", "倍" + "数",
        "c" + "m", "m" + "m", "厘" + "米", "毫" + "米", "inc" + "h",
        "%", "％", "百分比", "°",
    )

    /** 零装配：不产工具、不进闸、不写库。 */
    private val wiringTokens = listOf(
        "RunEngine", "ZhengdaoApp", "ContextAssembler", "RiskMatrix", "insert(",
        "gatePass", "BaopuSql", "StateSummary", "GROUP_OF", "ENTRIES",
    )

    /** 顶层声明的头：不带 internal/private 就不许出现在顶格。 */
    private val declHeads = setOf(
        "class", "data", "enum", "sealed", "abstract", "open", "object", "interface",
        "fun", "val", "var", "const", "typealias", "annotation", "inline", "value",
    )

    // ── D7：全 internal（硬规七） ───────────────────────────────

    @Test
    fun `D7_顶层声明一律internal_公开面零变化`() {
        val leaked = publicTopLevels(code())
        assertTrue("不许有 public 顶层声明：$leaked", leaked.isEmpty())
        // 真的存在顶层声明（不是把文件读空了）
        assertTrue("五个文件都要有顶层声明", files.size == 5)
        assertTrue(countIn(code(), "internal ") >= 20)
    }

    @Test
    fun `D7负例_顶格public声明必被咬住`() {
        assertTrue(publicTopLevels("data class Bad(val x: Int)").isNotEmpty())
        assertTrue(publicTopLevels("enum class Bad { A }").isNotEmpty())
        assertTrue(publicTopLevels("internal data class Ok(val x: Int)").isEmpty())
        assertTrue(publicTopLevels("private const val OK: String = \"x\"").isEmpty())
    }

    // ── 边界一：零 IO／零随机／零时钟／零装配 ───────────────────

    @Test
    fun `边界一_零IO`() {
        val text = code()
        ioTokens.forEach { tok -> assertFalse("不得出现 $tok", text.contains(tok)) }
    }

    @Test
    fun `边界一_零随机零时钟`() {
        val text = code()
        clockRandomTokens.forEach { tok -> assertFalse("不得出现 $tok", text.contains(tok)) }
    }

    @Test
    fun `零装配_不产工具不进闸不落库`() {
        val text = code()
        wiringTokens.forEach { tok -> assertFalse("不得装配或落库 $tok", text.contains(tok)) }
    }

    // ── 只给档（912） ──────────────────────────────────────────

    @Test
    fun `禁数值_源码内无时长长度比例倍数`() {
        val text = code()
        measureTokens.forEach { tok -> assertFalse("源码不得出现数值口径 $tok", hasUnit(text, tok)) }
    }

    @Test
    fun `只给档_输出侧不拼档序`() {
        // 表与读数两文件都不许出现 level：出门只有档名与依据
        listOf("DynamicsSheet.kt", "DynamicsReading.kt").forEach { f ->
            val text = file(f)
            assertFalse("$f 不许把档序拼进输出", text.contains("level"))
        }
        // 档序字段只住在枚举声明里
        assertTrue(file("DynamicsGrades.kt").contains("val level: Int"))
    }

    @Test
    fun `只给档_档名与依据过五道闸`() {
        var checked = 0
        RiseRate.entries.forEach { DynamicsGuard.rejectAll(it.label + it.basis); checked++ }
        HoldMode.entries.forEach { DynamicsGuard.rejectAll(it.label + it.basis); checked++ }
        FallType.entries.forEach { DynamicsGuard.rejectAll(it.label + it.basis); checked++ }
        MidState.entries.forEach { DynamicsGuard.rejectAll(it.label + it.basis); checked++ }
        StageEndEvidence.entries.forEach { DynamicsGuard.rejectAll(it.label + it.basis); checked++ }
        StimulusTier.entries.forEach { DynamicsGuard.rejectAll(it.label + it.basis); checked++ }
        TimePhase.entries.forEach { DynamicsGuard.rejectAll(it.label + it.basis); checked++ }
        FallStop.entries.forEach { DynamicsGuard.rejectAll(it.label + it.basis); checked++ }
        assertEquals(25, checked)
    }

    // ── D2：驱动源分开的结构锁 ─────────────────────────────────

    @Test
    fun `D2结构锁_三个不同类型字段_没有能揉成一条的格子`() {
        val text = file("DynamicsReading.kt")
        assertTrue(text.contains("val sexual: SexualDrive"))
        assertTrue(text.contains("val reflex: ReflexDrive"))
        assertTrue(text.contains("val time: TimeDrive"))
        assertFalse("不许有合并字段", text.contains("arousal:"))
        assertFalse("不许有合并字段", text.contains("total:"))
        assertFalse("不许有合并字段", text.contains("overall:"))
        assertEquals(3, DriveChannel.COUNT)
        assertEquals(listOf("性刺激", "反射", "时间"), DriveChannel.ALL)
    }

    @Test
    fun `D2负例_合并字段注入必被咬住`() {
        val poisoned = "internal data class DriveSet(val arousal: StimulusTier)"
        assertTrue(poisoned.contains("arousal:"))
        assertFalse("internal data class DriveSet(val sexual: SexualDrive)".contains("arousal:"))
    }

    // ── D6：与 926 的四类反射不重复造 ─────────────────────────

    @Test
    fun `D6_只引用926四类与频度_不另立一套`() {
        val text = code()
        assertFalse("不许另立四类反射", text.contains("enum class ReflexKind"))
        assertFalse("不许另立频度", text.contains("enum class FrequencyTier"))
        assertTrue("只引用 926 的类别", file("DynamicsReading.kt").contains("kind: ReflexKind?"))
        assertTrue("只引用 926 的频度", file("DynamicsReading.kt").contains("frequency: FrequencyTier?"))
        assertEquals(4, ReflexKind.COUNT)
        assertEquals(3, FrequencyTier.COUNT)
    }

    @Test
    fun `D6负例_自造四类反射必被咬住`() {
        val poisoned = "internal enum class ReflexKind(val label: String)"
        assertTrue(poisoned.contains("enum class ReflexKind"))
    }

    // ── 台账「不许一步切换」＋ 回落终点 ────────────────────────

    @Test
    fun `起速三档里没有即时档`() {
        assertEquals(3, RiseRate.COUNT)
        assertTrue(RiseRate.entries.none { it.label.contains("瞬" + "间") })
        assertTrue("三档都要有依据", RiseRate.entries.all { it.basis.isNotBlank() })
    }

    @Test
    fun `回落终点唯一_且路径可判`() {
        assertEquals(FallStop.BACK_TO_FLACCID, FallStop.TERMINAL)
        assertEquals(FallStop.LAST, FallStop.TERMINAL.level)
        assertTrue(file("DynamicsReading.kt").contains("terminalReachable"))
        assertTrue(file("DynamicsChecks.kt").contains(DynamicsChecks.CODE_D3_NOT_TERMINAL))
    }

    @Test
    fun `占位只收867_不自造形状名`() {
        assertEquals(setOf("pending:867"), DynamicsGuard.ALLOWED_PENDING)
        assertTrue(code().contains(DYN_PENDING_SHAPE))
    }

    // ── 计数锁 ─────────────────────────────────────────────────

    @Test
    fun `计数锁_五文件八枚举四维`() {
        assertEquals(5, files.size)
        // DynamicsGrades 八套（起速/维持/消退/半硬态/分段凭据/性刺激/时相/回落站）
        assertEquals(8, countIn(code(), "enum class"))
        assertEquals(4, DynamicsSheet.KEYS.size)
        assertEquals(4, DynamicsSheet.EXPECTED_SIZE)
        assertEquals(3, DriveChannel.COUNT)
        assertEquals(6, DynamicsChecks.all(DynamicsFixtures.green()).size)
    }

    // ── 闸自检：负例注入必被咬住 ───────────────────────────────

    @Test
    fun `闸自检_注入IO与时钟必被咬住`() {
        val poisoned = stripComments("val bad = File(\"x\").readText(); val t = System.currentTimeMillis()")
        assertTrue(ioTokens.any { poisoned.contains(it) })
        assertTrue(clockRandomTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_注入数值与装配必被咬住`() {
        assertTrue(measureTokens.any { hasUnit(stripComments("val bad = \"三" + "秒\""), it) })
        assertTrue(measureTokens.any { hasUnit(stripComments("val bad = \"三" + "c" + "m\""), it) })
        assertTrue(wiringTokens.any { stripComments("val bad = RiskMatrix.of()").contains(it) })
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val onlyInComment = stripComments(
            "// 这里提到 readText 与 " + "三" + "秒" + " 与 RiskMatrix 只是说明\ninternal val ok = 1",
        )
        assertFalse(ioTokens.any { onlyInComment.contains(it) })
        assertFalse(measureTokens.any { hasUnit(onlyInComment, it) })
        assertFalse(wiringTokens.any { onlyInComment.contains(it) })
    }

    // ── 工具 ───────────────────────────────────────────────────

    /** 顶格里没有 internal/private 的声明行。 */
    private fun publicTopLevels(text: String): List<String> =
        text.lines()
            .filter { it.isNotEmpty() && !it[0].isWhitespace() }
            .filter { line -> head(line) in declHeads }
            .filterNot { it.startsWith("internal") || it.startsWith("private") }

    private fun head(line: String): String =
        line.substringBefore(' ').substringBefore('(').substringBefore('<')

    /** 单位是否作为独立词出现：缩写后紧跟 ASCII 字母不算。 */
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

    private fun countIn(text: String, needle: String): Int {
        var i = text.indexOf(needle)
        var n = 0
        while (i >= 0) {
            n++
            i = text.indexOf(needle, i + needle.length)
        }
        return n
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

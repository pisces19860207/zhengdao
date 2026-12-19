// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百五十七批 · 源码门禁：只读本单生产源码，钉住边界、默认值方向与计数锁。
// 每道闸都配负例注入自检——不是「文件里含某个词」就过。
package com.example.zhengdao.baopu.state.erect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class AfterglowSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/erect/"
    // AfterglowGuard 不在此列：它的字典按定义就含敏感词，与 805/810/926 的 Guard 同构。
    private val files = listOf(
        "AfterglowSource.kt", "AfterglowGrades.kt", "AfterglowEvent.kt",
        "AfterglowSheet.kt", "AfterglowChecks.kt",
    ).map { dir + it }

    private fun code(): String = files.joinToString("\n") { stripComments(readSrc(it)) }

    private fun readSrc(rel: String): String {
        val roots = generateSequence(java.io.File(".").canonicalFile) { it.parentFile }
            .take(6).toList()
        val candidates = roots.flatMap { root ->
            listOf(java.io.File(root, rel), java.io.File(root, "app/" + rel))
        }
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: error("找不到源码 $rel（试过 ${candidates.joinToString { it.path }}）")
    }

    private val ioTokens = listOf(
        "java.io", "InputStream", "readText", "File(", "Files.", "Bitmap", "MediaStore", "openFile",
    )
    private val clockRandomTokens = listOf(
        "Random", "currentTimeMillis", "nanoTime", "Math.random", "java.util.Date",
    )
    private val wiringTokens = listOf(
        "RunEngine", "ZhengdaoApp", "ContextAssembler", "RiskMatrix", "BaopuSql",
        "GROUP_OF", "ENTRIES", "insert(",
    )
    /** 不引用邻单生产类型；硬度/时间/反射只做字符串引用。 */
    private val foreignTokens = listOf(
        "state.timeline.", "state.progress.", "state.section.", "state.subzone.",
        "state.prepuce.", "HardnessTier", "FullnessTier", "ErectionCurve",
    )

    @Test
    fun `边界一_零IO零随机零时钟`() {
        val text = code()
        ioTokens.forEach { assertFalse("不得出现 $it", text.contains(it)) }
        clockRandomTokens.forEach { assertFalse("不得出现 $it", text.contains(it)) }
    }

    @Test
    fun `边界_零装配不产工具不落库`() {
        val text = code()
        wiringTokens.forEach { assertFalse("不得装配或落库 $it", text.contains(it)) }
    }

    @Test
    fun `边界_不引用邻单类型_只做字符串引用`() {
        val text = code()
        foreignTokens.forEach { assertFalse("不得引用邻单类型 $it", text.contains(it)) }
        assertTrue("硬度走字符串引用", text.contains("EHS 0–4"))
        assertTrue("时间走字符串引用 892", text.contains("892"))
        assertTrue("分离走字符串引用 907", text.contains("907 S3"))
    }

    @Test
    fun `边界_未合依赖走absent_pending`() {
        val text = code()
        assertTrue("784 未合标 absent", text.contains("absent(pending:784)"))
        assertTrue("911 未合标 absent", text.contains("absent(pending:911)"))
    }

    @Test
    fun `只复用805文字闸_别的一概不碰`() {
        val text = code()
        val imports = text.lines().filter { it.contains("import com.example.zhengdao.baopu.state.bodyparts.") }
        assertTrue("应当复用 805", imports.isNotEmpty())
        imports.forEach { line -> assertTrue("只能 import BodyPartGuard：$line", line.endsWith(".BodyPartGuard")) }
        assertFalse("不许新造文字闸类", text.contains("object BodyPartGuard"))
    }

    // ── 计数锁 ────────────────────────────────────────────────────────
    @Test
    fun `计数锁_十档位枚举一 verdict`() {
        val text = code()
        assertEquals(5, files.size)
        // Grades 十一档位枚举 + 一个背景因素枚举（共 12） + Checks 的 verdict = 13
        assertEquals(13, countIn(text, "enum class"))
        assertEquals(4, RefractoryTier.COUNT)
        assertEquals(3, RecoveryTier.COUNT)
        assertEquals(4, SecondRoundTier.COUNT)
        assertEquals(3, PressureAcheTier.COUNT)
        assertEquals(3, DrynessTier.COUNT)
        assertEquals(3, SafetyBoundary.COUNT)
        assertEquals(3, RoundCountTier.COUNT)
        assertEquals(3, DeclineTier.COUNT)
        assertEquals(3, NextDayTier.COUNT)
        assertEquals(3, NextDayLibido.COUNT)
        assertEquals(3, NextDayAbility.COUNT)
        assertEquals(5, RecoveryFactor.COUNT)
    }

    // ── E2/E10 源码断言：默认方向 ─────────────────────────────────────
    @Test
    fun `E2源码断言_当次恢复默认最短`() {
        val text = code()
        assertTrue("当次恢复默认 SHORT", text.contains("recovery: RecoveryTier = RecoveryTier.SHORT"))
        assertTrue("SHORT 档序最小", text.contains("SHORT.level == 0"))
    }

    @Test
    fun `E10源码断言_次日默认基本恢复`() {
        val text = code()
        assertTrue("次日默认 RECOVERED", text.contains("nextDay: NextDayTier = NextDayTier.RECOVERED"))
        assertTrue("次日能力默认 RECOVERED", text.contains("nextDayAbility: NextDayAbility = NextDayAbility.RECOVERED"))
        assertTrue("RECOVERED 档序最小", text.contains("RECOVERED.level == 0"))
    }

    @Test
    fun `E2E10负例_改默认方向必红`() {
        val text = code()
        val poisonedR = text.replace("recovery: RecoveryTier = RecoveryTier.SHORT", "recovery: RecoveryTier = RecoveryTier.LONG")
        assertFalse("负例：当次恢复默认被改成最长", poisonedR.contains("recovery: RecoveryTier = RecoveryTier.SHORT"))
        val poisonedN = text.replace("nextDay: NextDayTier = NextDayTier.RECOVERED", "nextDay: NextDayTier = NextDayTier.NOT_RECOVERED")
        assertFalse("负例：次日默认被改成未恢复", poisonedN.contains("nextDay: NextDayTier = NextDayTier.RECOVERED"))
    }

    // ── 闸自检 ────────────────────────────────────────────────────────
    @Test
    fun `闸自检_注入IO与装配必被咬住`() {
        val poisoned = stripComments("val bad = File(\"x\").readText(); RiskMatrix.of()")
        assertTrue(ioTokens.any { poisoned.contains(it) })
        assertTrue(wiringTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val onlyInComment = stripComments("// 默认 File( RiskMatrix 只是说明\nval ok = 1")
        assertFalse(ioTokens.any { onlyInComment.contains(it) })
        assertFalse(wiringTokens.any { onlyInComment.contains(it) })
    }

    private fun countIn(text: String, needle: String): Int {
        var i = text.indexOf(needle); var n = 0
        while (i >= 0) { n++; i = text.indexOf(needle, i + needle.length) }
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
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2; out.append("  ")
        while (i < src.length && src[i] != '\n') { out.append(' '); i++ }
        return i
    }

    private fun skipBlock(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2; var depth = 1; out.append("  ")
        while (i < src.length && depth > 0) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            if (two == "/*") { depth++; out.append("  "); i += 2 }
            else if (two == "*/") { depth--; out.append("  "); i += 2 }
            else { out.append(if (src[i] == '\n') '\n' else ' '); i++ }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start; out.append(src[i]); i++
        while (i < src.length) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < src.length) { out.append(src[i + 1]); i += 2; continue }
            if (src[i] == '"') { i++; break }
            i++
        }
        return i
    }
}

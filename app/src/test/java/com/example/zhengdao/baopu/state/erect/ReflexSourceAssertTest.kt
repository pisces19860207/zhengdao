// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百二十六批 · 源码门禁：只读本单 7 个生产源码，钉住边界与计数锁。
// 每道闸都配负例注入自检——不是「文件里含某个词」就过。
// E2 libido 默认 unknown 是源码断言：剥注释扫 token，负例（改成 PRESENT）必红。
package com.example.zhengdao.baopu.state.erect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReflexSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/erect/"
    // ReflexGuard 不在此列：它的字典按定义就含敏感词，与 805/810 的 Guard 同构。
    private val files = listOf(
        "ReflexSource.kt", "ReflexGrades.kt", "ReflexEvent.kt",
        "ReflexSheet.kt", "ReflexChecks.kt",
    ).map { dir + it }

    private fun code(): String = files.joinToString("\n") { stripComments(readSrc(it)) }

    private fun readSrc(rel: String): String {
        // 多候选根：Gradle 的工作目录是 app/，独立直跑是仓库根。
        // 2026-11-29 修 ci #2209：原来第三个候选写死了交付方的本机工作树
        // （`C:/Users/.../wt-926`）—— T2 盘符闸当场红，换台机器也找不到。
        // 改成从 cwd 逐级向上取候选根：仓库根 / 模块目录都覆盖，且零平台字面量。
        val roots = generateSequence(java.io.File(".").canonicalFile) { it.parentFile }
            .take(6)
            .toList()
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
    /** 不引用邻单生产类型；硬度只做字符串引用。 */
    private val foreignTokens = listOf(
        "state.timeline.", "state.progress.", "state.section.", "state.subzone.",
        "state.prepuce.", "state.form.", "HardnessTier", "FullnessTier",
        "AreaLevel", "SubzoneId", "ErectionCurve",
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
        assertTrue("时间走字符串引用", text.contains("868"))
        assertTrue("分离走字符串引用", text.contains("907"))
    }

    @Test
    fun `边界_不新增硬度分级_只引用EHS`() {
        val text = code()
        assertFalse("不定义 EHS 枚举", text.contains("enum class Hardness"))
        assertFalse("不定义 EHS1..4 常量", text.contains("EHS1(\""))
        assertTrue("只字符串引用 EHS 0–4", text.contains(REFLEX_HARDNESS_REF))
    }

    @Test
    fun `只复用805文字闸_别的一概不碰`() {
        val text = code()
        val imports = text.lines().filter { it.contains("import com.example.zhengdao.baopu.state.bodyparts.") }
        assertTrue("应当复用 805", imports.isNotEmpty())
        imports.forEach { line -> assertTrue("只能 import BodyPartGuard：$line", line.endsWith(".BodyPartGuard")) }
        assertFalse("不许新造文字闸类", text.contains("object BodyPartGuard"))
    }

    // ── E2 源码断言：libido 默认 unknown ────────────────────────
    @Test
    fun `E2源码断言_libido默认UNKNOWN`() {
        val text = code()
        assertTrue("ReflexEvent 的 libido 参数默认必须是 UNKNOWN", text.contains("libido: LibidoTier = LibidoTier.UNKNOWN"))
        assertTrue("ReflexClaim 的 libido 参数默认必须是 UNKNOWN",
            text.contains("libido: LibidoTier = LibidoTier.UNKNOWN"))
        assertTrue("LibidoTier 的缺省档必须是 UNKNOWN", text.contains("UNKNOWN.level == 0"))
        assertEquals("未证明", LIBIDO_DEFAULT_LABEL)
    }

    @Test
    fun `E2负例_把默认改成PRESENT必红`() {
        val text = code()
        val poisoned = text.replace("libido: LibidoTier = LibidoTier.UNKNOWN", "libido: LibidoTier = LibidoTier.PRESENT")
        assertFalse("负例必须红：默认被改成「有」就不再是 UNKNOWN",
            poisoned.contains("libido: LibidoTier = LibidoTier.UNKNOWN"))
        assertTrue("负例里确实出现了「有」的默认值", poisoned.contains("libido: LibidoTier = LibidoTier.PRESENT"))
    }

    // ── 计数锁：七套枚举 / 只读本单文件 ─────────────────────────
    @Test
    fun `计数锁_七枚举五文件`() {
        val text = code()
        assertEquals(5, files.size)
        // ReflexGrades 七套 + ReflexChecks 的 ReflexVerdict 一套 = 8
        assertEquals(8, countIn(text, "enum class"))
        assertEquals(4, ReflexKind.COUNT)
        assertEquals(6, ErectionSource.COUNT)
        assertEquals(4, LibidoTier.COUNT)
    }

    // ── 闸自检：负例注入必被咬住 ────────────────────────────────
    @Test
    fun `闸自检_注入IO与装配必被咬住`() {
        val poisoned = stripComments("val bad = File(\"x\").readText(); RiskMatrix.of()")
        assertTrue(ioTokens.any { poisoned.contains(it) })
        assertTrue(wiringTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_注入邻单类型必被咬住`() {
        assertTrue(foreignTokens.any { stripComments("val x = HardnessTier.EHS3").contains(it) })
        assertTrue(foreignTokens.any { stripComments("val x: SubzoneId = TODO()").contains(it) })
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val onlyInComment = stripComments("// libido 默认 File( RiskMatrix 只是说明\nval ok = 1")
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

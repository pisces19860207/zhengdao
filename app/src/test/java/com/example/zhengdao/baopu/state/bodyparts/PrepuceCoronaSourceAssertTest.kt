// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零八批 · 源码门禁：只读本单 5 个生产源码。
// · 硬规七：顶层声明一律 internal，公开面零变化；
// · S6：不重立 804／831／806／805 的档，只引用；
// · 不许自造第二张包皮表：源码里不许出现 804 六档中「本单没沿用」的那三个档名；
// · 零 IO／零时钟／零落库；
// · 出口唯一：行头只声明一次。
// 每道闸都配负例注入自检——不是「文件里含某个词就过」，也不是「文件里没某个词就过」。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrepuceCoronaSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/bodyparts/"
    private val files = listOf(
        "PrepuceCoronaGrades.kt", "PrepuceCoronaCatalog.kt", "PrepuceCoronaGuard.kt",
        "PrepuceCoronaJudge.kt", "PrepuceCoronaSheet.kt",
    ).map { dir + it }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    /** S6：上位类型一个都不许在这里重立。 */
    private val redefTokens = listOf(
        "enum class AreaLevel", "enum class RetractState", "enum class PrepuceTissue",
        "enum class PrepuceLength", "enum class ColorShift", "enum class Verdict",
        "object BodyPartGuard", "class CoverageMask",
    )

    /**
     * 「不自造第二张包皮表」的机器落点：804 六档里有三个档名本单的四档视图**没有沿用**
     * （几乎全部／仅冠／完全露出）。它们只许作为 [AreaLevel] 的英文常量被引用，
     * 不许以中文字面量出现在本包源码里。
     */
    private val sixTierOnlyLabels = listOf("几乎全部", "仅冠", "完全露出")

    /** 零 IO／零时钟／零落库。 */
    private val sideEffectTokens = listOf(
        "java.io", "readText", "InputStream", "currentTimeMillis", "Random",
        "BaopuSql", "gatePass", "RunEngine", "ContextAssembler",
    )

    @Test
    fun `硬规七_顶层声明一律internal`() {
        val offenders = files.flatMap { rel ->
            topLevelNonInternal(stripComments(source(rel))).map { rel.substringAfterLast('/') + " → " + it.trim() }
        }
        assertTrue("顶层公开声明必须为零，实得 $offenders", offenders.isEmpty())
    }

    @Test
    fun `S6_不重立上位类型_只引用`() {
        val text = code()
        redefTokens.forEach { tok -> assertFalse("不许重立上位类型：$tok", text.contains(tok)) }
        assertTrue("必须真的引用 804／831 的六档类型", text.contains("AreaLevel"))
        assertTrue("必须真的引用 806 的长度档", text.contains("PrepuceLength"))
        assertTrue("必须真的引用 804 的回缩档", text.contains("RetractState"))
    }

    @Test
    fun `S6b_源码里不许出现六档里没沿用的那三个档名`() {
        val text = code()
        sixTierOnlyLabels.forEach { label ->
            assertFalse("本单的四档视图没有这一档，出现即自造第二张表：$label", text.contains(label))
        }
    }

    @Test
    fun `零IO零时钟零落库`() {
        val text = code()
        sideEffectTokens.forEach { tok -> assertFalse("本包不许有副作用：$tok", text.contains(tok)) }
    }

    /** 计数锁：五个文件、十四个枚举、三个数据类、四个对象。加一个不改这里就红。 */
    @Test
    fun `计数锁_五文件十四枚举三数据类四对象`() {
        val text = code()
        assertEquals(5, files.size)
        assertEquals(14, countIn(text, "internal enum class "))
        assertEquals(3, countIn(text, "internal data class "))
        assertEquals(4, countIn(text, "internal object "))
        assertEquals(21, PrepuceCoronaCatalog.tierTotal())
        assertEquals(9, PrepuceCoronaCatalog.coronaTierTotal())
    }

    /** 出口唯一：行头只声明一次，也只拼一次。 */
    @Test
    fun `出口唯一_行头只声明一次`() {
        val text = code()
        assertEquals(1, countIn(text, "\"[包皮冠沟]\""))
        assertEquals("两个出口：读数一行、结论一行", 2, countIn(text, "fun line(): String"))
        assertEquals(1, countIn(text, "LINE_HEAD + \" 包皮：\""))
    }

    // ── 闸有牙：负例注入自检 ────────────────────────────────────────────

    @Test
    fun `闸自检_注入公开顶层声明必被咬住`() {
        val poisoned = stripComments("object Sneaky {\n}\n")
        assertEquals("公开顶层 object 必须被点名", 1, topLevelNonInternal(poisoned).size)
        val fine = stripComments("internal object Kept {\n}\n")
        assertEquals("internal 的放行", 0, topLevelNonInternal(fine).size)
        val member = stripComments("internal object Kept {\n    fun f() = 1\n}\n")
        assertEquals("成员级不进本闸", 0, topLevelNonInternal(member).size)
    }

    @Test
    fun `闸自检_注入重定义必被咬住`() {
        val poisoned = stripComments("enum class AreaLevel(val label: String)")
        assertTrue("重定义必须被咬住", redefTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_注入六档档名必被咬住`() {
        val poisoned = stripComments("val leak = \"仅冠\"")
        assertTrue("六档档名必须被咬住", sixTierOnlyLabels.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val onlyInComment = stripComments(
            "// 注释里提到仅冠、几乎全部与 AreaLevel，都不算\nval ok = 1",
        )
        sixTierOnlyLabels.forEach { label ->
            assertFalse("注释里的 $label 不算数", onlyInComment.contains(label))
        }
        redefTokens.forEach { tok -> assertFalse("注释里的 $tok 不算数", onlyInComment.contains(tok)) }
    }

    @Test
    fun `闸自检_字符串里的六档档名照咬`() {
        val poisoned = stripComments("val bad = \"完全露出\"")
        assertTrue("字符串里的档名也要咬", sixTierOnlyLabels.any { poisoned.contains(it) })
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

    /** 顶层（列 0 起）且不带 internal 的声明。 */
    private fun topLevelNonInternal(text: String): List<String> {
        val prefixes = listOf(
            "const val ", "enum class ", "data class ", "sealed interface ", "object ", "class ",
            "fun ", "val ", "var ", "interface ",
        )
        return text.lines().filter { line ->
            if (line.isEmpty() || line[0] == ' ' || line[0] == '\t') return@filter false
            prefixes.any { line.startsWith(it) }
        }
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
            out.append(' '); i++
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
                out.append(if (src[i] == '\n') '\n' else ' '); i++
            }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(src[i]); i++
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

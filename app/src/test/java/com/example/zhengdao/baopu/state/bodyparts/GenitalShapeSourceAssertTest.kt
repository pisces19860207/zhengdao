// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百六十七批 · 源码门禁：只读本单 5 个生产源码。
// · S5 只到 L2：生产源里不出现三级几何词（曲面／网格那一族）；
// · S6 不改 920／848／866：不重定义它们的类型，也不构造它们的记录；
// · 硬规七：顶层声明一律 internal，公开面零变化；
// · 零 IO／零时钟／零落库。
// 每道闸都配负例注入自检——不是「文件里含某个词就过」，也不是「文件里没某个词就过」。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenitalShapeSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/bodyparts/"
    private val files = listOf(
        "GenitalShapeGrades.kt", "GenitalShapeCatalog.kt", "GenitalShapeGuard.kt",
        "GenitalShapeJudge.kt", "GenitalShapeSheet.kt",
    ).map { dir + it }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    /** S5 的文字侧：三级几何词（拼接写，免得本文件扫到自己）。 */
    private val surfaceTokens = listOf(
        "曲" + "面", "网" + "格", "多" + "边" + "形", "布" + "线", "拓" + "扑",
        "me" + "sh", "sur" + "face", "U" + "V",
    )

    /** S6：920／848／866 的类型一个都不许在这里重立，也不许被构造。 */
    private val redefTokens = listOf(
        "enum class LengthTier", "enum class Girth", "enum class GlansTier",
        "enum class PubertyTier", "enum class SkinAmount", "data class SizeProfile",
        "object TorsoCatalog", "object TorsoShape", "object TopoCatalog",
    )

    /** 零 IO／零时钟／零落库。 */
    private val sideEffectTokens = listOf(
        "java.io", "readText", "InputStream", "currentTimeMillis", "Random",
        "BaopuSql", "gatePass", "RunEngine", "ContextAssembler",
    )

    @Test
    fun `S5_生产源里没有三级几何词`() {
        // 唯一豁免：三级几何那一档的**档名**本身（就是被禁的那一档，留着是为了让越级读数
        // 连提示行都出不去——出线即抛）。别的任何地方出现都算越级。
        val text = code().lines().filter { !it.contains("L3_SURFACE(") }.joinToString("\n")
        surfaceTokens.forEach { tok -> assertFalse("本层只到复合代理：$tok", text.contains(tok)) }
    }

    @Test
    fun `S6_不重定义920与848与866的类型`() {
        val text = code()
        redefTokens.forEach { tok -> assertFalse("不许重立上位类型：$tok", text.contains(tok)) }
    }

    @Test
    fun `硬规七_顶层声明一律internal`() {
        val offenders = files.flatMap { rel ->
            topLevelNonInternal(stripComments(source(rel))).map { rel.substringAfterLast('/') + " → " + it.trim() }
        }
        assertTrue("顶层公开声明必须为零，实得 $offenders", offenders.isEmpty())
    }

    @Test
    fun `零IO零时钟零落库`() {
        val text = code()
        sideEffectTokens.forEach { tok -> assertFalse("本包不许有副作用：$tok", text.contains(tok)) }
    }

    /** 计数锁：五个文件、六个枚举、四个数据类、三个对象。加一个不改这里就红。 */
    @Test
    fun `计数锁_五文件六枚举四数据类三对象`() {
        val text = code()
        assertEquals(5, files.size)
        assertEquals(6, countIn(text, "internal enum class "))
        assertEquals(4, countIn(text, "internal data class "))
        assertEquals(3, countIn(text, "internal object "))
        assertEquals(20, ShapeAxis.FIVE.sumOf { it.tierCount })
        assertEquals(20, GenitalShapeCatalog.BASIS.size)
        assertEquals(20, GenitalShapeCatalog.COMBOS.size)
    }

    /** 出口唯一：`[下体形状]` 行头只声明一次，也只拼一次。 */
    @Test
    fun `出口唯一_行头只声明一次`() {
        val text = code()
        assertEquals(1, countIn(text, "\"[下体形状]\""))
        assertEquals("两个出口：块一行、结论一行", 2, countIn(text, "fun line(): String"))
        // 1238：行头与正文的手拼收进 InjectionLines.render，此处仍钉「行头只被认领一次」。
        assertEquals(1, countIn(text, "title = LINE_HEAD"))
    }

    // ── 闸有牙：负例注入自检 ────────────────────────────────────────────

    @Test
    fun `闸自检_注入三级几何词必被咬住`() {
        val poisoned = stripComments("val s = \"" + "曲" + "面" + "拟合\"")
        assertTrue("三级几何词必须被咬住", surfaceTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_注入上位类型重定义必被咬住`() {
        val poisoned = stripComments("enum class LengthTier(val level: Int)")
        assertTrue("重定义必须被咬住", redefTokens.any { poisoned.contains(it) })
    }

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
    fun `闸自检_剥注释后注释里的词不算数`() {
        val onlyInComment = stripComments(
            "// 注释里提到" + "曲" + "面" + "、" + "网" + "格" + "与 LengthTier，都不算\nval ok = 1",
        )
        surfaceTokens.forEach { tok -> assertFalse("注释里的 $tok 不算数", onlyInComment.contains(tok)) }
        redefTokens.forEach { tok -> assertFalse("注释里的 $tok 不算数", onlyInComment.contains(tok)) }
    }

    /** 字符串里的词照咬（注释剥掉、字符串保留）。 */
    @Test
    fun `闸自检_字符串里的三级几何词照咬`() {
        val poisoned = stripComments("val bad = \"" + "网" + "格" + "布线\"")
        assertTrue("字符串里的三级几何词也要咬", surfaceTokens.any { poisoned.contains(it) })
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
            "const val ", "enum class ", "data class ", "object ", "class ", "fun ", "val ", "var ",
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

// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百九十五批 · 源码门禁：只读本单 6 个生产源码。
// 判据五 不做像素测量／判据八 不改既有字段／零 IO／零落库；660 只在装配层读，本包不许 import。
// 每道闸都配负例注入自检——不是「文件里含某个词就过」，也不是「文件里没某个词就过」。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProportionSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/bodyparts/"
    private val files = listOf(
        "ProportionGrades.kt", "ProportionCatalog.kt", "ProportionGuard.kt",
        "ProportionJudge.kt", "ProportionSheet.kt", "ProportionRuntime.kt",
    ).map { dir + it }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    /** 判据五：像素测量的符号。本层只吃 597 已经算好的数，一行像素都不碰。 */
    private val pixelTokens = listOf(
        "argb", "getPixels", "setPixels", "Bitmap", "ImageOps", "PortraitPixels",
        "PortraitFeatures", "PortraitRead", "ImageDecoder", "inSampleSize", "decodeFile",
    )

    /** 660 的读数只在装配层取（774 那一侧），本包不许认识 660 的类型。 */
    private val sixSixtyTokens = listOf(
        "state.form", "BodyState", "HumanBodySpec", "FormTables", "FrameCatalog", "BodyModel",
    )

    /** 判据八：卡字段表在 817，本单一个字段都不动、也不引用。 */
    private val cardTokens = listOf(
        "CastingRefs", "CARD_FIELDS", "CastingCard", "CastingSheet", "CardGroup",
    )

    /** 零 IO／零时钟／零落库。 */
    private val sideEffectTokens = listOf(
        "java.io", "readText", "InputStream", "currentTimeMillis", "Random",
        "BaopuSql", "gatePass", "RunEngine", "ContextAssembler",
    )

    @Test
    fun `判据五_源码内无像素测量`() {
        val text = code()
        pixelTokens.forEach { tok ->
            assertFalse("本层不许做像素测量：$tok", text.contains(tok))
        }
    }

    @Test
    fun `判据八_不认识660类型也不碰卡字段`() {
        val text = code()
        sixSixtyTokens.forEach { tok -> assertFalse("660 读数只许在装配层取：$tok", text.contains(tok)) }
        cardTokens.forEach { tok -> assertFalse("卡字段一个都不动：$tok", text.contains(tok)) }
    }

    @Test
    fun `零IO零时钟零落库`() {
        val text = code()
        sideEffectTokens.forEach { tok -> assertFalse("本包不许有副作用：$tok", text.contains(tok)) }
    }

    /** 判据六的源码侧：`[比例]` 行头只声明一次；对外那一行只从它起头拼一次（结论行走自己的 line()）。 */
    @Test
    fun `判据六_行头只在一处_对外出口唯一`() {
        val text = code()
        assertEquals("`[比例]` 行头只在 Sheet 声明一次", 1, countIn(text, "\"[比例]\""))
        // 1238：手拼收进 InjectionLines.render，这里仍钉「对外那一行只认领一次行头」。
        assertEquals("对外一行只从 LINE_HEAD 起头拼一次", 1, countIn(text, "title = LINE_HEAD"))
    }

    /** 计数锁：六个文件、五个枚举、三个数据类、四个对象。加一个不改这里就红。 */
    @Test
    fun `计数锁_六文件五枚举三数据类四对象`() {
        val text = code()
        assertEquals(6, files.size)
        assertEquals(5, countIn(text, "enum class"))
        assertEquals(3, countIn(text, "data class"))
        assertEquals(4, countIn(text, "object Proportion"))
        assertEquals(8, RatioAxis.COUNT)
        assertEquals(4, HeadUnitTier.COUNT)
        assertEquals(4, StatureBand.COUNT)
        assertEquals(3, ShoulderBand.COUNT)
        assertEquals(3, BuildBand.COUNT)
    }

    // ── 闸有牙：负例注入自检 ────────────────────────────────────────────

    @Test
    fun `闸自检_注入像素测量必被咬住`() {
        val poisoned = stripComments(
            "fun pick(p: PortraitPixels): Int = p.argb[0] and 0xFF",
        )
        assertTrue("argb 必须被咬住", pixelTokens.any { poisoned.contains(it) })
        assertTrue("PortraitPixels 必须被咬住", poisoned.contains("PortraitPixels"))
    }

    @Test
    fun `闸自检_注入660类型必被咬住`() {
        val poisoned = stripComments("import com.example.zhengdao.baopu.state.form.BodyState")
        assertTrue("660 类型必须被咬住", sixSixtyTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_注入卡字段必被咬住`() {
        val poisoned = stripComments("val f = CastingRefs.CARD_FIELDS.first()")
        assertTrue("卡字段表必须被咬住", cardTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val onlyInComment = stripComments(
            "// 注释里提到 argb、" + "Bitmap、" + "BodyState、" + "CastingRefs，都不算\nval ok = 1",
        )
        pixelTokens.forEach { tok -> assertFalse("注释里的 $tok 不算数", onlyInComment.contains(tok)) }
        sixSixtyTokens.forEach { tok -> assertFalse("注释里的 $tok 不算数", onlyInComment.contains(tok)) }
        cardTokens.forEach { tok -> assertFalse("注释里的 $tok 不算数", onlyInComment.contains(tok)) }
    }

    /** 字符串里的词照算（注释剥掉、字符串保留）：写个 "Bitmap" 进提示行同样被咬。 */
    @Test
    fun `闸自检_字符串里的像素词照咬`() {
        val poisoned = stripComments("val bad = \"Bitmap 解码\"")
        assertTrue("字符串里的 Bitmap 也要咬", pixelTokens.any { poisoned.contains(it) })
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

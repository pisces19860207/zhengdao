// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百二十五批 · 源码门禁：只读本单 5 个生产源码。
// P4 不许反馈到 815 三轴或 920 尺寸档；P5 不做医学；P6 部位限定；禁数值。
// 每道闸都配负例注入自检——不是「文件里含某个词」就过。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiurnalSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/bodyparts/"
    private val files = listOf(
        "DiurnalGrades.kt", "DiurnalCatalog.kt", "DiurnalGuard.kt",
        "DiurnalJudge.kt", "DiurnalSheet.kt",
    ).map { dir + it }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    /** 数值单位（拼接构造，免得检查器自责）。 */
    private val measureTokens = listOf(
        "c" + "m", "m" + "m", "厘" + "米", "毫" + "米", "inc" + "h", "英" + "寸",
        "公" + "斤", "k" + "g", "%", "％", "百分比",
    )

    /** P4：815 三轴与 920 尺寸档的符号。本单不许 import、不许调用、不许出现在签名里。 */
    private val feedbackTokens = listOf(
        "SkeletonTier", "BodyFatTier", "MuscleTier", "BuildCatalog", "BuildProfile",
        "state.bodytype", "SizeProfile", "SizeGate", "SizeGrades", "LengthTier", "GlansTier",
        "genitalScale", "SizeGuard", "SizeRules",
    )

    /** P5：医学结论与推断词（拼接构造）。 */
    private val medicalTokens = listOf(
        "肾" + "不" + "好", "肾" + "有" + "问" + "题", "心" + "脏" + "不" + "好",
        "水" + "肿" + "是" + "肾", "浮" + "肿" + "是" + "心", "需" + "要" + "就" + "医",
    )

    /** P6：闭集外部位（拼接构造）。 */
    private val siteTokens = listOf(
        "脸", "面" + "部", "眼" + "皮", "嘴" + "唇", "大" + "腿", "腹" + "部", "胸" + "口",
    )

    /** 零装配／零落库／零时钟。 */
    private val wiringTokens = listOf(
        "RunEngine", "ZhengdaoApp", "ContextAssembler", "RiskMatrix", "insert",
        "gatePass", "BaopuSql", "StateSummary", "currentTimeMillis", "Random",
    )

    /** IO 边界。 */
    private val ioTokens = listOf(
        "java.io", "InputStream", "OutputStream", "readText", "File(", "Bitmap",
        "ImageDecoder", "Camera", "MediaStore", "ContentResolver", "openFile",
    )

    @Test
    fun `禁数值_源码内无单位与百分比`() {
        val text = code()
        measureTokens.forEach { tok ->
            assertFalse("源码不得写 $tok", hasMeasure(text, tok))
        }
    }

    /** 单位按独立词判：缩写后面紧跟 ASCII 字母不算（否则 summary 里的 mm 会自咬，658 的教训）。 */
    private fun hasMeasure(text: String, unit: String): Boolean {
        var i = text.indexOf(unit, ignoreCase = true)
        while (i >= 0) {
            val after = i + unit.length
            val asciiLetter = after < text.length &&
                (text[after] in 'a'..'z' || text[after] in 'A'..'Z')
            if (!asciiLetter) return true
            i = text.indexOf(unit, i + 1, ignoreCase = true)
        }
        return false
    }

    @Test
    fun `P4_不反馈815三轴与920尺寸档`() {
        val text = code()
        feedbackTokens.forEach { tok ->
            assertFalse("不得把当日浮动反馈到 $tok", text.contains(tok))
        }
    }

    @Test
    fun `P5_源码内无医学推断句`() {
        val text = code()
        medicalTokens.forEach { tok -> assertFalse("不得写 $tok", text.contains(tok)) }
    }

    @Test
    fun `P6_源码内无闭集外部位`() {
        val text = code()
        siteTokens.forEach { tok -> assertFalse("浮肿部位不得写 $tok", text.contains(tok)) }
    }

    @Test
    fun `零装配零IO`() {
        val text = code()
        wiringTokens.forEach { tok -> assertFalse("不得装配或落库 $tok", text.contains(tok)) }
        ioTokens.forEach { tok -> assertFalse("不得做 IO $tok", text.contains(tok)) }
    }

    @Test
    fun `计数锁_六枚举三数据类三出口五文件`() {
        val text = code()
        assertEquals(5, files.size)
        assertEquals(8, countIn(text, "enum class"))
        assertEquals(3, countIn(text, "data class"))
        assertEquals(3, countIn(text, "object Diurnal"))
        assertEquals(3, StatureShift.entries.size)
        assertEquals(3, WeightShift.entries.size)
        assertEquals(3, SwellingTier.entries.size)
        assertEquals(3, SwellingSite.entries.size)
        assertEquals(6, DiurnalEvent.entries.size)
        assertEquals(3, DiurnalEvent.RECOVERY.size)
        assertEquals(2, DayMoment.entries.size)
    }

    // ── 闸有牙：负例注入自检 ────────────────────────────────────────────

    @Test
    fun `闸自检_注入815反馈必被咬住`() {
        val poisoned = stripComments(
            "fun resolve(s: StatureShift): SkeletonTier = SkeletonTier.of(s.level)\n" +
                "val p = SizeProfile(length = LengthTier.of(s.level))",
        )
        assertTrue("SkeletonTier 必须被咬住", feedbackTokens.any { poisoned.contains(it) })
        assertTrue("SizeProfile 必须被咬住", poisoned.contains("SizeProfile"))
    }

    @Test
    fun `闸自检_注入医学推断必被咬住`() {
        val poisoned = stripComments("val bad = \"他有点肿，" + "可能是肾" + "不好\"")
        assertTrue("脏器推断必须被咬住", medicalTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_注入部位超限必被咬住`() {
        val poisoned = stripComments("val bad = \"" + "脸上" + "有点肿\"")
        assertTrue("部位超限必须被咬住", siteTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_注入数值必被咬住`() {
        val poisoned = stripComments("val bad = \"腿长 30 " + "c" + "m\"")
        assertTrue("数值单位必须被咬住", measureTokens.any { hasMeasure(poisoned, it) })
        assertFalse("标识符里的 mm 不算单位", hasMeasure("val summary = 1", "m" + "m"))
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val onlyInComment = stripComments(
            "// 注释里提到 SkeletonTier、" + "肾不好" + "、" + "脸上" + "，都不算\nval ok = 1",
        )
        assertFalse(feedbackTokens.any { onlyInComment.contains(it) })
        assertFalse(medicalTokens.any { onlyInComment.contains(it) })
        assertFalse(siteTokens.any { onlyInComment.contains(it) })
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

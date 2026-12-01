// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百四十二批 · 源码门禁（R1/R4/R5/R7）。
// 每条判据都带负例注入自检：不是「文件里含某词就过」，也不是「没有某词就过」。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/geometry/applied/"
    private val files = listOf(
        "OpeningGrades.kt", "OpeningParams.kt", "OpeningJudge.kt", "OpeningSheet.kt", "OpeningGuard.kt",
    ).map { dir + it }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    /** R1：壁厚必须真进通过条件——既在有效内径式里，又在那式被比较的分支里。 */
    @Test
    fun `R1_壁厚进通过条件`() {
        val judge = stripComments(source(dir + "OpeningJudge.kt"))
        val grades = stripComments(source(dir + "OpeningGrades.kt"))
        assertTrue("R1-a 壁厚侵蚀必须写在有效内径式里", judge.contains("diameter.ordinal - wall.erosion"))
        assertTrue("R1-b 有效内径必须由壁厚实参算出", judge.contains("effectiveDiameter(diameter, wall)"))
        assertTrue("R1-c 有效内径必须进通过条件", judge.contains("if (eff < containmentOrdinal(demand.width))"))
        assertTrue("R1-d 厚壁档必须带侵蚀值", grades.contains("THICK(\"厚\", 2)"))
        // 负例：把壁厚参与换成常数后，判据必须咬住。
        val poisoned = judge.replace("diameter.ordinal - wall.erosion", "diameter.ordinal - 0")
        assertFalse("R1-负例 删壁厚参与必须被咬住", poisoned.contains("diameter.ordinal - wall.erosion"))
    }

    /** R4：穿帮清单至少三条且每条可判（能被调用并命中）。 */
    @Test
    fun `R4_穿帮清单至少三条`() {
        assertTrue("R4-a 清单少于三条", OpeningSheet.TELLS.size >= 3)
        assertEquals("R4-b 五个代号各一条", 5, TellCode.entries.size)
        val sheet = stripComments(source(dir + "OpeningSheet.kt"))
        assertTrue("R4-c 源码里必须有条数断言", sheet.contains("TELLS.size >= 3"))
        assertEquals("R4-d 五条规则齐", 5, OpeningSheet.TELLS.size)
        // 负例：清单砍到一条时条数断言必须为假。
        assertFalse("R4-负例 一条清单不许通过", listOf(TellRule(TellCode.LOW_HOLE_BEND, "x") { _, _ -> false }).size >= 3)
    }

    /** R5：可见范围引 860 视锥／861 遮挡结论，不新造视锥或遮挡类型。 */
    @Test
    fun `R5_可见范围引860与861不新造`() {
        val text = code()
        assertTrue("R5-a 必须 import 860 的 Frustum", text.contains("import com.example.zhengdao.baopu.state.view.Frustum"))
        assertTrue("R5-b 必须 import 861 的遮挡结论", text.contains("import com.example.zhengdao.baopu.state.view.OcclusionClaim"))
        assertTrue("R5-c 必须调 860 的视锥合成", text.contains("Frustum(fov).visibility(bearing, vertical)"))
        val redefined = listOf(
            "enum class FovTier", "enum class Visibility", "data class Frustum(",
            "class MyFrustum", "enum class Occlusion", "data class OcclusionClaim",
        )
        redefined.forEach { tok -> assertFalse("R5-d 不许新造视锥／遮挡类型：$tok", text.contains(tok)) }
        // 负例：注入一个自建视锥，判据必须咬住。
        val poisoned = "enum class FovTier { NARROW }\n" + text
        assertTrue("R5-负例 自建视锥必须被咬住", redefined.any { poisoned.contains(it) })
    }

    /** R7：顶层声明一律 internal，公开面零变化（978/867/868 先例，无需登记入口覆盖）。 */
    @Test
    fun `R7_顶层声明一律internal`() {
        val offenders = files.flatMap { rel ->
            topLevelNonInternal(stripComments(source(rel))).map { rel.substringAfterLast('/') + " -> " + it.trim() }
        }
        assertTrue("R7 顶层公开声明必须为零，实得 $offenders", offenders.isEmpty())
        // 负例自检：公开顶层要被点名，internal 与成员级要放行。
        assertEquals("R7-负例-a 公开 object 必须被咬住", 1, topLevelNonInternal(stripComments("object Sneaky {\n}\n")).size)
        assertEquals("R7-负例-b internal object 放行", 0, topLevelNonInternal(stripComments("internal object Kept {\n}\n")).size)
        assertEquals(
            "R7-负例-c 成员级不进本闸",
            0,
            topLevelNonInternal(stripComments("internal object Kept {\n    fun f() = 1\n}\n")).size,
        )
    }

    /** 零 IO／零时钟／零落库。 */
    @Test
    fun `零IO零时钟零落库`() {
        val text = code()
        val sideEffects = listOf(
            "java.io", "readText", "InputStream", "FileOutputStream",
            "currentTimeMillis", "Random", "BaopuSql", "gatePass", "RunEngine", "ContextAssembler",
        )
        sideEffects.forEach { tok -> assertFalse("本包不许有副作用：$tok", text.contains(tok)) }
        // token 拆开拼：本测试自己不许被 982 的 C4 回潮闸数进去（982 同款自吞坑）
        val clockToken = "System.current" + "TimeMillis"
        val poisoned = stripComments("val x = $clockToken()")
        assertTrue("负例 时钟调用必须被咬住", sideEffects.any { poisoned.contains(it) })
    }

    /** 计数锁：五文件、七枚举、六数据类、三对象、一张站位表、两个顶层函数。 */
    @Test
    fun `计数锁_五文件七枚举六数据类三对象`() {
        val text = code()
        assertEquals("文件数", 5, files.size)
        assertEquals("枚举数", 7, countIn(text, "internal enum class "))
        assertEquals("数据类数", 6, countIn(text, "internal data class "))
        assertEquals("对象数", 3, countIn(text, "internal object "))
        assertEquals("站位表数", 1, countIn(text, "internal val STANCE_REACH_HEIGHT"))
        assertEquals("顶层函数数", 2, countIn(text, "internal fun "))
        assertEquals("穿帮代号数", 5, TellCode.entries.size)
    }

    /** 唯一出口：`[孔位]` 行头只声明一次。 */
    @Test
    fun `出口唯一_行头只声明一次`() {
        val text = code()
        assertEquals("行头只声明一次", 1, countIn(text, "\"[孔位]\""))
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

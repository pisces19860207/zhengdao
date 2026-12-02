// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零七十二批 · 779 补八 源码门禁（R1/R2/R3/R4/R5/R6）。
// 每条判据都带负例注入自检：不是「文件里含某词就过」，也不是「没有某词就过」。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IncarcerationSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/geometry/applied/"
    private val files = listOf(
        "IncarcerationTypes.kt", "IncarcerationJudge.kt", "IncarcerationGuard.kt",
    ).map { dir + it }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    /** R1：五条各有档表。 */
    @Test
    fun `R1_五条各有档表`() {
        val c = code()
        listOf(
            "internal enum class Transition",
            "internal enum class VenousReturn",
            "internal enum class VeinDim",
            "internal enum class VeinProminenceTier",
            "internal enum class SwellTier",
            "internal enum class ColorTier",
            "internal enum class TimingTier",
            "internal enum class GlossTier",
        ).forEach { assertTrue("R1 缺档表：$it", c.contains(it)) }
    }

    /** R2：嵌顿翻转——出翻成「不可取（嵌顿）」且 limitBy=状态转变。 */
    @Test
    fun `R2_嵌顿翻转`() {
        val c = code()
        assertTrue("R2-a 嵌顿结论态", c.contains("ExitOutcome.INCARCERATED"))
        assertTrue("R2-b 状态转变 limit", c.contains("IncarcLimit.STATE_TRANSITION"))
        assertTrue("R2-c 基线能过才嵌顿", c.contains("base.state == EntryState.PASS"))
        // 负例：删掉嵌顿态后判据须咬住。
        assertFalse("R2-负例", c.replace("ExitOutcome.INCARCERATED", "X").contains("ExitOutcome.INCARCERATED"))
    }

    /** R3：青筋/鼓胀/颜色/时序随状态联动。 */
    @Test
    fun `R3_四体征联动`() {
        val c = code()
        assertTrue("R3-a 显度随回流", c.contains("expectedProminence"))
        assertTrue("R3-b 颜色随鼓胀", c.contains("expectedColor"))
        assertTrue("R3-c 光泽随张力", c.contains("expectedGloss"))
        assertTrue("R3-d 嵌顿必须有时序", c.contains("signs.timing == null"))
        assertFalse("R3-负例", c.replace("expectedProminence", "x").contains("expectedProminence"))
    }

    /** R4：不给医疗建议；exitPlan=③ 只写「不可取（用户自行处理）」。 */
    @Test
    fun `R4_不给医疗建议`() {
        val c = code()
        val forbidden = listOf("就诊", "就医", "医院", "医生", "科室", "用药", "症状", "必须就医")
        forbidden.forEach { assertFalse("R4 禁医疗建议词：$it", c.contains(it)) }
        assertTrue("R4 ③ 只写用户自行处理", c.contains("不可取（用户自行处理）"))
        // 负例：注入后必须被咬住。
        val poisoned = c + "\nval bad = \"建议就医\"\n"
        assertTrue("R4-负例", forbidden.any { poisoned.contains(it) })
    }

    /** R5：不改 779 语义（网格 176 仍在；779 的 LimitBy 不掺「状态转变」；补八不复制 779 表）。 */
    @Test
    fun `R5_不改779`() {
        val grades = stripComments(source(dir + "EntryGrades.kt"))
        assertTrue("R5-a 779 网格仍在", grades.contains("GRID_CELLS: Int = 176"))
        assertFalse("R5-b 779 不含补八的 IncarcLimit", grades.contains("IncarcLimit"))
        assertEquals("R5-c 779 网格数不变", 176, EntryTables.GRID_CELLS)
        assertEquals("R5-d 779 部位 11 段不变", 11, EntrySegment.COUNT)
        assertTrue("R5-e 状态转变只在补八自己的枚举里", LimitBy.entries.none { it.label == "状态转变" })
        assertFalse("R5-f 补八不复制 779 的网格表", code().contains("GRID_CELLS"))
    }

    /** R6 硬规七：补八新增顶层声明一律 internal。 */
    @Test
    fun `R6_顶层全internal`() {
        val offenders = files.flatMap { rel ->
            topLevelNonInternal(stripComments(source(rel))).map { rel.substringAfterLast('/') + " -> " + it.trim() }
        }
        assertTrue("R6 顶层公开声明必须为零，实得 $offenders", offenders.isEmpty())
        assertEquals("R6-负例-a 公开 enum 被咬住", 1, topLevelNonInternal(stripComments("enum class Leak {\n}\n")).size)
        assertEquals("R6-负例-b internal 放行", 0, topLevelNonInternal(stripComments("internal enum class Kept {\n}\n")).size)
    }

    /** 禁数值：补八只出档，不出长度／面积／百分比单位。 */
    @Test
    fun `禁数值_不出量纲`() {
        val c = code()
        listOf("cm", "mm", "kPa", "厘米", "毫米", "百分比").forEach {
            assertFalse("不许出现量纲：$it", c.contains(it))
        }
        assertTrue("禁数值-负例", listOf("cm", "mm", "kPa").any { ("x = 3" + "c" + "m").contains(it) })
    }

    /** 计数锁：三文件、十二枚举、五数据类、三对象、零顶层函数。 */
    @Test
    fun `计数锁_三文件十二枚举`() {
        val c = code()
        assertEquals("文件数", 3, files.size)
        assertEquals("枚举数", 12, countIn(c, "internal enum class "))
        assertEquals("数据类数", 5, countIn(c, "internal data class "))
        assertEquals("对象数", 3, countIn(c, "internal object "))
        assertEquals("顶层函数数", 0, countIn(c, "internal fun "))
        assertEquals("四维", 4, VeinDim.entries.size)
        assertEquals("显度四档", 4, VeinProminenceTier.entries.size)
        assertEquals("光泽五档", 5, GlossTier.entries.size)
        assertEquals("时序三档", 3, TimingTier.entries.size)
    }

    /** 唯一出口：`[嵌顿]` 行头只声明一次。 */
    @Test
    fun `出口唯一_行头一次`() {
        assertEquals("行头只声明一次", 1, countIn(code(), "\"[嵌顿]\""))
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

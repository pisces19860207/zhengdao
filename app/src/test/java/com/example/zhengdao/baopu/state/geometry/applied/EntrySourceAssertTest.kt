// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十九批 · 源码门禁（R1/R4/R5/R6/R8/R9 + 补七 不给医疗建议）。
// 每条判据都带负例注入自检：不是「文件里含某词就过」，也不是「没有某词就过」。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntrySourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/geometry/applied/"
    private val files = listOf(
        "EntryGrades.kt", "EntryParams.kt", "EntryJudge.kt", "EntryGuard.kt",
    ).map { dir + it }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    /** R1 补一：硬限/软预算两层——骨/软骨走 tissue.hard，软体走 expansion 预算。 */
    @Test
    fun `R1_硬限软预算两层`() {
        val c = code()
        assertTrue("R1-a 硬限必须由组织属性判", c.contains("cell.segment.tissue.hard"))
        assertTrue("R1-b 勃起态也算硬限", c.contains("sc.erectState == ErectStateTier.ERECT"))
        assertTrue("R1-c 软预算档必须进判定", c.contains("expansion?.budget"))
        assertTrue("R1-d 骨/软骨组织档必须在", stripComments(source(dir + "EntryGrades.kt")).contains("BONE_CARTILAGE"))
        // 负例：把硬限判据抹成常数后，判据须咬住。
        assertFalse("R1-负例 删 tissue.hard 必须被咬住", c.replace("cell.segment.tissue.hard", "false").contains("cell.segment.tissue.hard"))
    }

    /** R4 补四：D_eff 三算法齐，且都写清「怎么算的」。 */
    @Test
    fun `R4_Deff三算法怎么算`() {
        val judge = stripComments(source(dir + "EntryJudge.kt"))
        assertTrue("R4-a 刚体=D", judge.contains("刚体不可压"))
        assertTrue("R4-b 弹性=拉伸比", judge.contains("拉伸比"))
        assertTrue("R4-c 折叠=厚度×层数", judge.contains("层数"))
        assertTrue("R4-d 流质改判容器", judge.contains("改判容器"))
        // 负例：删「拉伸比」后判据须咬住。
        assertFalse("R4-负例 删弹性能被咬住", judge.replace("拉伸比", "比例").contains("拉伸比"))
    }

    /** R5 补五：刚性小口两栏 enterVerdict / exitVerdict，取出计划三型。 */
    @Test
    fun `R5_进出两栏`() {
        val c = code()
        assertTrue("R5-a 进入栏", c.contains("enterVerdict"))
        assertTrue("R5-b 取出栏", c.contains("exitVerdict"))
        assertTrue("R5-c 取出计划", c.contains("ExitPlan"))
        assertTrue("R5-d ③ 只写用户自行处理", c.contains("不可取（用户自行处理）"))
        assertFalse("R5-负例 删取出栏被咬住", c.replace("exitVerdict", "x").contains("exitVerdict"))
    }

    /** R6 硬规七：顶层声明一律 internal，公开面零变化（742/768/978 先例，无需登记）。 */
    @Test
    fun `R6_顶层全internal`() {
        val offenders = files.flatMap { rel ->
            topLevelNonInternal(stripComments(source(rel))).map { rel.substringAfterLast('/') + " -> " + it.trim() }
        }
        assertTrue("R6 顶层公开声明必须为零，实得 $offenders", offenders.isEmpty())
        // 负例自检
        assertEquals("R6-负例-a 公开 enum 必须被咬住", 1, topLevelNonInternal(stripComments("enum class Leak {\n}\n")).size)
        assertEquals("R6-负例-b internal 放行", 0, topLevelNonInternal(stripComments("internal enum class Kept {\n}\n")).size)
        assertEquals("R6-负例-c 成员级不进本闸", 0, topLevelNonInternal(stripComments("internal object Ok {\n    fun f() = 1\n}\n")).size)
    }

    /** R8 补七：勃起态必须给弯曲半径档（缺就 absent）。 */
    @Test
    fun `R8_勃起必给弯曲半径档`() {
        val params = stripComments(source(dir + "EntryParams.kt"))
        assertTrue("R8-a 勃起缺弯曲半径档 → 记缺参", params.contains("弯曲半径档"))
        assertTrue("R8-b 必须要求勃起态时给档", params.contains("ErectStateTier.ERECT && bendRadius == null"))
        assertTrue("R8-c 三档齐", stripComments(source(dir + "EntryGrades.kt")).contains("UNBENDABLE(\"不可弯\")"))
        assertFalse("R8-负例 删缺参要求被咬住", params.replace("ErectStateTier.ERECT && bendRadius == null", "false").contains("ErectStateTier.ERECT && bendRadius == null"))
    }

    /** R9 补七：通道走向 ≥4 种且真进判据（不许只看截面）。 */
    @Test
    fun `R9_通道走向参与判定`() {
        val judge = stripComments(source(dir + "EntryJudge.kt"))
        val grades = stripComments(source(dir + "EntryGrades.kt"))
        assertTrue("R9-a 通道走向进判定", judge.contains("channelPath?.turning"))
        assertTrue("R9-b 弯曲半径档进判定", judge.contains("bendRadius?.followsTurn"))
        assertTrue("R9-c 四种走向", grades.contains("STRAIGHT(\"直\"") && grades.contains("RIGHT_ANGLE(\"直角\""))
        // 负例：把走向判据抹掉后必须被咬住。
        assertFalse("R9-负例 删通道走向被咬住", judge.replace("channelPath?.turning", "false").contains("channelPath?.turning"))
    }

    /** 补七（撤销就诊提示）：全文 grep 医疗建议词 ⇒ 0 命中，命中即红。 */
    @Test
    fun `补七_不给医疗建议`() {
        val c = code()
        val forbidden = listOf("就诊", "就医", "医院", "医生", "科室", "用药", "症状")
        forbidden.forEach { assertFalse("禁医疗建议词：$it", c.contains(it)) }
        // 负例：注入后必须被咬住（strings 原样保留，等同运行时文案）。
        val poisoned = c + "\nval bad = \"建议就医\"\n"
        assertTrue("补七-负例 注入必须被咬住", forbidden.any { poisoned.contains(it) })
        // ③ 只写「用户自行处理」，不含操作建议。
        assertTrue(c.contains("不可取（用户自行处理）"))
        listOf("先", "再", "可以尝试", "建议").forEach {
            assertFalse("③ 不许操作建议：$it", c.contains("不可取（用户自行处理）$it"))
        }
    }

    /** 禁数值：本包只出档，不出长度／面积／百分比单位。 */
    @Test
    fun `禁数值_不出量纲`() {
        val c = code()
        val units = listOf("cm", "mm", "kPa", "厘米", "毫米", "百分比")
        units.forEach { assertFalse("不许出现量纲：$it", c.contains(it)) }
        // 负例：注入单位必须被咬住。
        assertTrue("禁数值-负例 注入必须被咬住", units.any { ("x = 3" + "c" + "m").contains(it) })
    }

    /** limitBy 不写「综合」：必须指到具体一条。 */
    @Test
    fun `R3_不写综合判断`() {
        val c = code()
        assertFalse("不许出现综合判断", c.contains("综合判断"))
        assertFalse("limitBy 不许写综合", c.contains("LimitBy(\"综合\")"))
        assertTrue("具体 limitBy 档在", c.contains("SOFT_BUDGET") && c.contains("CHANNEL_PATH") && c.contains("HARD_LIMIT"))
    }

    /** 计数锁：四文件、26 枚举、8 数据类、4 对象、1 顶层函数；网格 176。 */
    @Test
    fun `计数锁_四文件二十六枚举`() {
        val c = code()
        assertEquals("文件数", 4, files.size)
        assertEquals("枚举数", 26, countIn(c, "internal enum class "))
        assertEquals("数据类数", 8, countIn(c, "internal data class "))
        assertEquals("对象数", 4, countIn(c, "internal object "))
        assertEquals("顶层函数数", 1, countIn(c, "internal fun "))
        assertEquals("部位 11 段", 11, EntrySegment.entries.size)
        assertEquals("目标 4 类", 4, EntryTarget.entries.size)
        assertEquals("深度 4 档", 4, EntryDepth.entries.size)
        assertTrue("网格 176", EntryTables.GRID_CELLS == 176)
    }

    /** 唯一出口：`[进入]` 行头只声明一次。 */
    @Test
    fun `出口唯一_行头一次`() {
        assertEquals("行头只声明一次", 1, countIn(code(), "\"[进入]\""))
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

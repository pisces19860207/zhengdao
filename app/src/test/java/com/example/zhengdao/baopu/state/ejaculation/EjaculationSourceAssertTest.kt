// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十九批 · 射精链源码门禁：
// 硬规七（新增顶层声明全 internal）· 零邻单类型/零 IO/零随机/零时钟 ·
// 不重立 EHS/黏稠/节拍/四维档 · 禁数值/概率/医学词（非 Guard 文件）· 来源 file:行 锁。
package com.example.zhengdao.baopu.state.ejaculation

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class EjaculationSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/ejaculation/"
    private val allFiles = listOf(
        "EjaculationSource.kt", "EjaculationGrades.kt", "EjaculationVariants.kt",
        "EjaculationTriad.kt", "EjaculationGuard.kt", "EjaculationChecks.kt",
        "EjaculationReading.kt", "EjaculationChain.kt",
    )
    private val files = allFiles.filter { it != "EjaculationGuard.kt" }

    private fun readSrc(name: String): String = SrcRoots.find(dir + name).readText()

    private fun codeOf(names: List<String>): String =
        names.joinToString("\n") { stripComments(readSrc(it)) }

    @Test
    fun `R6硬规七_新增顶层声明全internal`() {
        val declRe = Regex(
            "^(?:(public|private|protected)\\s+)?((?:sealed|abstract|open|data|annotation|enum|value|fun)\\s+)*" +
                "(class|object|interface|fun|val|var|const\\s+val)\\b",
        )
        val bad = ArrayList<String>()
        allFiles.forEach { name ->
            stripComments(readSrc(name)).lines().forEachIndexed { idx, line ->
                if (declRe.containsMatchIn(line) && !line.startsWith("internal ")) {
                    bad.add("$name:${idx + 1}: $line")
                }
            }
        }
        assertTrue("顶层声明必须全 internal：$bad", bad.isEmpty())
        // 负例：默认可见或 public 顶层声明必被咬住。
        assertTrue(declRe.containsMatchIn("object Bad"))
        assertTrue(declRe.containsMatchIn("data class Bad(val x: Int)"))
        assertFalse("internal 不算命中", declRe.containsMatchIn("internal object Ok"))
    }

    @Test
    fun `R2零邻单类型_只字符串引用既有档`() {
        val text = codeOf(allFiles)
        val foreignTokens = listOf(
            "state.erect.", "state.fluid.", "state.stimulus.", "state.prostate.", "state.simulate.",
            "HardnessTier", "FullnessTier", "ViscosityGrade", "VolumeGrade",
            "FrequencyGrade", "DepthGrade", "FluidBody", "ErectGrades", "DynamicsGrades",
        )
        foreignTokens.forEach { token ->
            assertFalse("不得引用邻单类型 $token", text.contains(token))
        }
        val imports = text.lines().filter { it.trim().startsWith("import ") }
        imports.forEach { line ->
            assertTrue("只允许复用中立文字闸 WordingGate：$line", line.trim().endsWith(".wording.WordingGate"))
        }
        listOf("EHS 0–4", "868", "730", "780", "1379").forEach { ref ->
            assertTrue("须保留既有档引用口径 $ref", text.contains(ref))
        }
    }

    @Test
    fun `R2不重立硬度或黏稠档_只引EHS字符串`() {
        val text = codeOf(allFiles)
        assertFalse("不得定义 EHS 枚举", text.contains("enum class Hardness"))
        assertFalse("不得定义 EHS1..4 常量", text.contains("EHS1(\""))
        assertFalse("不得定义黏稠枚举", text.contains("enum class Viscosity"))
        assertFalse("不得定义节拍枚举", text.contains("enum class FrequencyGrade"))
        assertTrue("硬度只作字符串引用", text.contains("810/906 硬度 EHS 0–4"))
    }

    @Test
    fun `边界_零IO零随机零时钟零装配`() {
        val text = codeOf(allFiles)
        val ioTokens = listOf(
            "java.io", "InputStream", "readText", "File(", "Files.", "Bitmap", "MediaStore", "openFile",
        )
        val clockRandomTokens = listOf(
            "Random", "currentTimeMillis", "nanoTime", "Math.random", "java.util.Date",
        )
        val wiringTokens = listOf(
            "RunEngine", "ZhengdaoApp", "ContextAssembler", "RiskMatrix", "BaopuSql",
            "GROUP_OF", "ENTRIES", "insert(",
        )
        (ioTokens + clockRandomTokens + wiringTokens).forEach { token ->
            assertFalse("不得出现 $token", text.contains(token))
        }
        assertTrue("负例自检：注入 IO 必被咬住", stripComments("val x = File(\"a\").readText()").contains("readText"))
    }

    @Test
    fun `R3禁数值禁概率禁医学禁确定结论_非Guard文件零命中`() {
        val text = codeOf(files)
        val banned = listOf(
            "秒", "分钟", "小时", "毫升", "概率", "百分之", "%",
            "功能障碍", "勃起障碍", "阳痿", "治疗", "病因", "诊断",
            "即将射精", "必定射精", "硬度低就不能",
        )
        banned.forEach { word ->
            assertFalse("非 Guard 生产文本不得出现「$word」", text.contains(word))
        }
        // 负例：坏文本注入必被咬住（Guard 是唯一持有禁词表的地方）。
        assertTrue(EjaculationGuard.firstHit("持续三十秒") != null)
        assertTrue(EjaculationGuard.firstHit("即将射精") != null)
        assertTrue(EjaculationGuard.firstHit("功能障碍") != null)
    }

    @Test
    fun `来源file行锁_五条素材引用齐全`() {
        val text = codeOf(allFiles)
        listOf(
            "00-00-男性-生理总纲.txt:54",
            "00-00-男性-生理总纲.txt:67-68",
            "03_男性-状态氛围.txt:207-208",
            "03_男性-状态氛围.txt:221-222",
            "03_男性-状态氛围.txt:235-236",
        ).forEach { ref -> assertTrue("来源锁缺 $ref", text.contains(ref)) }
        assertEquals("2026-12-19", EJACULATION_AS_OF)
        assertTrue(EJACULATION_SOURCE.contains("1419"))
    }

    @Test
    fun `计数锁_四段五变体三态`() {
        val text = codeOf(files)
        assertEquals(4, ChainStage.COUNT)
        assertEquals(5, EjaculationVariant.COUNT)
        assertEquals(3, ThreeState.COUNT)
        assertEquals(5, VariantRules.ALL.size)
        assertTrue("枚举闭集计数在位", text.contains("COUNT = 4") && text.contains("COUNT = 5") && text.contains("COUNT = 3"))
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
// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 第九百二十九批 · 源码门禁：只读本单 5 个生产源码，钉住边界、分工、汇总推导与计数锁。
// 每道闸都配负例注入自检——不是「文件里含某个词」就过。
package com.example.zhengdao.baopu.state.garment

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GarmentLockSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/garment/"
    private val files = listOf(
        "GarmentLockStates.kt", "GarmentLockCatalog.kt", "GarmentLockGuard.kt",
        "GarmentLockChecks.kt", "GarmentLockRuleSwitch.kt",
    )

    private fun source(name: String): String = SrcRoots.find(dir + name).readText()

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    /** 边界：本层是纯判定层，不读文件、不接装配、不落库、不渲染。 */
    private val ioTokens = listOf(
        "java.io", "InputStream", "readText", "File(", "ContentResolver", "Bitmap", "currentTimeMillis",
    )

    private val wiringTokens = listOf(
        "RunEngine", "ContextAssembler", "RiskMatrix", "BaopuSql", "StateSummary",
        "insert(", "Canvas", "Renderer", "GLSurface",
    )

    /** 不改 928 的四态判定：本单不许重生那些类型，也不许改它们的开关。 */
    private val divisionTokens = listOf(
        "enum class ExtractionState", "enum class WaistDrop", "data class GarmentScene(",
        "object GarmentStateChecks", "object GarmentStateCatalog", "object GarmentStateSwitch",
    )

    /** 不做布料仿真，也不给物理求值入口。 */
    private val simulationTokens = listOf(
        "Cloth", "Verlet", "deltaTime", "physicsStep", "simulate", "弹力系" + "数", "碰" + "撞求解",
    )

    /** 评价词必须拼接写，生产源码里不许出现整词。 */
    private val judgementTokens = listOf(
        "不雅", "低级", "下流", "恶心", "淫秽", "羞耻", "很糟", "不体面", "做作", "浮夸",
    )

    private val redCodes = listOf(
        GarmentLockChecks.K1_MISSING, GarmentLockChecks.K2_NO_EVENT,
        GarmentLockChecks.K3_SKIP, GarmentLockChecks.K4_NO_INHERIT,
        GarmentLockChecks.K5_TIER, GarmentLockChecks.K6_TRANSITION,
        GarmentLockChecks.K7_JUDGE,
    )

    @Test
    fun `边界一零IO`() {
        val text = code()
        ioTokens.forEach { tok -> assertFalse("不得出现 $tok", text.contains(tok)) }
    }

    @Test
    fun `边界二零装配零落库零渲染`() {
        val text = code()
        wiringTokens.forEach { tok -> assertFalse("不得装配 $tok", text.contains(tok)) }
    }

    @Test
    fun `边界三不重做928四态且928原文件仍在`() {
        val text = code()
        divisionTokens.forEach { tok -> assertFalse("不得重做 928：$tok", text.contains(tok)) }
        assertTrue("928 四态仍在", source("GarmentStates.kt").contains("enum class ExtractionState"))
        assertTrue("928 判定仍在", source("GarmentStateChecks.kt").contains("object GarmentStateChecks"))
        assertTrue("928 目录仍在", source("GarmentStateCatalog.kt").contains("object GarmentStateCatalog"))
    }

    @Test
    fun `边界四无布料仿真与物理求值`() {
        val text = code()
        simulationTokens.forEach { tok -> assertFalse("不得做仿真 $tok", text.contains(tok)) }
    }

    @Test
    fun `K7源码内评价词只用拼接不出现整词`() {
        val text = code()
        judgementTokens.forEach { tok -> assertFalse("生产源码不得写整词 $tok", text.contains(tok)) }
    }

    @Test
    fun `K5汇总只从单件推出不许绕开目录`() {
        val checks = stripComments(source("GarmentLockChecks.kt"))
        assertTrue("判据必须调用 tierOf", checks.contains("GarmentLockCatalog.tierOf("))
        val catalog = stripComments(source("GarmentLockCatalog.kt"))
        assertTrue("目录必须数已脱件数", catalog.contains("it.isOff"))
        assertTrue("目录必须取最深档", catalog.contains("maxOf"))
    }

    @Test
    fun `开关生产默认恒正确且生产路径零ablate`() {
        assertEquals(
            "V1=true,V2=true,V3=true,V4=true,V5=true",
            GarmentLockRuleSwitch.snapshot(),
        )
        files.filterNot { it == "GarmentLockRuleSwitch.kt" }.forEach { name ->
            assertFalse("生产路径不许调用 ablate：$name", source(name).contains("ablate("))
        }
        val switch = stripComments(source("GarmentLockRuleSwitch.kt"))
        val defaults = listOf(
            "var enforceNoEvent: Boolean = true",
            "var enforceNoSkip: Boolean = true",
            "var enforceInheritance: Boolean = true",
            "var enforceTier: Boolean = true",
            "var enforceNoJudgement: Boolean = true",
        )
        defaults.forEach { line ->
            assertFalse("开关默认值被改：$line", defaultBroken(switch, line))
        }
    }

    @Test
    fun `计数锁五文件七枚举四数据类二十四档七红码`() {
        val text = code()
        assertEquals("生产 5 件", 5, files.size)
        assertEquals("六档位加汇总加三值判词", 7, countIn(text, "enum class"))
        assertEquals("档位接口", 1, countIn(text, "interface GarmentItemState"))
        assertEquals("变化／快照／段落／结论四张数据类", 4, countIn(text, "data class"))
        assertEquals("档位合计", 24, GarmentLockCatalog.totalStates)
        assertEquals("line 唯一出口", 1, countIn(stripComments(source("GarmentLockChecks.kt")), "fun line()"))
        val checks = stripComments(source("GarmentLockChecks.kt"))
        redCodes.forEach { red ->
            assertEquals("红码 $red 只出现一次", 1, countIn(checks, "\"$red\""))
        }
    }

    // ── 闸有牙：负例注入自检 ───────────────────────────────────────

    @Test
    fun `闸自检注入IO与装配必被咬住`() {
        assertTrue(ioTokens.any { stripComments("val bad = File(\"x\").readText()").contains(it) })
        assertTrue(wiringTokens.any { stripComments("RiskMatrix.add(x)").contains(it) })
    }

    @Test
    fun `闸自检注入928重做与仿真必被咬住`() {
        assertTrue(divisionTokens.any { stripComments("enum class ExtractionState").contains(it) })
        assertTrue(simulationTokens.any { stripComments("val s = simulate(x)").contains(it) })
    }

    @Test
    fun `闸自检注入评价整词与开关改默认必被咬住`() {
        assertTrue(judgementTokens.any { stripComments("val s = \"不雅\"").contains(it) })
        val bad = stripComments("var enforceNoEvent: Boolean = false")
        assertTrue(defaultBroken(bad, "var enforceNoEvent: Boolean = true"))
    }

    @Test
    fun `闸自检剥注释后注释里的词不算数`() {
        val onlyComment = stripComments(
            "// 这里提到 File(、RiskMatrix、simulate、不雅 只是说明\nval ok = 1",
        )
        assertFalse(ioTokens.any { onlyComment.contains(it) })
        assertFalse(wiringTokens.any { onlyComment.contains(it) })
        assertFalse(simulationTokens.any { onlyComment.contains(it) })
        assertFalse(judgementTokens.any { onlyComment.contains(it) })
    }

    @Test
    fun `闸自检块注释嵌套不提前闭合`() {
        val src = "/* 外层 /* 内层 File( */ 这里还在注释里 */ val ok = 1"
        val stripped = stripComments(src)
        assertFalse("嵌套块注释里的 IO 不算", ioTokens.any { stripped.contains(it) })
        assertTrue("注释结束后代码还在", stripped.contains("val ok = 1"))
    }

    private fun defaultBroken(src: String, correct: String): Boolean {
        val name = correct.substringBefore(" =")
        val line = src.lines().firstOrNull { it.trim().startsWith(name) } ?: return false
        return line.trim() != correct.trim()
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
                    out.append(src[i])
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        out.append("  ")
        while (i < src.length && src[i] != '\n') {
            out.append(' ')
            i++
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
                depth++
                out.append("  ")
                i += 2
            } else if (two == "*/") {
                depth--
                out.append("  ")
                i += 2
            } else {
                out.append(if (src[i] == '\n') '\n' else ' ')
                i++
            }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(src[i])
        i++
        while (i < src.length) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < src.length) {
                out.append(src[i + 1])
                i += 2
                continue
            }
            if (src[i] == '"') {
                i++
                break
            }
            i++
        }
        return i
    }
}

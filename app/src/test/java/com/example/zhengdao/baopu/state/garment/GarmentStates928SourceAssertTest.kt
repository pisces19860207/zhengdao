// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第九百二十八批 · 源码门禁：只读本单 5 个生产源码，钉住边界、分工与计数锁。
// 每道闸配负例注入自检——不是「文件里含某个词」就过。
package com.example.zhengdao.baopu.state.garment

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GarmentStates928SourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/garment/"
    private val files = listOf(
        "GarmentStates.kt", "GarmentStateCatalog.kt", "GarmentStateGuard.kt",
        "GarmentStateChecks.kt", "GarmentStateSwitch.kt",
    )

    private fun src(name: String): String = stripComments(SrcRoots.find(dir + name).readText())

    private fun code(): String = files.joinToString("\n") { src(it) }

    private val ioTokens = listOf("java.io", "InputStream", "readText", "File(", "ContentResolver", "currentTimeMillis")

    private val wiringTokens = listOf("RunEngine", "ContextAssembler", "persistContract", "StateSummary", "RiskMatrix")

    /** G6 分工：本包不得重做 881 的门襟五维/夹到机制。 */
    private val divisionTokens = listOf(
        "enum class FlyType", "enum class InnerStyle", "enum class Tightness",
        "enum class ZipBehavior", "enum class FabricStiffness",
        "data class GarmentState(", "object GarmentChecks", "object GarmentTextChecks",
        "PinchScene", "ExposurePath",
    )

    private val redCodes = listOf(
        "G1-MIXED", "G1-SHORTS-ZIPPER", "G2-RESTRICTION-NONROOT",
        "G3-IMPOSSIBLE-EXTRACT", "G3-POSTURE-BLOCK", "G5-MUST-UNDRESS",
    )

    @Test
    fun `边界一_零IO`() {
        val text = code()
        ioTokens.forEach { tok -> assertFalse("不得出现 $tok", text.contains(tok)) }
    }

    @Test
    fun `边界二_零装配零落库`() {
        val text = code()
        wiringTokens.forEach { tok -> assertFalse("不得装配 $tok", text.contains(tok)) }
    }

    @Test
    fun `G6不重做881门襟五维且881三件仍在`() {
        val text = code()
        divisionTokens.forEach { tok -> assertFalse("不得重做 881：$tok", text.contains(tok)) }
        assertTrue("881 GarmentTypes 仍在", src("GarmentTypes.kt").contains("enum class FlyType"))
        assertTrue("881 GarmentState 仍在", src("GarmentTypes.kt").contains("data class GarmentState("))
        assertTrue("881 GarmentChecks 仍在", src("GarmentChecks.kt").contains("object GarmentChecks"))
        assertTrue("881 GarmentTextChecks 仍在", src("GarmentTextChecks.kt").contains("object GarmentTextChecks"))
    }

    @Test
    fun `边界三_变异开关生产默认恒正确且零调用`() {
        val switch = src("GarmentStateSwitch.kt")
        val defaults = listOf(
            "var enforceExclusive: Boolean = true",
            "var enforceDifficulty: Boolean = true",
            "var requireUndressFirst: Boolean = false",
            "var enforcePosture: Boolean = true",
        )
        defaults.forEach { assertFalse("开关默认值被改：$it", defaultBroken(switch, it)) }
        files.filter { it != "GarmentStateSwitch.kt" }.forEach { name ->
            assertFalse("生产路径不许调用 ablate：$name", src(name).contains("ablate("))
        }
        assertEquals("默认快照", "V1=true,V2=true,V3=false,V4=true", GarmentStateSwitch.snapshot())
    }

    @Test
    fun `计数锁_五件生产与唯一出口与六红码`() {
        assertEquals("生产 5 件", 5, files.size)
        assertEquals("line 唯一出口", 1, countOccurrences(src("GarmentStateChecks.kt"), "fun line()"))
        redCodes.forEach { code ->
            assertEquals("红码 $code 应只出现一次", 1, countOccurrences(src("GarmentStateChecks.kt"), "\"$code\""))
        }
    }

    @Test
    fun `闸自检_负例注入全被咬住`() {
        val io = stripComments("val bad = File(\"x\").readText()")
        assertTrue("IO 注入必须被咬住", ioTokens.any { io.contains(it) })

        val wiring = stripComments("val bad = RunEngine.run()")
        assertTrue("装配注入必须被咬住", wiringTokens.any { wiring.contains(it) })

        val dup = stripComments("internal enum class FlyType(val label: String)")
        assertTrue("重做 881 必须被咬住", divisionTokens.any { dup.contains(it) })

        val switchBad = stripComments("var enforceExclusive: Boolean = false")
        assertTrue("开关改默认必须被咬住", defaultBroken(switchBad, "var enforceExclusive: Boolean = true"))

        println("SOURCE-READING negative injections 4/4 caught")
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val onlyComment = stripComments("// 这里提到 RunEngine 与 java.io 只是说明\nval ok = 1")
        assertFalse("注释里的装配不算", wiringTokens.any { onlyComment.contains(it) })
        assertFalse("注释里的 IO 不算", ioTokens.any { onlyComment.contains(it) })
    }

    private fun defaultBroken(src: String, correct: String): Boolean {
        val name = correct.substringBefore(" =")
        val line = src.lines().firstOrNull { it.trim().startsWith(name) } ?: return false
        return line.trim() != correct.trim()
    }

    private fun countOccurrences(text: String, needle: String): Int {
        var n = 0
        var i = 0
        while (true) {
            i = text.indexOf(needle, i)
            if (i < 0) return n
            n += 1
            i += needle.length
        }
    }

    /** 剥 // 与 /* */（不剥字符串）。本单源码无嵌套块注释。 */
    private fun stripComments(source: String): String {
        val sb = StringBuilder()
        var i = 0
        var inBlock = false
        while (i < source.length) {
            if (!inBlock && source.startsWith("//", i)) {
                while (i < source.length && source[i] != '\n') {
                    sb.append(' ')
                    i += 1
                }
                continue
            }
            if (!inBlock && source.startsWith("/*", i)) {
                inBlock = true
                sb.append("  ")
                i += 2
                continue
            }
            if (inBlock && source.startsWith("*/", i)) {
                inBlock = false
                sb.append("  ")
                i += 2
                continue
            }
            val c = source[i]
            sb.append(if (inBlock && c != '\n') ' ' else c)
            i += 1
        }
        return sb.toString()
    }
}

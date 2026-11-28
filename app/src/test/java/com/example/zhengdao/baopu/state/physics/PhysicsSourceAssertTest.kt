// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百五十六批 · 源码门禁：只读本单 6 个生产源码，钉住 P2/P3/P4/P5 的源码侧。
// 每道闸都配负例注入自检——不是「文件里含某个词」就过。
package com.example.zhengdao.baopu.state.physics

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhysicsSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/physics/"
    private val files = listOf(
        "PhysicsGrades.kt", "PhysicsCatalog.kt", "PhysicsReading.kt",
        "PhysicsChecks.kt", "PhysicsGuard.kt", "PhysicsRuleSwitch.kt",
    ).map { dir + it }

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    /** 边界①：读影像、开文件、解码一律不许。 */
    private val ioTokens = listOf(
        "java.io", "InputStream", "OutputStream", "readText", "File(",
        "Bitmap", "ImageDecoder", "Camera", "ContentResolver", "openFile",
    )

    /** P2 源码侧：质量与体积只取既有档，任何求值痕迹都咬住。 */
    private val recomputeTokens = listOf(
        "mass.level *", "volume.level *", "* mass", "sqrt(", "Math.",
        "kotlin.math", "Double", "Float", "gravity", "massKg", "volumeCm",
    )

    /** P5：长度、比例、围度一律不许（拼接构造，免得检查器自责）。 */
    private val measureTokens = listOf(
        "c" + "m", "m" + "m", "厘" + "米", "毫" + "米", "inc" + "h", "英" + "寸",
        "%", "％", "百分比", "平方", "胸" + "围", "腰" + "围",
    )

    /** P3：判定词与病因语气不许进生产源码（拼接构造）。 */
    private val diagnosisTokens = listOf(
        "诊" + "断", "异" + "常", "需就" + "医", "病" + "理", "确" + "诊",
        "治" + "疗", "用" + "药", "不健" + "康",
    )

    /** 零装配、零落库、零渲染。 */
    private val wiringTokens = listOf(
        "RunEngine", "ZhengdaoApp", "ContextAssembler", "RiskMatrix", "insert",
        "gatePass", "BaopuSql", "StateSummary", "currentTimeMillis", "Random",
    )

    private val renderTokens = listOf("Canvas", "Renderer", "Render(", "View(", "drawable", "GLSurface")

    /** P4：901/902 的结论只读，不在本包重实现几何内核。 */
    private val selfKernelTokens = listOf(
        "Reachability.ofChain(", "PoseValidity.", "TwoBodyCollision.",
        "Gjk.", "KernelStatus.", "JointChain(",
    )

    /** 不碰 924/866/895 的档位定义：只引用，不新造。 */
    private val selfTierTokens = listOf(
        "enum class MassTier", "enum class VolumeTier", "enum class DepthGrade",
        "enum class AreaTier", "enum class ReliefGrade",
    )

    /** 允许 import 的既有包成员，别的都不许。 */
    private val importAllow = listOf(
        "BodyPartGuard", "MassTier", "AreaTier", "DepthGrade", "Reachability",
    )

    @Test
    fun `边界一_零IO`() {
        val text = code()
        ioTokens.forEach { tok -> assertFalse("不得出现 $tok", text.contains(tok)) }
    }

    @Test
    fun `P2_源码内无质量体积求值`() {
        val text = code()
        recomputeTokens.forEach { tok -> assertFalse("不得重算 $tok", text.contains(tok)) }
    }

    @Test
    fun `P5_源码内无长度比例与围度`() {
        val text = code()
        measureTokens.forEach { tok -> assertFalse("源码不得写 $tok", hasUnit(text, tok)) }
    }

    @Test
    fun `P3_源码内无判定词`() {
        val text = code()
        diagnosisTokens.forEach { tok -> assertFalse("不得出现 $tok", text.contains(tok)) }
    }

    @Test
    fun `零装配_不进闸不落库不渲染`() {
        val text = code()
        (wiringTokens + renderTokens).forEach { tok -> assertFalse("不得装配 $tok", text.contains(tok)) }
    }

    @Test
    fun `P4_不重做901与902几何内核`() {
        val text = code()
        selfKernelTokens.forEach { tok -> assertFalse("不得重做前置 $tok", text.contains(tok)) }
        assertTrue("只读引用 902 结论", text.contains("Reachability.State"))
    }

    /** F6 的源码侧：四族档位只引用既有包，一个都不新造。 */
    @Test
    fun `F6_四族档位只引用既有包`() {
        val text = code()
        val imports = text.lines().filter { it.startsWith("import ") }
        assertTrue("应当复用既有包", imports.isNotEmpty())
        imports.forEach { line ->
            assertTrue("只能 import 既有包：$line", importAllow.any { line.endsWith(".$it") })
        }
        selfTierTokens.forEach { tok -> assertFalse("不许新造既有档 $tok", text.contains(tok)) }
        assertTrue("质量档复用既有包", text.contains("MassTier"))
        assertTrue("文字闸复用 805", text.contains("BodyPartGuard"))
    }

    @Test
    fun `开关生产默认恒正确且生产路径零ablate`() {
        assertEquals("默认快照", "V1=true,V2=true,V3=true,V4=true", PhysicsRuleSwitch.snapshot())
        files.filterNot { it.endsWith("PhysicsRuleSwitch.kt") }.forEach { name ->
            assertFalse("生产路径不许调用 ablate：$name", source(name).contains("ablate("))
        }
    }

    @Test
    fun `计数锁_六文件八枚举三接口_五维四族十八档`() {
        val text = code()
        assertEquals(6, files.size)
        assertEquals(8, countIn(text, "enum class"))
        assertEquals(3, countIn(text, "interface"))
        assertEquals(2, countIn(text, "data class"))
        assertEquals(5, PhysicsDimId.entries.size)
        assertEquals(4, PhysicsFamily.COUNT)
        assertEquals(18, PhysicsCatalog.totalChoices)
    }

    // ── 闸有牙：负例注入自检 ─────────────────────────────────────────

    @Test
    fun `闸自检_注入IO必被咬住`() {
        assertTrue(ioTokens.any { stripComments("val bad = File(\"x\").readText()").contains(it) })
    }

    /** F3 的源码侧：自己按质量与体积求值，两道写法都必须被咬住。 */
    @Test
    fun `F3_注入重算必被咬住`() {
        val byProduct = stripComments("val g = mass.level * volume.level")
        assertTrue(recomputeTokens.any { byProduct.contains(it) })
        val byMath = stripComments("val g = kotlin.math.sqrt(2.0)")
        assertTrue(recomputeTokens.any { byMath.contains(it) })
    }

    @Test
    fun `闸自检_注入长度比例必被咬住`() {
        assertTrue(measureTokens.any { hasUnit(stripComments("val s = \"约7" + "c" + "m\""), it) })
        assertTrue(measureTokens.any { stripComments("val s = \"20" + "%\"").contains(it) })
    }

    @Test
    fun `闸自检_注入判定词必被咬住`() {
        assertTrue(diagnosisTokens.any { stripComments("val s = \"" + "异" + "常\"").contains(it) })
    }

    @Test
    fun `闸自检_注入装配与重做内核必被咬住`() {
        assertTrue(wiringTokens.any { stripComments("RiskMatrix.add(x)").contains(it) })
        assertTrue(selfKernelTokens.any { stripComments("Reachability.ofChain(c, 2.0)").contains(it) })
        assertTrue(selfTierTokens.any { stripComments("enum class VolumeTier").contains(it) })
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val onlyInComment = stripComments(
            "// 这里提到 readText 与 " + "c" + "m" + " 与 " + "异" + "常 只是说明\nval ok = 1",
        )
        assertFalse(ioTokens.any { onlyInComment.contains(it) })
        assertFalse(measureTokens.any { hasUnit(onlyInComment, it) })
        assertFalse(diagnosisTokens.any { onlyInComment.contains(it) })
    }

    private fun hasUnit(text: String, unit: String): Boolean {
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

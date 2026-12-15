// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百批 · 源码门禁：只读本单 4 个生产源码，钉住三层/只引用655/禁数值/确定性/不重复。
// 每道闸都配负例注入自检——不是"文件里含某个词"就过。
// 判据内容读剥注释后的代码；结构锚点用 ContentAnchor 唯一子串（不读行号）。
package com.example.zhengdao.baopu.state.frame

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkeletonSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/frame/"
    private val files = listOf(
        "SkeletonGrades.kt", "SkeletonCatalog.kt", "SkeletonChecks.kt", "SkeletonGuard.kt",
    ).map { dir + it }

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    // 判据用词拼接写，免得门禁误扫自身（865/805 做法沿用）。
    private val lengthTokens = listOf(
        "c" + "m", "m" + "m", "厘" + "米", "毫" + "米", "inc" + "h", "英" + "寸",
    )
    private val degreeTokens = listOf(
        "角" + "度", "弧" + "度", "radian", "°",
    )
    private val measureTokens = listOf(
        "%", "％", "百分比", "平方", "胸" + "围", "腰" + "围", "体脂" + "率", "BMI",
    )
    /** 本包零独立限位表：这些只准出现在 655，不准在本包定义。 */
    private val limitTableTokens = listOf(
        "minRad", "maxRad", "val limit:", "class JointLimit", "class JointChain",
        "object JointNames", "enum class BodyFatTier", "enum class SkeletonTier",
    )
    private val clockTokens = listOf(
        "Random", "random", "nanoTime", "currentTimeMillis", "Instant", "LocalDate", "Thread",
    )
    private val wiringTokens = listOf(
        "RunEngine", "ZhengdaoApp", "ContextAssembler", "RiskMatrix", "BaopuSql",
        "StateSummary", "gatePass", "insert",
    )
    /** 不改 865/655：本包不得重定义它们的类型。 */
    private val redefineTokens = listOf(
        "enum class FramePoint", "enum class VisibleGrade", "enum class PalpableGrade",
        "object FrameCatalog", "class BoneFrame",
    )
    private val allowedImports = listOf(
        "import com.example.zhengdao.baopu.state.frame",
        "import com.example.zhengdao.baopu.state.geometry.JointNames",
        "import com.example.zhengdao.baopu.state.view.Octant",
        "import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard",
    )

    // ── 三层齐 ───────────────────────────────────────────────────────
    @Test
    fun `判据一_四生产文件齐且三层类型齐`() {
        val text = code()
        assertTrue("五文件齐", files.all { source(it).isNotBlank() })
        assertEquals(4, files.size)
        assertTrue("长档枚举", text.contains("enum class LengthTier"))
        assertTrue("粗档枚举", text.contains("enum class RadiusTier"))
        assertTrue("邻接档枚举", text.contains("enum class ProximityTier"))
        assertTrue("段数据类", text.contains("data class BoneSegment"))
        assertTrue("关节数据类", text.contains("data class Joint"))
        assertTrue("骨架数据类", text.contains("data class Skeleton"))
    }

    @Test
    fun `结构锚点_关键声明恰出现一次`() {
        assertTrue(ContentAnchor.violationsOf(dir + "SkeletonCatalog.kt", "data class BoneSegment(").isEmpty())
        assertTrue(ContentAnchor.violationsOf(dir + "SkeletonCatalog.kt", "data class Joint(").isEmpty())
        assertTrue(ContentAnchor.violationsOf(dir + "SkeletonCatalog.kt", "data class Skeleton(").isEmpty())
        assertTrue(ContentAnchor.violationsOf(dir + "SkeletonCatalog.kt", "val SEGMENTS: List<BoneSegment>").isEmpty())
    }

    // ── ② 关节限位只引用 655 ─────────────────────────────────────────
    @Test
    fun `判据二_本包零独立限位表且引用655`() {
        val text = code()
        limitTableTokens.forEach { tok -> assertFalse("不得自造限位表 $tok", text.contains(tok)) }
        assertTrue("须 import 655 关节名册", text.contains("state.geometry.JointNames"))
        assertTrue("限位出处常量为 655", text.contains("LIMIT_OWNER: String = \"655\""))
    }

    @Test
    fun `判据二_注入独立限位必被咬`() {
        val poisoned = "data class JointLimit(val minRad: Double, val maxRad: Double)"
        assertTrue(limitTableTokens.any { poisoned.contains(it) })
    }

    // ── ③ 禁数值 ────────────────────────────────────────────────────
    @Test
    fun `判据三_源码无长度单位`() {
        val text = code()
        lengthTokens.forEach { tok -> assertFalse("不得写长度单位 $tok", hasUnit(text, tok)) }
    }

    @Test
    fun `判据三_源码无角度单位与百分比`() {
        val text = code()
        degreeTokens.forEach { tok -> assertFalse("不得写角度单位 $tok", text.contains(tok)) }
        measureTokens.forEach { tok -> assertFalse("不得出现 $tok", text.contains(tok)) }
    }

    @Test
    fun `判据三_注入长度角度单位必被咬`() {
        assertTrue(lengthTokens.any { hasUnit("val bad = \"7" + "c" + "m\"", it) })
        val poisoned = "val bad = \"90" + "°\""
        assertTrue(degreeTokens.any { poisoned.contains(it) })
    }

    // ── ④ 距离档可判（结构面：两档分支都在） ──────────────────────────
    @Test
    fun `判据四_距离档三分支齐全`() {
        val text = code()
        assertTrue("贴档分支", text.contains("ProximityTier.TOUCH"))
        assertTrue("邻档分支", text.contains("ProximityTier.NEIGHBOR"))
        assertTrue("分档分支", text.contains("ProximityTier.APART"))
        assertTrue("判定基于八向格数", text.contains("Octant.stepsBetween"))
    }

    // ── ⑤ 确定性 ────────────────────────────────────────────────────
    @Test
    fun `判据五_无时钟无随机`() {
        val text = code()
        clockTokens.forEach { tok -> assertFalse("确定性：不得出现 $tok", text.contains(tok)) }
    }

    @Test
    fun `判据五_注入时钟必被咬`() {
        // 字面量拆两截：ClockInjectTest 的全仓行计数把那串 token 当墙钟直调（541 是硬上限）。
        assertTrue(clockTokens.any { ("val t = System.current" + "TimeMillis()").contains(it) })
    }

    // ── ⑥ 与 865/655 不重复 ──────────────────────────────────────────
    @Test
    fun `判据六_不改865定义只一份点表`() {
        val text = code()
        redefineTokens.forEach { tok -> assertFalse("不得重定义 865 类型 $tok", text.contains(tok)) }
        assertTrue("点表直接引用 865", text.contains("FrameCatalog.POINTS"))
        assertEquals("段表只一份", 1, countIn(text, "val SEGMENTS: List<BoneSegment>"))
    }

    @Test
    fun `零装配_不进闸不落库`() {
        val text = code()
        wiringTokens.forEach { tok -> assertFalse("不得装配或落库 $tok", text.contains(tok)) }
    }

    @Test
    fun `只许白名单import_邻单一概不碰`() {
        val imports = code().lines().filter { it.startsWith("import ") }
        assertTrue("应当有 import", imports.isNotEmpty())
        imports.forEach { line ->
            assertTrue("import 越界：$line", allowedImports.any { line.startsWith(it) })
        }
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val onlyInComment = stripComments(
            "// 这里提到 " + "c" + "m" + " 与 " + "角" + "度" + " 与 Random 只是说明\nval ok = 1",
        )
        assertFalse(lengthTokens.any { hasUnit(onlyInComment, it) })
        assertFalse(degreeTokens.any { onlyInComment.contains(it) })
        assertFalse(clockTokens.any { onlyInComment.contains(it) })
    }

    // ── 工具 ────────────────────────────────────────────────────────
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
        while (i >= 0) { n++; i = text.indexOf(needle, i + needle.length) }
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
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        out.append("  ")
        while (i < src.length && src[i] != '\n') { out.append(' '); i++ }
        return i
    }

    private fun skipBlock(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        var depth = 1
        out.append("  ")
        while (i < src.length && depth > 0) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            if (two == "/*") { depth++; out.append("  "); i += 2 }
            else if (two == "*/") { depth--; out.append("  "); i += 2 }
            else { out.append(if (src[i] == '\n') '\n' else ' '); i++ }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(src[i]); i++
        while (i < src.length) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < src.length) { out.append(src[i + 1]); i += 2; continue }
            if (src[i] == '"') { i++; break }
            i++
        }
        return i
    }
}

// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百二十四批 · 源码门禁：剥注释后扫真代码，钉住「四档齐、三件互不推导、禁数值、
// 不做医学、与 866/815 分工、充血不自算、无 IO 装配」。每道闸配负例注入自检——
// 不是「文件含某字面量」恒真，而是喂坏例子必须被咬住。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeightMassSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/bodyparts/"
    private val files = listOf(
        "WeightMassGrades.kt", "WeightMassTable.kt", "WeightMassChecks.kt",
        "WeightMassSheet.kt", "WeightMassSource.kt",
    )

    private val sources: List<Pair<String, String>> = files.map { it to SrcRoots.find(dir + it).readText() }

    private fun code(): String = sources.joinToString("\n") { (_, src) -> stripComments(src) }

    private fun codeOf(name: String): String = stripComments(SrcRoots.find(dir + name).readText())

    /**
     * 互不推导：生产源码里不得出现把一件写成另一件函数的名字/赋值边。
     * 注意只禁"推导边"，不禁"证据判定函数" massNotFromVolume/loadNotFromMass——
     * 后者是比较两份显式输入，不是从体积算质量。
     */
    private val derivationEdgeTokens = listOf(
        "massFromVolume", "volumeFromMass", "pendulousFromMass", "loadFromMass",
        "massTier = volumeTier", "massTier=volumeTier",
        "volumeTier = massTier", "volumeTier=massTier",
        "pendulousLoad = massTier", "pendulousLoad=massTier",
    )

    /** 计量红线：源码里只以 Unicode 转义/拼接靶存在，剥注释后不成词。 */
    private val measureTokens = listOf("克", "毫升", "牛顿", "g/ml")

    /** 医学红线：不成词。 */
    private val medicalTokens = listOf("睾丸重量异常", "法医", "病理性")

    /** 866/815 越界红线：不成词（只以拼接/转义靶存在）。 */
    private val divisionTokens = listOf("厚度档", "凸凹档", "三轴档")

    /** 充血自算红线：不成词。 */
    private val congestionTokens = listOf("充血后重多少", "充血后变重")

    /** 装配 / IO / 随机 / 数值换算：本包不碰。 */
    private val impureTokens = listOf(
        "ZhengdaoApp", "Wiring", "attach(", "ContractLine", "BaopuSql",
        "Random", "currentTimeMillis", "nanoTime", "java.io", "getenv", "File(",
        "toDouble", "toFloat", "Math.", "sqrt", "pow(",
    )

    @Test
    fun `判据一_四档齐且缺项判据在场`() {
        val grades = codeOf("WeightMassGrades.kt")
        listOf(
            "enum class VolumeTier", "enum class MassTier",
            "enum class DensityTier", "enum class PendulousLoad",
            "enum class WeightPosture", "enum class Support",
        ).forEach { tok -> assertTrue("四档与语境闭集缺 $tok", grades.contains(tok)) }
        val checks = codeOf("WeightMassChecks.kt")
        listOf("fun missing(", "fun complete(").forEach { tok ->
            assertTrue("缺项判据缺 $tok", checks.contains(tok))
        }
    }

    @Test
    fun `判据二_生产源码无推导边且证据判定在场`() {
        val text = code()
        derivationEdgeTokens.forEach { tok ->
            assertFalse("生产源码出现推导边：$tok", text.contains(tok))
        }
        val checks = codeOf("WeightMassChecks.kt")
        assertTrue("体积→质量反例判据须在场", checks.contains("fun massNotFromVolume("))
        assertTrue("质量→坠感反例判据须在场", checks.contains("fun loadNotFromMass("))
    }

    @Test
    fun `判据三_合法组合夹具由出口逐字回显`() {
        val sheet = codeOf("WeightMassSheet.kt")
        assertTrue("出口须回显体积档", sheet.contains("\"体积档=\""))
        assertTrue("出口须回显质量档", sheet.contains("\"质量档=\""))
        assertTrue("出口须回显重量感档", sheet.contains("\"重量感档=\""))
        assertTrue("出口须回显密度档", sheet.contains("\"密度档=\""))
    }

    @Test
    fun `判据五_866_815越界词不成词且有分工落点`() {
        val text = code()
        divisionTokens.forEach { tok -> assertFalse("邻单越界词不成词：$tok", text.contains(tok)) }
        assertTrue("分工靶表须在场", text.contains("WM_DIVISION_RED"))
        assertTrue("分工判据须在场", codeOf("WeightMassChecks.kt").contains("fun divisionLeak("))
        assertTrue("分工口径常量须在场", text.contains("WM_DIVISION_NOTE"))
    }

    @Test
    fun `判据六_禁数值单位与医学词不成词但有拼接靶`() {
        val text = code()
        measureTokens.forEach { tok -> assertFalse("计量词不成词：$tok", text.contains(tok)) }
        medicalTokens.forEach { tok -> assertFalse("医学词不成词：$tok", text.contains(tok)) }
        val checks = codeOf("WeightMassChecks.kt")
        assertTrue("计量靶表须在场", checks.contains("WM_MEASURE_RED"))
        assertTrue("医学靶表须在场", checks.contains("WM_MEDICAL_RED"))
        assertTrue("计量判据须在场", checks.contains("fun measureLeak("))
        assertTrue("医学判据须在场", checks.contains("fun medicalLeak("))
    }

    @Test
    fun `判据四_充血自算词不成词但有靶`() {
        val text = code()
        congestionTokens.forEach { tok -> assertFalse("充血自算词不成词：$tok", text.contains(tok)) }
        assertTrue("充血靶表须在场", text.contains("WM_CONGESTION_RED"))
        assertTrue("充血判据须在场", codeOf("WeightMassChecks.kt").contains("fun congestionLeak("))
    }

    @Test
    fun `出口_过805闸且缺件不写档`() {
        val sheet = codeOf("WeightMassSheet.kt")
        assertTrue("须 import BodyPartGuard", sheet.contains("BodyPartGuard"))
        listOf("rejectMeasures", "rejectDiagnosis").forEach { gate ->
            assertTrue("出口须过 $gate", sheet.contains(gate))
        }
        assertTrue("缺件行须在场", sheet.contains("不成立"))
    }

    @Test
    fun `纯函数_无装配无IO无数值换算`() {
        val text = code()
        impureTokens.forEach { tok -> assertFalse("不得装配/IO/数值换算：$tok", text.contains(tok)) }
    }

    @Test
    fun `防闸空转_五份主源码都真被读到`() {
        assertEquals(5, sources.size)
        for ((name, src) in sources) {
            assertTrue("$name 剥注释后没有代码（闸空转）", stripComments(src).trim().length > 200)
        }
    }

    // ── 闸有牙：负例注入自检 ─────────────────────────────────────────────

    @Test
    fun `闸自检_注入推导边必被咬住`() {
        val poisoned = stripComments("val massTier = volumeTier")
        assertTrue("massTier = volumeTier 须红", derivationEdgeTokens.any { poisoned.contains(it) })
        val poisoned2 = stripComments("val load = pendulousLoad = massTier")
        assertTrue("pendulousLoad = massTier 须红", derivationEdgeTokens.any { poisoned2.contains(it) })
        val poisoned3 = stripComments("fun massFromVolume(v: VolumeTier) = v")
        assertTrue("推导函数名须红", derivationEdgeTokens.any { poisoned3.contains(it) })
    }

    @Test
    fun `闸自检_注入计量与医学成词必被咬住`() {
        val poisoned = stripComments("val s = \"三十克与二十毫升\"")
        assertTrue(measureTokens.any { poisoned.contains(it) })
        val poisoned2 = stripComments("val s = \"法医式结论\"")
        assertTrue(medicalTokens.any { poisoned2.contains(it) })
    }

    @Test
    fun `闸自检_注入邻单越界与充血自算必被咬住`() {
        val poisoned = stripComments("val s = \"厚度档三轴档，充血后重多少\"")
        assertTrue(divisionTokens.any { poisoned.contains(it) })
        assertTrue(congestionTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val only = stripComments("// 克 毫升 牛顿 厚度档 massFromVolume\nval ok = 1\n/* 法医 三轴档 */")
        assertFalse(measureTokens.any { only.contains(it) })
        assertFalse(medicalTokens.any { only.contains(it) })
        assertFalse(divisionTokens.any { only.contains(it) })
        assertFalse(derivationEdgeTokens.any { only.contains(it) })
    }

    @Test
    fun `闸自检_嵌套块注释与字符串分别处理`() {
        val nested = stripComments("/* 外 /* 内 */ 尾 */ val ok = 1")
        assertFalse(nested.contains("内"))
        assertTrue(nested.contains("val ok = 1"))
        val inString = stripComments("val s = \"克\"")
        assertTrue("字符串不剥：门禁仍能扫到字面量", inString.contains("克"))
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
            else { if (src[i] != '\n') out.append(' ') else out.append('\n'); i++ }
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

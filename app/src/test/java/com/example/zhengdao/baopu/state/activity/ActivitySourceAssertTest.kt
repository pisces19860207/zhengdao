// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百一十一批 · 源码门禁：剥注释后扫真代码，钉住"五档齐、派生带依据、14 码、
// 红线词只以拼接靶存在、无次数、无医学/建议/人格、无 IO/装配/自算"。
// 每道闸配负例注入自检——不是"文件含字面量"恒真。
package com.example.zhengdao.baopu.state.activity

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivitySourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/activity/"
    private val files = listOf(
        "ActivityGrades.kt", "ActivityTable.kt", "ActivityChecks.kt",
        "ActivitySheet.kt", "ActivitySource.kt",
    )

    private val sources: List<Pair<String, String>> = files.map { it to SrcRoots.find(dir + it).readText() }

    private fun code(): String = sources.joinToString("\n") { (_, src) -> stripComments(src) }

    private fun codeOf(name: String): String = stripComments(SrcRoots.find(dir + name).readText())

    /** 五类红线：剥注释后不得成词（源码里只以拼接靶表存在）。 */
    private val moralizeTokens = listOf("越多越强", "越少越纯", "越多越脏", "越少越冷淡")
    private val medicalTokens = listOf("前列腺炎", "性功能减退", "激素", "就医", "吃药", "去医院", "建议服用", "体育锻炼")
    private val personalityTokens = listOf("滥交", "纵欲", "道德败坏", "人品")
    private val countTokens = listOf("每周三次", "每周两次", "每周几次", "一天几次", "每月几次")
    private val scrotumTokens = listOf("因频率而垂度", "频率导致阴囊垂", "活动多所以垂度")
    private val coupleTokens = listOf("频率高所以欲望强", "活动少所以没欲望", "次数多则性欲旺")
    private val disposalTokens = listOf("涂药", "缝合", "包扎")
    private val allRed = moralizeTokens + medicalTokens + personalityTokens + countTokens +
        scrotumTokens + coupleTokens + disposalTokens

    /** 装配/IO/随机/自算/次数：本包不碰。 */
    private val impureTokens = listOf(
        "ZhengdaoApp", "Wiring", "attach(", "ContractLine", "BaopuSql",
        "Random", "currentTimeMillis", "nanoTime", "java.io", "getenv", "File(",
        "toDouble", "toFloat", "Math.", "sqrt", "pow(",
    )

    @Test
    fun `判据一_五档源码齐且构造期require`() {
        val g = codeOf("ActivityGrades.kt")
        listOf("ALMOST_ZERO", "RARE", "OCCASIONAL", "REGULAR", "FREQUENT", "require", "COUNT").forEach { tok ->
            assertTrue("五档源码缺 $tok", g.contains(tok))
        }
        assertTrue("档位序校验须在场", g.contains("(0..LAST).toList()"))
    }

    @Test
    fun `判据二_道德化医学人格次数词在源码不成词但有拼接靶`() {
        val text = code()
        allRed.forEach { tok -> assertFalse("红线词不得成词：$tok", text.contains(tok)) }
        val table = codeOf("ActivityTable.kt")
        listOf("MORALIZE_RED", "MEDICAL_RED", "ADVICE_RED", "PERSONALITY_RED", "FREQ_COUNT_RED").forEach { tok ->
            assertTrue("靶表须在场：$tok", table.contains(tok))
        }
    }

    @Test
    fun `判据三四五_派生八项敏感度双方向阴囊弱相关在场`() {
        val t = codeOf("ActivityTable.kt")
        listOf("DERIVATIONS", "BIDIRECTIONAL", "SUBZONE_ROWS", "SCROTUM_ROW", "residueClean").forEach { tok ->
            assertTrue("缺 $tok", t.contains(tok))
        }
        val checks = codeOf("ActivityChecks.kt")
        listOf("derivationsHaveBasis", "sensitivityBothDirections", "subzoneCoverage",
            "glansAboveShaft", "residueCleanPresent", "frenulumPhenomenonOnly", "scrotumWeak").forEach { tok ->
            assertTrue("判据函数缺 $tok", checks.contains(tok))
        }
    }

    @Test
    fun `判据补_907分离与子区判据函数源码在场`() {
        val checks = codeOf("ActivityChecks.kt")
        assertTrue("分离判据须在场", checks.contains("separationOk"))
        assertTrue("欲望联动靶须在场", codeOf("ActivityTable.kt").contains("LIBIDO_COUPLE_RED"))
        assertTrue("阴囊弱相关档为0", code().contains("changeTier = 0"))
    }

    @Test
    fun `接线_出口与门面只转发真读单例`() {
        val sim = stripComments(SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt").readText())
        val start = sim.indexOf("fun activityFrequency()")
        assertTrue("SimStep 须有只读出口", start >= 0)
        val body = sim.substring(start, minOf(sim.length, start + 160))
        assertTrue("出口须真读 ACTIVITY_READ", body.contains("ACTIVITY_READ"))
        assertFalse("出口不许自拼视图", body.contains("ActivityView("))
        val wm = stripComments(SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt").readText())
        val ws = wm.indexOf("fun activityFrequency()")
        assertTrue("门面须有口", ws >= 0)
        assertTrue("门面须转 SimStep", wm.substring(ws, minOf(wm.length, ws + 160)).contains("SimStep.activityFrequency()"))
    }

    @Test
    fun `出口_过805三闸且无次数无建议`() {
        val sheet = codeOf("ActivitySheet.kt")
        assertTrue("须 import BodyPartGuard", sheet.contains("BodyPartGuard"))
        listOf("rejectMeasures", "rejectDiagnosis", "rejectAbsoluteColor").forEach { gate ->
            assertTrue("出口须过 $gate", sheet.contains(gate))
        }
        assertFalse("出口不得成词每周几次", code().contains("每周几次"))
    }

    @Test
    fun `边界_零IO零装配零自算`() {
        val text = code()
        impureTokens.forEach { tok -> assertFalse("不得装配/IO/自算：$tok", text.contains(tok)) }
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
    fun `闸自检_五类红线注入成词必被咬住`() {
        val poisoned = stripComments("val s = \"越多越强 前列腺炎 滥交 每周三次 因频率而垂度\"")
        assertTrue(moralizeTokens.any { poisoned.contains(it) })
        assertTrue(medicalTokens.any { poisoned.contains(it) })
        assertTrue(personalityTokens.any { poisoned.contains(it) })
        assertTrue(countTokens.any { poisoned.contains(it) })
        assertTrue(scrotumTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val only = stripComments("// 越多越强 就医 滥交\nval ok = 1\n/* 每周三次 */")
        assertFalse(moralizeTokens.any { only.contains(it) })
        assertFalse(medicalTokens.any { only.contains(it) })
        assertFalse(countTokens.any { only.contains(it) })
    }

    @Test
    fun `闸自检_嵌套块注释与字符串分别处理`() {
        val nested = stripComments("/* 外 /* 内 */ 尾 */ val ok = 1")
        assertFalse(nested.contains("内"))
        assertTrue(nested.contains("val ok = 1"))
        val inString = stripComments("val s = \"越多越强\"")
        assertTrue("字符串不剥：门禁仍能扫到字面量", inString.contains("越多越强"))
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
        while (i < len(src)) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < len(src)) { out.append(src[i + 1]); i += 2; continue }
            if (src[i] == '"') { i++; break }
            i++
        }
        return i
    }

    private fun len(s: String): Int = s.length
}

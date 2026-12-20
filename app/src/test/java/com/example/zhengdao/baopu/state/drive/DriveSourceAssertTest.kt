// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百二十六批 · 源码门禁：剥注释后扫真代码，钉住
// 「档位闭集齐、红线词只以拼接靶存在、四型分开、不做医学、零 IO/装配/自算、顶层全 internal」。
// 每道闸配负例注入自检——不是「文件含字面量」恒真。
package com.example.zhengdao.baopu.state.drive

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/drive/"
    private val files = listOf(
        "DriveSource.kt", "DriveGrades.kt", "DriveTable.kt", "DriveGuard.kt",
        "DriveEvent.kt", "DriveSheet.kt", "DriveChecks.kt",
    )

    private val sources: List<Pair<String, String>> = files.map { it to SrcRoots.find(dir + it).readText() }

    private fun code(): String = sources.joinToString("\n") { (_, src) -> stripComments(src) }

    private fun codeOf(name: String): String = stripComments(SrcRoots.find(dir + name).readText())

    /** 红线全集（运行时拼接值，源码里不得成词）。 */
    private val allRed: List<String> =
        LIBIDO_COUNT_RED + DESIRE_ABILITY_RED + ABSTINENCE_CAUSE_RED + LABEL_JUDGEMENT_RED +
            OVERSTATE_RED + SEEP_CAUSAL_RED + LEAK_MERGE_RED + HOURLY_RED + ADVICE_RED +
            MEDICAL_RED + RETROGRADE_JUDGE_RED + RECURRENCE_TOKENS

    /** 装配/IO/随机/自算：本包不碰。 */
    private val impureTokens = listOf(
        "ZhengdaoApp", "Wiring", "attach(", "ContractLine", "BaopuSql",
        "Random", "currentTimeMillis", "nanoTime", "java.io", "getenv", "File(",
        "toDouble", "toFloat", "Math.", "sqrt", "pow(", "println",
        "android.", "androidx.", "R.string", "Context",
    )

    private fun stripComments(text: String): String {
        val noBlock = text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    @Test
    fun `档位闭集源码齐_性欲五档_波动三_驱动七_compulsivity四_梦遗四加七_四型_渗漏两档`() {
        val text = code()
        listOf(
            "enum class DriveTier", "enum class DriveVar", "enum class DriveFactor",
            "enum class CompulsivityTier", "enum class CompulsivityCost",
            "enum class NocturnalFreq", "enum class NocturnalTrigger",
            "enum class InvoluntaryKind", "enum class SeepageAmount", "enum class SeepageTrigger",
            "enum class EvidenceLevel", "enum class DesireAbilityBand", "enum class DriveFindingLevel",
        ).forEach { tok -> assertTrue("缺 $tok", text.contains(tok)) }
        val g = codeOf("DriveGrades.kt")
        listOf("(0..LAST).toList()", "require", "COUNT", "requiresCost", "MAX_LEVEL").forEach { tok ->
            assertTrue("闭集校验缺 $tok", g.contains(tok))
        }
    }

    @Test
    fun `判据字段名在场_libidoTier不当次数_实际次数分列`() {
        val e = codeOf("DriveEvent.kt")
        listOf(
            "val libidoTier", "val libidoVar", "val actualCount", "val compulsivity",
            "val compulsivityCosts", "val nocturnalFreq", "val nocturnalTriggers",
            "val nocturnalAmount", "val emittedWithin24h", "val involuntaryKind",
            "val seepAmount", "val seepTriggers", "val refractory", "val countDerivedFromLibido",
        ).forEach { tok -> assertTrue("字段缺 $tok", e.contains(tok)) }
        val checks = codeOf("DriveChecks.kt")
        listOf(
            "fun libidoSeparate", "fun desireAbility(", "fun desireAbilityFinding",
            "fun compulsivityCost", "fun compulsivityNoLabel", "fun nocturnalCoverage",
            "fun nocturnalTriggersCheck", "fun abstinenceCauseCheck", "fun nocturnalVsVolume",
            "fun medicalFree", "fun hourlyFree", "fun adviceFree", "fun fourTypesSeparate",
            "fun seepageChecks", "fun retrogradeFinding", "fun postEjacFinding",
            "fun tableSelfCheck",
        ).forEach { tok -> assertTrue("判据函数缺 $tok", checks.contains(tok)) }
    }

    @Test
    fun `红线词在源码不成词_但拼接靶表在场`() {
        val text = code()
        assertTrue("红线全集不许为空", allRed.size >= 60)
        allRed.forEach { tok -> assertFalse("红线词剥注释后不得成词：$tok", text.contains(tok)) }
        val table = codeOf("DriveTable.kt")
        listOf(
            "LIBIDO_COUNT_RED", "DESIRE_ABILITY_RED", "ABSTINENCE_CAUSE_RED", "LABEL_JUDGEMENT_RED",
            "OVERSTATE_RED", "SEEP_CAUSAL_RED", "LEAK_MERGE_RED", "HOURLY_RED", "ADVICE_RED",
            "MEDICAL_RED", "RETROGRADE_JUDGE_RED", "RECURRENCE_TOKENS",
        ).forEach { tok -> assertTrue("靶表须在场：$tok", table.contains(tok)) }
        listOf("DRIVERS", "NOCTURNAL_TRIGGER_SPECS", "SEEP_TRIGGER_SPECS", "INVOLUNTARY_SPECS", "COMPULSIVITY_ROWS").forEach { tok ->
            assertTrue("表缺 $tok", table.contains(tok))
        }
    }

    @Test
    fun `来源与边界引用在场_不改825与784_无第二套不应期与排量`() {
        val s = codeOf("DriveSource.kt")
        listOf(
            "00-00-男性-生理总纲.txt:67-68", "907", "911", "957", "825", "784", "1419",
            "pending:803", "CSBD", "个体差异大",
        ).forEach { tok -> assertTrue("来源/边界引用缺 $tok", s.contains(tok)) }
        val text = code()
        assertFalse("不得重立 RefractoryTier", text.contains("enum class RefractoryTier"))
        assertFalse("不得重立 VolumeGrade", text.contains("enum class VolumeGrade"))
        assertFalse("本包不碰 784 高潮判定", text.contains("Climax"))
        assertTrue("不应期档只读 import", codeOf("DriveEvent.kt").contains("RefractoryTier"))
        assertTrue("排量档只读 import", codeOf("DriveEvent.kt").contains("VolumeGrade"))
        assertTrue("实际次数只读 import 911", codeOf("DriveEvent.kt").contains("ActivityFreq"))
    }

    @Test
    fun `出口_过805三闸且本包闸_只读单例`() {
        val sheet = codeOf("DriveSheet.kt")
        assertTrue("须 import BodyPartGuard", sheet.contains("BodyPartGuard"))
        listOf("rejectMeasures", "rejectDiagnosis", "rejectAbsoluteColor", "DriveGuard.rejectCommon").forEach { gate ->
            assertTrue("出口须过 $gate", sheet.contains(gate))
        }
        assertTrue("只读快照须为 val", sheet.contains("internal val DRIVE_READ: DriveView = DriveView("))
        val checks = codeOf("DriveChecks.kt")
        assertTrue("出口经 sceneLine", checks.contains("DriveSheet.render"))
    }

    @Test
    fun `顶层全internal_公开面零变化`() {
        val text = code()
        val topLevel = Regex("^(?:class|object|data class|enum class|val|const val|fun|interface|sealed|abstract)\\b")
        val leaked = text.lines().filter { topLevel.containsMatchIn(it) }
        assertTrue("顶层声明漏成公开：" + leaked.joinToString("；"), leaked.isEmpty())
        assertTrue("internal 顶层声明须在场", text.lines().count { it.startsWith("internal ") } >= 30)
    }

    @Test
    fun `边界_零IO零装配零自算零时钟`() {
        val text = code()
        impureTokens.forEach { tok -> assertFalse("不得装配/IO/自算：$tok", text.contains(tok)) }
    }

    @Test
    fun `防闸空转_七份主源码都真被读到`() {
        assertEquals(7, sources.size)
        for ((name, src) in sources) {
            assertTrue("$name 剥注释后没有代码（闸空转）", stripComments(src).trim().length > 200)
        }
    }

    // ── 闸有牙：负例注入自检 ─────────────────────────────────────────────

    @Test
    fun `闸自检_红线注入成词必被咬住`() {
        val poisoned = stripComments("val s = \"性欲档就是次数 禁欲越久越容易遗精 漏精 每小时 建议 诊断\"")
        assertTrue(allRed.any { poisoned.contains(it) })
        assertTrue(LIBIDO_COUNT_RED.any { poisoned.contains(it) })
        assertTrue(ABSTINENCE_CAUSE_RED.any { poisoned.contains(it) })
        assertTrue(LEAK_MERGE_RED.any { poisoned.contains(it) })
        assertTrue(HOURLY_RED.any { poisoned.contains(it) })
        assertTrue(ADVICE_RED.any { poisoned.contains(it) })
        assertTrue(MEDICAL_RED.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val only = stripComments("// 性欲档就是次数 漏精 每小时 诊断\nval ok = 1\n/* 禁欲越久越容易遗精 */")
        assertFalse(allRed.any { only.contains(it) })
        assertFalse(impureTokens.any { only.contains(it) })
    }

    @Test
    fun `闸自检_公开顶层与杂质词注入都会被抓`() {
        val pub = stripComments("class Leak\nfun leak() = 1")
        val topLevel = Regex("^(?:class|object|data class|enum class|val|const val|fun|interface|sealed|abstract)\\b")
        assertTrue(pub.lines().any { topLevel.containsMatchIn(it.trim()) })
        val dirty = stripComments("val r = Random().nextInt()")
        assertTrue(impureTokens.any { dirty.contains(it) })
    }
}
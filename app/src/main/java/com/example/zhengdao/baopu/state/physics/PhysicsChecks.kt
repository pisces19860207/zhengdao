// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百五十六批 · 判据：纯函数，只回答「这张物理单自洽吗」。
// P1 四档齐 · P2 不重算质量体积（源码门禁另钉）· P3 不写病因 ·
// P4 不绕过 901/902 前置（形变致不可达必须出红）· P5 禁数值。
// 不下医学结论、不进闸、不落库、不接渲染（源码门禁钉）。
package com.example.zhengdao.baopu.state.physics

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard
import com.example.zhengdao.baopu.state.geometry.Reachability

/** 三态判定。[severity] 越大越严，取最严时用它，不依赖枚举声明次序。 */
internal enum class PhysVerdict(val label: String, val severity: Int) {
    PASS("通过", 0),
    HINT("提示", 1),
    DENY("红", 2),
    ;

    companion object {
        fun worst(a: PhysVerdict, b: PhysVerdict): PhysVerdict =
            if (a.severity >= b.severity) a else b
    }
}

/** 一条结论。理由同样过 805 的两道闸：本包只写形态，不给尺寸与判定词。 */
internal data class PhysFinding(
    val verdict: PhysVerdict,
    val code: String,
    val why: String,
    val source: String = PHYSICS_SOURCE,
    val asOf: String = PHYSICS_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码：无来源" }
        require(why.isNotBlank()) { "结论缺理由：无来源" }
        BodyPartGuard.rejectMeasures(why)
        BodyPartGuard.rejectDiagnosis(why)
    }

    fun line(): String =
        "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
}

/** 判据集合。全部纯函数：同一张单跑两遍，结论逐字一致。 */
internal object PhysicsChecks {

    /** P1：四族齐。表由 [PhysicsCatalog] 唯一真相查，删档与档序断裂都在这里出账。 */
    fun completeness(
        sheet: PhysicsSheet,
        grades: Map<PhysicsFamily, List<PhysicsGrade>> = PhysicsCatalog.GRADES,
    ): PhysFinding {
        if (!PhysicsRuleSwitch.enforceCoverage) {
            return PhysFinding(PhysVerdict.PASS, "PHYS-COMPLETE-BYPASS", sheet.roleId + "：覆盖检查未启用")
        }
        val issues = PhysicsCatalog.coverageIssues(grades)
        return if (issues.isEmpty()) {
            PhysFinding(
                PhysVerdict.PASS, "PHYS-COMPLETE",
                sheet.roleId + "：四族齐——惯性 " + PhysicsCatalog.grades(PhysicsFamily.INERTIA).size +
                    "／形变 " + PhysicsCatalog.grades(PhysicsFamily.DEFORM).size +
                    "／支撑 " + PhysicsCatalog.grades(PhysicsFamily.LOAD).size +
                    "／形态 " + PhysicsCatalog.grades(PhysicsFamily.FORM).size + " 档",
            )
        } else {
            val first = issues.first()
            val code = if (first.startsWith("PHYS-")) first.substringBefore(":") else "PHYS-MISSING-TIER"
            PhysFinding(PhysVerdict.DENY, code, sheet.roleId + "：" + issues.joinToString("；"))
        }
    }

    /** P2 的文本侧：只在说明里宣告「自己算过」也算越界；真正的源码侧由门禁钉。 */
    fun noRecompute(sheet: PhysicsSheet): PhysFinding {
        val hits = PhysicsGuard.recomputeHits(sheet.note)
        return if (hits.isEmpty()) {
            PhysFinding(PhysVerdict.PASS, "PHYS-NO-RECOMPUTE", sheet.roleId + "：只取既有档，说明里没有重算宣告")
        } else {
            PhysFinding(
                PhysVerdict.DENY, "PHYS-RECOMPUTE",
                sheet.roleId + "：说明里出现 " + hits.size + " 处重算语气——质量与体积只许取既有档",
            )
        }
    }

    /** P3：弯曲与扭转只写形态。病因语气与判定词都不许混进说明。 */
    fun formOnly(sheet: PhysicsSheet): PhysFinding {
        if (!PhysicsRuleSwitch.enforceFormOnly) {
            return PhysFinding(PhysVerdict.PASS, "PHYS-FORM-BYPASS", sheet.roleId + "：形态词检查未启用")
        }
        val cause = PhysicsGuard.causeHits(sheet.note)
        val diagnosis = BodyPartGuard.diagnosisHits(sheet.note)
        return if (cause.isEmpty() && diagnosis.isEmpty()) {
            PhysFinding(
                PhysVerdict.PASS, "PHYS-FORM-ONLY",
                sheet.roleId + "：弯曲「" + sheet.curvature.label + "」、扭转「" +
                    sheet.torsion.label + "」只写形态，未带来由",
            )
        } else {
            PhysFinding(
                PhysVerdict.DENY, "PHYS-CAUSE",
                sheet.roleId + "：说明里带了 " + (cause.size + diagnosis.size) +
                    " 处病因或判定语气——形态归形态，来由不许写",
            )
        }
    }

    /** P5：说明里不许出现测量读数、长度词、比例词。只给档。 */
    fun noMeasure(sheet: PhysicsSheet): PhysFinding {
        if (!PhysicsRuleSwitch.enforceNoMeasure) {
            return PhysFinding(PhysVerdict.PASS, "PHYS-NUMERIC-BYPASS", sheet.roleId + "：数值检查未启用")
        }
        val measured = BodyPartGuard.measureHit(sheet.note) != null
        val digit = PhysicsGuard.hasDigit(sheet.note)
        return if (!measured && !digit) {
            PhysFinding(PhysVerdict.PASS, "PHYS-NO-NUMERIC", sheet.roleId + "：说明里只有形态词，没有测量读数")
        } else {
            PhysFinding(
                PhysVerdict.DENY, "PHYS-NUMERIC",
                sheet.roleId + "：说明里带了测量读数——本包只给档，不反推尺寸",
            )
        }
    }

    /**
     * P4：不绕过 901/902。可达结论只读既有三态；形变档非零却判不可达而不出红，
     * 等于把前置检查吞了。穿模同理，用 901 的结论，不在本包重算。
     */
    fun precondition(sheet: PhysicsSheet): PhysFinding {
        if (!PhysicsRuleSwitch.enforcePrecondition) {
            return PhysFinding(PhysVerdict.PASS, "PHYS-PRE-BYPASS", sheet.roleId + "：前置检查未启用")
        }
        return when {
            sheet.penetration -> PhysFinding(
                PhysVerdict.DENY, "PHYS-PENETRATION",
                sheet.roleId + "：901 已报穿模，本包不另判也不抹掉",
            )
            sheet.reach == Reachability.State.UNREACHABLE && sheet.deform != DeformTier.NONE -> PhysFinding(
                PhysVerdict.DENY, "PHYS-REACH-BYPASS",
                sheet.roleId + "：形变档非零且 902 判不可达——必须出红，不许拿形变盖过前置",
            )
            sheet.reach == Reachability.State.UNKNOWN -> PhysFinding(
                PhysVerdict.HINT, "PHYS-REACH-UNKNOWN",
                sheet.roleId + "：902 未证明可达，按未证明记，不冒充可达",
            )
            else -> PhysFinding(
                PhysVerdict.PASS, "PHYS-PRECOND-OK",
                sheet.roleId + "：可达与穿模结论已带入，未绕过 901/902",
            )
        }
    }

    /** P1–P5 全跑，顺序固定，逐字可回放。 */
    fun all(
        sheet: PhysicsSheet,
        grades: Map<PhysicsFamily, List<PhysicsGrade>> = PhysicsCatalog.GRADES,
    ): List<PhysFinding> = listOf(
        completeness(sheet, grades),
        noRecompute(sheet),
        formOnly(sheet),
        noMeasure(sheet),
        precondition(sheet),
    )

    fun worst(findings: List<PhysFinding>): PhysVerdict =
        findings.fold(PhysVerdict.PASS) { acc, f -> PhysVerdict.worst(acc, f.verdict) }

    /** 一行汇总：通过／提示／红 各几条。 */
    fun summary(findings: List<PhysFinding>): String {
        val pass = findings.count { it.verdict == PhysVerdict.PASS }
        val hint = findings.count { it.verdict == PhysVerdict.HINT }
        val deny = findings.count { it.verdict == PhysVerdict.DENY }
        return "通过 " + pass + "／提示 " + hint + "／红 " + deny
    }

    /** 一张单的唯一出口：汇总一行＋逐条结论。出门前同样过闸。 */
    fun sceneLine(
        sheet: PhysicsSheet,
        grades: Map<PhysicsFamily, List<PhysicsGrade>> = PhysicsCatalog.GRADES,
    ): String {
        val findings = all(sheet, grades)
        val text = summary(findings) + "\n" + findings.joinToString("\n") { it.line() }
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        return text
    }
}

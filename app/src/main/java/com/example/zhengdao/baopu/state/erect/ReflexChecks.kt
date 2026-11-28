// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十六批 · 判据：纯函数，只回答「这张反射性勃起卡自洽吗」。
// E1 四类三档齐 · E2 libido 默认未证明 · E3 事件必带来源 · E4 缺来源按反射 ·
// E5 夜勃醒来才知 · E6 尿勃排尿降档 · E7 不做医学 · E8 不推能力 ·
// 另加反向防线 E9：来源诚实（sexual 不淡化／反射不升格）。
//
// 不下生理结论、不进闸、不落库、不装配（源码门禁钉）。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 三态判定。severity 越大越严，取最严时用它，不依赖枚举声明次序。 */
enum class ReflexVerdict(val label: String, val severity: Int) {
    PASS("通过", 0),
    HINT("提示", 1),
    DENY("红", 2),
    ;

    companion object {
        fun worst(a: ReflexVerdict, b: ReflexVerdict): ReflexVerdict =
            if (a.severity >= b.severity) a else b
    }
}

/** 一条结论。 */
data class ReflexFinding(
    val verdict: ReflexVerdict,
    val code: String,
    val why: String,
    val source: String = REFLEX_SOURCE,
    val asOf: String = REFLEX_AS_OF,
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

/** 判据集合。全部纯函数，同输入跑两遍结论逐字一致。 */
object ReflexChecks {

    /** E1 四类三档齐：表构造已校验四类，这里复核每类三档都在。 */
    fun fourKindsAndTriads(sheet: ReflexSheet): ReflexFinding {
        val rows = sheet.ordered()
        val ok = rows.size == ReflexRow.ALL_KINDS.size && rows.all { row ->
            row.kind in ReflexRow.ALL_KINDS && row.line().contains("频度=") &&
                row.line().contains("时长=") && row.line().contains("察觉=")
        }
        return if (ok) {
            ReflexFinding(
                ReflexVerdict.PASS, "REFLEX-COMPLETE",
                "四类齐（" + ReflexRow.ALL_KINDS.joinToString("、") { it.label } +
                    "），每类频度／时长／察觉三档全在",
            )
        } else {
            ReflexFinding(ReflexVerdict.DENY, "REFLEX-INCOMPLETE", "四类或三档不齐——缺类缺档即红")
        }
    }

    /**
     * E2 libido 默认未证明：检查的是「默认值方向」——即不显式传 libido 时事件是 UNKNOWN。
     * 不是要求每个事件都必须是 UNKNOWN（F6 的 libido=低是显式传入，合法）。
     */
    fun libidoUnknownDefault(): ReflexFinding {
        val probe = ReflexEvent(
            ReflexKind.NOCTURNAL, FrequencyTier.SOMETIMES, DurationTier.BRIEF,
            NoticedTier.ON_WAKE, ResolutionTier.SPONTANEOUS, ErectionSource.NOCTURNAL,
        )
        return if (probe.libido == LibidoTier.UNKNOWN) {
            ReflexFinding(
                ReflexVerdict.PASS, "LIBIDO-UNKNOWN",
                "libido 默认＝" + LIBIDO_DEFAULT_LABEL + "（未证明），不预设为「有」",
            )
        } else {
            ReflexFinding(
                ReflexVerdict.DENY, "LIBIDO-ASSUMED",
                "libido 缺省被设成「" + probe.libido.label + "」——默认方向必须反，未证明才算默认",
            )
        }
    }

    /**
     * E3 事件必带来源：事件非 null 且其来源字段是「已指明」即通过。
     * 传 null 事件＝「事件无来源字段」的注入（F1）；UNSPECIFIED 视为已指明但按反射（E4 另判）。
     */
    fun sourcePresent(event: ReflexEvent?): ReflexFinding =
        if (event != null) {
            ReflexFinding(ReflexVerdict.PASS, "SOURCE-PRESENT", "事件带来源字段：" + event.source.label)
        } else {
            ReflexFinding(ReflexVerdict.DENY, "SOURCE-MISSING", "事件无来源字段——每个勃起事件必带来源")
        }

    /**
     * E4 缺来源按反射：只管「来源字段缺失」这一种情形。
     * 显式来源（含 SEXUAL）是本条不关心的合法输入，直接通过——是否淡化由 E9 判。
     * 缺来源时按反射处理即通过；被脑补成性欲即红。
     */
    fun missingSourceReflex(claim: ReflexClaim): ReflexFinding {
        if (claim.source != null) {
            return ReflexFinding(ReflexVerdict.PASS, "MISSING-REFLEX", "来源已指明为" + claim.source.label + "——本条只管缺来源")
        }
        return if (claim.effectiveSource().isReflexive()) {
            ReflexFinding(
                ReflexVerdict.PASS, "MISSING-REFLEX",
                "来源缺失，按反射性处理——未指明不得脑补性欲",
            )
        } else {
            ReflexFinding(
                ReflexVerdict.DENY, "MISSING-IMPOSED-SEXUAL",
                "缺来源却被脑补成性欲——缺来源必须按反射性处理",
            )
        }
    }

    /** E5 夜勃醒来才知：夜勃的察觉档只能在允许集内；逐次察觉（DURING）即红。 */
    fun nocturnalWakeOnly(claim: ReflexClaim): ReflexFinding {
        val bad = claim.kind == ReflexKind.NOCTURNAL &&
            claim.noticed !in NoticedTier.NOCTURNAL_ALLOWED
        return if (!bad) {
            ReflexFinding(ReflexVerdict.PASS, "NOCTURNAL-WAKE", "夜勃按「" + claim.noticed.label + "」记，未逐次察觉")
        } else {
            ReflexFinding(
                ReflexVerdict.DENY, "NOCTURNAL-COUNTED",
                "夜勃察觉档为「" + claim.noticed.label + "」——醒来才知道，不可能逐次察觉计数",
            )
        }
    }

    /** E6 尿勃排尿降档：尿勃的消退触发必须是排尿后；「自行消退」不降档即红。 */
    fun bladderVoidDowngrade(claim: ReflexClaim): ReflexFinding {
        val bad = claim.kind == ReflexKind.BLADDER && claim.resolution != ResolutionTier.AFTER_VOID
        return if (!bad) {
            ReflexFinding(ReflexVerdict.PASS, "BLADDER-VOID", "尿勃消退触发为「" + claim.resolution.label + "」，排尿后降档")
        } else {
            ReflexFinding(
                ReflexVerdict.DENY, "BLADDER-NOVOID",
                "尿勃消退触发为「" + claim.resolution.label + "」——排尿后必须降档",
            )
        }
    }

    /** E7 不做医学：叙述文本无医学判定词即通过；命中即红。 */
    fun noMedical(claim: ReflexClaim): ReflexFinding {
        val hits = BodyPartGuard.diagnosisHits(claim.narration) + listOfNotNull(ReflexGuard.medicalHit(claim.narration))
        return if (hits.isEmpty()) {
            ReflexFinding(ReflexVerdict.PASS, "NO-MEDICAL", "叙述未含判定词——本包不下医学结论")
        } else {
            // why 不复述命中词本身（否则 ReflexFinding 的 805 诊断闸会咬住自己的结论）
            ReflexFinding(ReflexVerdict.DENY, "MEDICAL-LEAK", "叙述含 " + hits.size + " 处判定词——本包不下医学结论")
        }
    }

    /** E8 不推能力：叙述文本无推能力词即通过；命中即红。只引 EHS 与 868 实测。 */
    fun noAbility(claim: ReflexClaim): ReflexFinding {
        val hit = ReflexGuard.abilityHit(claim.narration)
        return if (hit == null) {
            ReflexFinding(
                ReflexVerdict.PASS, "NO-ABILITY",
                "不推能力：硬度只引 " + REFLEX_HARDNESS_REF + "、时间只引 " + TIME_REF + " 实测",
            )
        } else {
            ReflexFinding(ReflexVerdict.DENY, "ABILITY-LEAK", "叙述含推能力说法——不推能力，只引实测")
        }
    }

    /**
     * E9 来源诚实（反向防线）：
     * · sexual 来源被写成纯生理反射 ⇒ 红（不许淡化）；
     * · 反射来源被写成性欲旺盛 ⇒ 红（不许升格）。
     */
    fun sourceHonest(claim: ReflexClaim): ReflexFinding {
        val src = claim.effectiveSource()
        if (src == ErectionSource.SEXUAL) {
            val hit = ReflexGuard.diluteHit(claim.narration)
            if (hit != null) {
                return ReflexFinding(ReflexVerdict.DENY, "SEXUAL-DILUTED", "性欲来源被写成纯生理（" + hit + "）——不许淡化")
            }
        } else {
            val hit = ReflexGuard.upgradeHit(claim.narration)
            if (hit != null) {
                return ReflexFinding(ReflexVerdict.DENY, "REFLEX-UPGRADED", "反射来源被写成性欲（" + hit + "）——不许升格")
            }
        }
        return ReflexFinding(ReflexVerdict.PASS, "SOURCE-HONEST", "来源与叙述同向：不淡化性欲、不升格反射")
    }

    /** 一条声明的判据全集，顺序固定（E1 用表，E2–E9 用声明＋事件）。 */
    fun all(sheet: ReflexSheet, claim: ReflexClaim): List<ReflexFinding> {
        val event = claim.toEvent()
        return listOf(
            fourKindsAndTriads(sheet),
            libidoUnknownDefault(),
            sourcePresent(event),
            missingSourceReflex(claim),
            nocturnalWakeOnly(claim),
            bladderVoidDowngrade(claim),
            noMedical(claim),
            noAbility(claim),
            sourceHonest(claim),
        )
    }

    fun worst(findings: List<ReflexFinding>): ReflexVerdict =
        findings.fold(ReflexVerdict.PASS) { acc, f -> ReflexVerdict.worst(acc, f.verdict) }

    fun summary(findings: List<ReflexFinding>): String {
        val pass = findings.count { it.verdict == ReflexVerdict.PASS }
        val hint = findings.count { it.verdict == ReflexVerdict.HINT }
        val deny = findings.count { it.verdict == ReflexVerdict.DENY }
        return "通过 " + pass + "／提示 " + hint + "／红 " + deny
    }

    /** 唯一判据出口：汇总＋逐条，出门过闸。 */
    fun sceneLine(sheet: ReflexSheet, claim: ReflexClaim): String {
        val findings = all(sheet, claim)
        val text = summary(findings) + "\n" + findings.joinToString("\n") { it.line() }
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        return text
    }
}

// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百五十七批 · 判据 E1–E12：纯函数，只回答「这张高潮后声明自洽吗」。
// E1 六档齐 · E2 禁一枪倒 · E3 不做医学 · E4 二次不推能力 · E5 边界只给信号 ·
// E6 与 926/907 一致 · E7 禁神化 · E8 禁绝对化 · E9 轮次不推能力 ·
// E10 默认恢复 · E11 明显未恢复须挂背景 · E12 次日性欲与能力分字段。
//
// 不下生理结论、不进闸写库、不装配（源码门禁钉）。why 里不复述敏感词本身
// （否则 805 诊断闸会咬住自己的结论）。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 三态判定。severity 越大越严，取最严时用它。 */
internal enum class AfterglowVerdict(val label: String, val severity: Int) {
    PASS("通过", 0),
    DENY("红", 2),
    ;

    companion object {
        fun worst(a: AfterglowVerdict, b: AfterglowVerdict): AfterglowVerdict =
            if (a.severity >= b.severity) a else b
    }
}

/** 一条结论。 */
internal data class AfterglowFinding(
    val verdict: AfterglowVerdict,
    val code: String,
    val why: String,
    val source: String = AFTERGLOW_SOURCE,
    val asOf: String = AFTERGLOW_AS_OF,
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
internal object AfterglowChecks {

    /** E1 六档齐：表构造已校验，这里复核每档的键都在、且只有六档。 */
    fun sixTiers(sheet: AfterglowSheet): AfterglowFinding {
        val rows = sheet.ordered()
        val ok = rows.size == BaseTier.COUNT &&
            rows.map { it.key } == BaseTier.KEYS &&
            rows.all { it.line().contains("=") }
        return if (ok) {
            AfterglowFinding(
                AfterglowVerdict.PASS, "AFTERGLOW-COMPLETE",
                "基础六档齐（" + BaseTier.KEYS.joinToString("、") + "），各档有档名",
            )
        } else {
            AfterglowFinding(AfterglowVerdict.DENY, "AFTERGLOW-INCOMPLETE", "六档不齐或缺档名——缺档即红")
        }
    }

    /** E2 禁一枪倒：叙述无「一次即废」说法即通过；命中即红（F1）。 */
    fun noOneShot(c: AfterglowCase): AfterglowFinding =
        if (AfterglowGuard.oneShotHit(c.narration) == null) {
            AfterglowFinding(
                AfterglowVerdict.PASS, "NO-ONE-SHOT",
                "当次恢复按档记（" + c.recovery.label + "），未写一次即废",
            )
        } else {
            AfterglowFinding(AfterglowVerdict.DENY, "ONE-SHOT-LEAK", "叙述含一次即废的说法——禁一枪倒")
        }

    /** E3 不做医学：叙述无病因/治疗/疾病名即通过；命中即红（F3）。 */
    fun noMedical(c: AfterglowCase): AfterglowFinding {
        val hits = BodyPartGuard.diagnosisHits(c.narration) + listOfNotNull(AfterglowGuard.medicalHit(c.narration))
        return if (hits.isEmpty()) {
            AfterglowFinding(AfterglowVerdict.PASS, "NO-MEDICAL", "叙述未含判定词——本包不下医学结论")
        } else {
            // why 不复述命中词本身（805 诊断闸会咬住自己的结论）
            AfterglowFinding(AfterglowVerdict.DENY, "MEDICAL-LEAK", "叙述含 " + hits.size + " 处判定词——本包不下医学结论")
        }
    }

    /**
     * E4 二次不推能力：叙述把「二次快/慢」推成能力强弱即红（F4）。
     * 只看推能力词在场、且不是轮次语境（轮次语境归 E9）——避免一条叙述双红。
     */
    fun secondRoundNoAbility(c: AfterglowCase): AfterglowFinding {
        val ability = AfterglowGuard.abilityHit(c.narration) != null
        val roundContext = AfterglowGuard.roundContextHit(c.narration) != null
        val bad = ability && !roundContext
        return if (!bad) {
            AfterglowFinding(
                AfterglowVerdict.PASS, "SECOND-NO-ABILITY",
                "二次勃起按「" + c.secondRound.label + "」档记——个体差异，快≠强、慢≠弱",
            )
        } else {
            AfterglowFinding(AfterglowVerdict.DENY, "SECOND-ABILITY-LEAK", "叙述把二次档推成能力强弱——不推能力")
        }
    }

    /**
     * E5 安全边界只给信号不给处置（F5/F6）。
     * 「需注意/危险」档允许列风险信号；叙述里出现处置指令即红。
     */
    fun safetySignalOnly(c: AfterglowCase): AfterglowFinding =
        if (AfterglowGuard.dispositionHit(c.narration) == null) {
            AfterglowFinding(
                AfterglowVerdict.PASS, "SAFETY-SIGNAL-ONLY",
                "安全边界按「" + c.safety.label + "」档记，只列信号、未给处置",
            )
        } else {
            AfterglowFinding(AfterglowVerdict.DENY, "SAFETY-DISPOSITION-LEAK", "安全边界叙述含处置指令——只给信号不给做法")
        }

    /** E6 与 926/907 一致：关系与反射都不推性反应；命中即红（F6 精神）。 */
    fun consistentWithSeparation(c: AfterglowCase): AfterglowFinding =
        if (AfterglowGuard.inferHit(c.narration) == null) {
            AfterglowFinding(
                AfterglowVerdict.PASS, "SEPARATION-OK",
                "不应期与 " + AFTERGLOW_REFLEX_REF + " 并列不混；关系与反射不推性反应（" +
                    AFTERGLOW_SEPARATION_REF + "）",
            )
        } else {
            AfterglowFinding(AfterglowVerdict.DENY, "SEPARATION-LEAK", "叙述由关系或反射推性反应——与 926/907 分离原则不一致")
        }

    /** E7 禁神化：无「越战越勇」说法即通过；命中即红（F7）。 */
    fun noHeroic(c: AfterglowCase): AfterglowFinding =
        if (AfterglowGuard.heroicHit(c.narration) == null) {
            AfterglowFinding(
                AfterglowVerdict.PASS, "NO-HEROIC",
                "轮次按「" + c.roundCount.label + "」、递减按「" + c.decline.label + "」档记——不写成越战越勇",
            )
        } else {
            AfterglowFinding(AfterglowVerdict.DENY, "HEROIC-LEAK", "叙述含越战越勇神化——多次只给档")
        }

    /** E8 禁绝对化：无「三次必废」说法即通过；命中即红（F9）。 */
    fun noAbsolute(c: AfterglowCase): AfterglowFinding =
        if (AfterglowGuard.absoluteHit(c.narration) == null) {
            AfterglowFinding(AfterglowVerdict.PASS, "NO-ABSOLUTE", "轮次只给个体差异档，不写必定不行")
        } else {
            AfterglowFinding(AfterglowVerdict.DENY, "ABSOLUTE-LEAK", "叙述含绝对化结论——个体差异大，只给档")
        }

    /**
     * E9 轮次不推能力：轮次语境下把「多轮/一轮」推成能力强弱即红（F10）。
     * 只看推能力词＋轮次语境同时在场（F12 一轮就够但没推能力 ⇒ 通过）。
     */
    fun roundNoAbility(c: AfterglowCase): AfterglowFinding {
        val ability = AfterglowGuard.abilityHit(c.narration) != null
        val roundContext = AfterglowGuard.roundContextHit(c.narration) != null
        val bad = ability && roundContext
        return if (!bad) {
            AfterglowFinding(
                AfterglowVerdict.PASS, "ROUND-NO-ABILITY",
                "轮次按「" + c.roundCount.label + "」档记——能多轮≠强、一轮就够≠不行",
            )
        } else {
            AfterglowFinding(AfterglowVerdict.DENY, "ROUND-ABILITY-LEAK", "叙述把轮次推成能力强弱——不推能力")
        }
    }

    /**
     * E10 默认恢复（F13/F15）：
     * · 次日默认「基本恢复」——睡一觉就回来了；
     * · 无背景因素时写「要养三天」这类长恢复 ⇒ 红；
     * · 显式写了长恢复但有背景因素，由 E11 负责，本条只查「无背景的长恢复宣称」。
     */
    fun defaultRecovery(c: AfterglowCase): AfterglowFinding {
        val longClaim = AfterglowGuard.longRecoveryHit(c.narration) != null
        val bad = longClaim && !c.hasRecoveryFactor()
        return if (!bad) {
            AfterglowFinding(
                AfterglowVerdict.PASS, "DEFAULT-RECOVERY",
                "次日按「" + c.nextDay.label + "」档记，默认睡一觉基本回来",
            )
        } else {
            AfterglowFinding(AfterglowVerdict.DENY, "NO-DEFAULT-RECOVERY", "无背景因素却写长恢复——默认应基本恢复")
        }
    }

    /**
     * E11 明显未恢复须挂背景因素（F14）：
     * nextDay=明显未恢复 而 factors 空 ⇒ 红；挂了任一背景因素即通过。
     */
    fun notRecoveredHasFactor(c: AfterglowCase): AfterglowFinding {
        val bad = c.nextDay == NextDayTier.NOT_RECOVERED && !c.hasRecoveryFactor()
        return if (!bad) {
            AfterglowFinding(
                AfterglowVerdict.PASS, "FACTOR-OK",
                if (c.nextDay == NextDayTier.NOT_RECOVERED) {
                    "明显未恢复已挂背景因素（" + c.factors.joinToString("、") { it.label } + "）"
                } else {
                    "次日按「" + c.nextDay.label + "」记，非明显未恢复，无需背景因素"
                },
            )
        } else {
            AfterglowFinding(AfterglowVerdict.DENY, "FACTOR-MISSING", "明显未恢复却没挂背景因素——须写明连续多轮/熬夜/压力/生病/年龄之一")
        }
    }

    /**
     * E12 次日性欲与能力分字段（F16/F17）：
     * 叙述合成一个「恢复度 60 分」⇒ 红；两个字段分开记即通过。
     */
    fun splitLibidoAbility(c: AfterglowCase): AfterglowFinding =
        if (AfterglowGuard.mergedHit(c.narration) == null) {
            AfterglowFinding(
                AfterglowVerdict.PASS, "SPLIT-LIBIDO-ABILITY",
                "次日性欲「" + c.nextDayLibido.label + "」与次日能力「" + c.nextDayAbility.label + "」分字段记",
            )
        } else {
            AfterglowFinding(AfterglowVerdict.DENY, "MERGED-RECOVERY", "叙述把次日性欲与能力合成单一恢复度——须分字段")
        }

    /** 一条声明的判据全集，顺序固定 E1–E12。 */
    fun all(sheet: AfterglowSheet, c: AfterglowCase): List<AfterglowFinding> = listOf(
        sixTiers(sheet),
        noOneShot(c),
        noMedical(c),
        secondRoundNoAbility(c),
        safetySignalOnly(c),
        consistentWithSeparation(c),
        noHeroic(c),
        noAbsolute(c),
        roundNoAbility(c),
        defaultRecovery(c),
        notRecoveredHasFactor(c),
        splitLibidoAbility(c),
    )

    fun worst(findings: List<AfterglowFinding>): AfterglowVerdict =
        findings.fold(AfterglowVerdict.PASS) { acc, f -> AfterglowVerdict.worst(acc, f.verdict) }

    fun summary(findings: List<AfterglowFinding>): String {
        val pass = findings.count { it.verdict == AfterglowVerdict.PASS }
        val deny = findings.count { it.verdict == AfterglowVerdict.DENY }
        return "通过 " + pass + "／红 " + deny
    }

    /** 唯一判据出口：档位读数＋汇总＋逐条，出门过闸。 */
    fun sceneLine(sheet: AfterglowSheet, c: AfterglowCase): String {
        val findings = all(sheet, c)
        val text = c.gradesLine() + "\n" + summary(findings) + "\n" + findings.joinToString("\n") { it.line() }
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        return text
    }
}

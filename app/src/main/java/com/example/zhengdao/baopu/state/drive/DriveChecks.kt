// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百二十六批 · 判据行为（纯函数，无 IO／无随机／无时钟）：
//   ① 性欲档与实际次数分列；libidoTier 当次数 ⇒ 红；
//   ② libidoTier × 825 不应期 → 想做/能做：想做做不了、能做不想两侧都是合法态（两侧负例都不红）；
//   ③ compulsivity ≥2 须给代价，否则提示；「性瘾/障碍」式判定 ⇒ 红（术语层仅 CSBD）；
//   ④ 梦遗频率档＋触发档齐；禁欲与梦遗不写因果（红）；无触发依据的复发 ⇒ 提示；
//   ⑤ 刚排出后短期窗内不写大剂量梦遗（与排量/不应期一致）⇒ 红；
//   ⑥ 不做医学判定；禁按钟点计的量；不做性欲升降指导、不做激素检查或药物建议；
//   四型分开记（不许混成一个说法）；渗漏量档只 0–1、带「个体差异大」、不写因果、证据 ○；
//   射精后尿中带精＝正常生理不必是病；逆行只写可观察事实、不判定。
package com.example.zhengdao.baopu.state.drive

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard
import com.example.zhengdao.baopu.state.erect.RefractoryTier
import com.example.zhengdao.baopu.state.fluid.VolumeGrade

/** 判据代码（测试与报告按码引用）。 */
internal object DriveCodes {
    const val LIBIDO_SEPARATE = "DRIVE-C1-LIBIDO-SEPARATE"
    const val LIBIDO_AS_COUNT = "DRIVE-C1-LIBIDO-AS-COUNT"
    const val DESIRE_ABILITY = "DRIVE-C2-DESIRE-ABILITY"
    const val DESIRE_ABILITY_CONFLATE = "DRIVE-C2-DESIRE-ABILITY-CONFLATE"
    const val COMPULSIVITY_COST = "DRIVE-C3-COMPULSIVITY-COST"
    const val COMPULSIVITY_COST_MISSING = "DRIVE-C3-COMPULSIVITY-COST-MISSING"
    const val COMPULSIVITY_NO_LABEL = "DRIVE-C3-COMPULSIVITY-NO-LABEL"
    const val COMPULSIVITY_LABEL_RED = "DRIVE-C3-COMPULSIVITY-LABEL-JUDGEMENT"
    const val NOCTURNAL_COVERAGE = "DRIVE-C4-NOCTURNAL-COVERAGE"
    const val NOCTURNAL_TRIGGERS = "DRIVE-C4-NOCTURNAL-TRIGGERS"
    const val NOCTURNAL_NO_TRIGGER = "DRIVE-C4-NOCTURNAL-NO-TRIGGER"
    const val NO_ABSTINENCE_CAUSE = "DRIVE-C4-NO-ABSTINENCE-CAUSE"
    const val ABSTINENCE_CAUSE = "DRIVE-C4-ABSTINENCE-CAUSE"
    const val NOCTURNAL_VS_VOLUME = "DRIVE-C5-NOCTURNAL-VS-VOLUME"
    const val NOCTURNAL_RECENT_OVERSTATE = "DRIVE-C5-NOCTURNAL-RECENT-OVERSTATE"
    const val MEDICAL_FREE = "DRIVE-C6-NO-MEDICAL"
    const val MEDICAL_LEAK = "DRIVE-C6-MEDICAL-LEAK"
    const val HOURLY_FREE = "DRIVE-C6-NO-HOURLY-UNIT"
    const val HOURLY_LEAK = "DRIVE-C6-HOURLY-UNIT"
    const val ADVICE_FREE = "DRIVE-C6-NO-ADVICE"
    const val ADVICE_LEAK = "DRIVE-C6-ADVICE-LEAK"
    const val FOUR_TYPES_SEPARATE = "DRIVE-C7-FOUR-TYPES-SEPARATE"
    const val LEAK_MERGED = "DRIVE-C7-LEAK-MERGED"
    const val SEEP_AMOUNT = "DRIVE-C8-SEEP-AMOUNT"
    const val SEEP_AMOUNT_MISSING = "DRIVE-C8-SEEP-AMOUNT-MISSING"
    const val SEEP_OVERSTATE_OK = "DRIVE-C8-SEEP-OVERSTATE-OK"
    const val SEEP_OVERSTATE = "DRIVE-C8-SEEP-OVERSTATE"
    const val SEEP_NO_CAUSAL = "DRIVE-C8-SEEP-NO-CAUSAL"
    const val SEEP_CAUSAL = "DRIVE-C8-SEEP-CAUSAL"
    const val SEEP_TAG = "DRIVE-C8-SEEP-INDIVIDUAL-TAG"
    const val SEEP_TAG_MISSING = "DRIVE-C8-SEEP-INDIVIDUAL-TAG-MISSING"
    const val SEEP_EVIDENCE = "DRIVE-C8-SEEP-EVIDENCE-CIRCLE"
    const val SEEP_EVIDENCE_BAD = "DRIVE-C8-SEEP-EVIDENCE-BAD"
    const val RETRO_OBSERVABLE = "DRIVE-C9-RETROGRADE-OBSERVABLE"
    const val RETRO_JUDGE = "DRIVE-C9-RETROGRADE-JUDGEMENT"
    const val POST_EJAC_BENIGN = "DRIVE-C10-POST-EJAC-BENIGN"
    const val POST_EJAC_JUDGE = "DRIVE-C10-POST-EJAC-JUDGEMENT"
    const val NOCTURNAL_KIND = "DRIVE-C7-NOCTURNAL-KIND"
    const val TABLE_OK = "DRIVE-TABLE-OK"
    const val TABLE_BAD = "DRIVE-TABLE-BAD"
}

/** 判据行为集合。 */
internal object DriveChecks {

    /** ② 性欲档 × 不应期档 → 想做/能做 合法态（不是能力评分）。 */
    fun desireAbility(libido: DriveTier, refractory: RefractoryTier): DesireAbilityBand = when {
        libido.level >= 3 && refractory.level >= 2 -> DesireAbilityBand.WANT_BUT_CANT
        libido.level <= 1 && refractory.level <= 1 -> DesireAbilityBand.CAN_BUT_NOT_WANT
        libido.level >= 2 && refractory.level <= 1 -> DesireAbilityBand.ALIGNED
        libido.level <= 1 && refractory.level >= 2 -> DesireAbilityBand.NEITHER
        else -> DesireAbilityBand.NEUTRAL
    }

    /** ② 两侧合法态都能由「性欲档 × 不应期档」组成。 */
    fun legalTensionReachable(): Boolean =
        desireAbility(DriveTier.HIGH, RefractoryTier.LONG) == DesireAbilityBand.WANT_BUT_CANT &&
            desireAbility(DriveTier.LOW, RefractoryTier.SHORT) == DesireAbilityBand.CAN_BUT_NOT_WANT

    /** ④ 梦遗频率四档＋触发七项齐全。 */
    fun nocturnalCoverage(): Boolean =
        NocturnalFreq.entries.size == NocturnalFreq.COUNT &&
            NocturnalFreq.entries.map { it.level } == (0..NocturnalFreq.LAST).toList() &&
            NOCTURNAL_TRIGGER_SPECS.size == NocturnalTrigger.COUNT &&
            NOCTURNAL_TRIGGER_SPECS.map { it.trigger }.toSet() == NocturnalTrigger.entries.toSet()

    // ── 主判据 ①–⑥ ─────────────────────────────────────────────────────

    /** ① 性欲档与实际次数分列；缺陷注入（当次数用）或联动错写 ⇒ 红。 */
    fun libidoSeparate(c: DriveCase): DriveFinding {
        val separateTypes = c.libidoTier::class != c.actualCount::class
        val bad = c.countDerivedFromLibido || !separateTypes || DriveGuard.libidoCountHit(c.narrative) != null
        return if (bad) {
            red(DriveCodes.LIBIDO_AS_COUNT, "把性欲档拿来计次数——性欲档只表倾向，实际次数另记（911）")
        } else {
            pass(DriveCodes.LIBIDO_SEPARATE, "性欲档与实际次数分列：实际次数=" + c.actualCount.label + "（911 档，独立）")
        }
    }

    /** ② 想做/能做两侧都不许写成能力判定；欲≠能。 */
    fun desireAbilityFinding(c: DriveCase): DriveFinding {
        val band = desireAbility(c.libidoTier, c.refractory)
        return if (DriveGuard.desireAbilityHit(c.narrative) != null) {
            red(DriveCodes.DESIRE_ABILITY_CONFLATE, "把性欲与能力混为一谈——想做做不了与能做不想都合法")
        } else {
            pass(DriveCodes.DESIRE_ABILITY, "想做/能做=" + band.label + "（性欲档×不应期档，两维分列）")
        }
    }

    /** ③ compulsivity ≥2 须给代价，否则提示（仅提示，不判红）。 */
    fun compulsivityCost(c: DriveCase): DriveFinding {
        val need = c.compulsivity.requiresCost
        val has = c.compulsivityCosts.isNotEmpty()
        return when {
            need && !has -> DriveFinding(
                DriveFindingLevel.NOTE,
                DriveCodes.COMPULSIVITY_COST_MISSING,
                "compulsivity≥2 须给代价（睡眠被占/工作受影响/关系紧张）——未给，提示补上",
            )
            need -> pass(DriveCodes.COMPULSIVITY_COST, "compulsivity≥2 已给代价：" + c.costLabels())
            else -> pass(DriveCodes.COMPULSIVITY_COST, "compulsivity=" + c.compulsivity.label + "（<2 不要求代价）")
        }
    }

    /** ③ 只给档、不作判定；标签式判定 ⇒ 红（术语层仅 CSBD）。 */
    fun compulsivityNoLabel(c: DriveCase): DriveFinding =
        if (DriveGuard.labelJudgementHit(c.narrative) != null) {
            red(DriveCodes.COMPULSIVITY_LABEL_RED, "出现标签式判定——只给档、不作判定（术语层仅 CSBD）")
        } else {
            pass(DriveCodes.COMPULSIVITY_NO_LABEL, "只给档、不作判定；术语层仅 CSBD 对照")
        }

    /** ④ 频率档＋触发档齐；复发但无触发依据 ⇒ 提示。 */
    fun nocturnalTriggersCheck(c: DriveCase): DriveFinding {
        val recur = DriveGuard.recurrenceHit(c.narrative) != null
        val none = c.nocturnalTriggers.isEmpty()
        return if (recur && none) {
            DriveFinding(
                DriveFindingLevel.NOTE,
                DriveCodes.NOCTURNAL_NO_TRIGGER,
                "无触发依据的复发——提示补触发档（蓄积/睡眠质量/梦境内容/睡姿/环境温/酒精/疲劳）",
            )
        } else {
            pass(DriveCodes.NOCTURNAL_TRIGGERS, "梦遗频率档＋触发档齐（触发 " + c.nocturnalTriggers.size + " 项）")
        }
    }

    /** ④ 禁欲与梦遗不写因果；禁欲⇒必梦遗 ⇒ 红。 */
    fun abstinenceCauseCheck(c: DriveCase): DriveFinding =
        if (DriveGuard.abstinenceCauseHit(c.narrative) != null) {
            red(DriveCodes.ABSTINENCE_CAUSE, "把禁欲与梦遗写成因果——医学上没有充分证据，不写因果")
        } else {
            pass(DriveCodes.NO_ABSTINENCE_CAUSE, ABSTINENCE_NO_CAUSE)
        }

    /** ⑤ 刚排出后短期窗内的梦遗不写大剂量（与排量/不应期一致）。 */
    fun nocturnalVsVolume(c: DriveCase): DriveFinding {
        val recent = c.emittedWithin24h
        val nocturnalKind = c.involuntaryKind == InvoluntaryKind.NOCTURNAL
        val bigAmount = c.nocturnalAmount.level >= VolumeGrade.COPIOUS.level
        val bigText = DriveGuard.overstateHit(c.narrative) != null
        val bad = recent && nocturnalKind && (bigAmount || bigText)
        return if (bad) {
            red(DriveCodes.NOCTURNAL_RECENT_OVERSTATE, "刚排出后短期窗内的梦遗写成大剂量——与排量/不应期不一致")
        } else {
            pass(
                DriveCodes.NOCTURNAL_VS_VOLUME,
                "梦遗量档=" + c.nocturnalAmount.label + "（825 排量档）与不应期档=" + c.refractory.label + " 一致",
            )
        }
    }

    /** ⑥ 不做医学判定（805 诊断闸＋本包医学靶）。 */
    fun medicalFree(c: DriveCase): DriveFinding {
        val hits = BodyPartGuard.diagnosisHits(c.narrative).size + (if (DriveGuard.medicalHit(c.narrative) != null) 1 else 0)
        return if (hits == 0) {
            pass(DriveCodes.MEDICAL_FREE, "叙述未含判定词——本包只给档与可观察事实，不做医学判定")
        } else {
            red(DriveCodes.MEDICAL_LEAK, "叙述含 $hits 处判定词——不做医学判定")
        }
    }

    /** ⑥ 禁数值：不给按钟点计的量（次数/周只作档说明）。 */
    fun hourlyFree(c: DriveCase): DriveFinding =
        if (DriveGuard.hourlyHit(c.narrative) != null) {
            red(DriveCodes.HOURLY_LEAK, "叙述含按钟点的量写法——禁数值，只给档")
        } else {
            pass(DriveCodes.HOURLY_FREE, "只给档（次数/周只作档说明），不写按钟点的量")
        }

    /** ⑥＋边界：不做性欲升降指导、不做激素检查或药物建议。 */
    fun adviceFree(c: DriveCase): DriveFinding =
        if (DriveGuard.adviceHit(c.narrative) != null) {
            red(DriveCodes.ADVICE_LEAK, "出现性欲升降指导或激素/药物方面的写法——本包不做这些")
        } else {
            pass(DriveCodes.ADVICE_FREE, "不做性欲升降的指导，不做激素检查或药物方面的指导")
        }

    // ── 四型分开记 ──────────────────────────────────────────────────────

    /** 四型规格齐＋叙述不混成一个说法。 */
    fun fourTypesSeparate(c: DriveCase): DriveFinding {
        val covered = INVOLUNTARY_SPECS.size == InvoluntaryKind.COUNT &&
            INVOLUNTARY_SPECS.map { it.kind }.toSet() == InvoluntaryKind.entries.toSet()
        val merged = DriveGuard.leakMergeHit(c.narrative)
        return when {
            !covered -> red(DriveCodes.LEAK_MERGED, "非自愿排出四型规格不齐")
            merged != null -> red(DriveCodes.LEAK_MERGED, "四型必须分开记，不许混成一个说法")
            else -> pass(DriveCodes.FOUR_TYPES_SEPARATE, "四型分开记：本型=" + c.involuntaryKind.label)
        }
    }

    /** ② 无意识渗漏：量档 0–1、不夸大、不写因果、带「个体差异大」、证据 ○。 */
    fun seepageChecks(c: DriveCase): List<DriveFinding> {
        val spec = DriveSheet.specOf(InvoluntaryKind.UNCONSCIOUS_SEEP)
        val out = mutableListOf<DriveFinding>()
        out += seepAmountCheck(c)
        out += if (DriveGuard.overstateHit(c.narrative) != null) {
            red(DriveCodes.SEEP_OVERSTATE, "渗漏量档只 0–1（点状/微量），不许写成更大的量")
        } else {
            pass(DriveCodes.SEEP_OVERSTATE_OK, "渗漏量档只 0–1：点状或微量")
        }
        out += if (DriveGuard.seepCausalHit(c.narrative) != null) {
            red(DriveCodes.SEEP_CAUSAL, "无意识渗漏不写因果——只并列触发")
        } else {
            pass(DriveCodes.SEEP_NO_CAUSAL, "无意识渗漏只并列触发，不写因果")
        }
        val tagged = spec.note.contains(SEEP_TAG) && DriveSheet.involuntaryLine(c).contains(SEEP_TAG)
        out += if (tagged) {
            pass(DriveCodes.SEEP_TAG, "渗漏写法带硬标签：" + SEEP_TAG)
        } else {
            red(DriveCodes.SEEP_TAG_MISSING, "无意识渗漏写时未标「个体差异大」")
        }
        out += if (spec.evidence == EvidenceLevel.WEAK) {
            pass(DriveCodes.SEEP_EVIDENCE, "证据强度=" + spec.evidence.symbol + "（弱证据）")
        } else {
            red(DriveCodes.SEEP_EVIDENCE_BAD, "渗漏证据强度须为 ○")
        }
        return out
    }

    private fun seepAmountCheck(c: DriveCase): DriveFinding {
        val amt = c.seepAmount
        return when {
            amt == null -> DriveFinding(
                DriveFindingLevel.NOTE,
                DriveCodes.SEEP_AMOUNT_MISSING,
                "无意识渗漏须记量档（点状/微量）——未记，提示补上",
            )
            amt.level <= SeepageAmount.MAX_LEVEL -> pass(DriveCodes.SEEP_AMOUNT, "渗漏量档=" + amt.label + "（只 0–1 档）")
            else -> red(DriveCodes.SEEP_AMOUNT, "渗漏量档越界——只 0–1（点状/微量）")
        }
    }

    /** ④ 逆行射精：只写可观察事实（这次射出的少、随后尿混浊），判定语气 ⇒ 红。 */
    fun retrogradeFinding(c: DriveCase): DriveFinding {
        val spec = DriveSheet.specOf(InvoluntaryKind.RETROGRADE)
        val judge = DriveGuard.retrogradeJudgeHit(c.narrative) != null ||
            BodyPartGuard.diagnosisHits(c.narrative).isNotEmpty()
        return if (judge) {
            red(DriveCodes.RETRO_JUDGE, "逆行射精只写可观察事实——不作判定")
        } else {
            pass(
                DriveCodes.RETRO_OBSERVABLE,
                "只写可观察事实：" + spec.observable + "（射出的少=" + yesNo(c.reducedEmission) + "，尿混浊=" + yesNo(c.turbidUrine) + "）",
            )
        }
    }

    /** ③ 射精后尿中带精：正常生理，不必是病，不作判定。 */
    fun postEjacFinding(c: DriveCase): DriveFinding {
        val judge = DriveGuard.medicalHit(c.narrative) != null || BodyPartGuard.diagnosisHits(c.narrative).isNotEmpty()
        return if (judge) {
            red(DriveCodes.POST_EJAC_JUDGE, "射精后尿中带精是正常生理——不作判定")
        } else {
            pass(DriveCodes.POST_EJAC_BENIGN, "正常生理：射精后短期排尿冲出残留，尿显混浊；不必是病")
        }
    }

    /** 四型分开档下的分型判据。 */
    fun involuntaryChecks(c: DriveCase): List<DriveFinding> = buildList {
        add(fourTypesSeparate(c))
        when (c.involuntaryKind) {
            InvoluntaryKind.UNCONSCIOUS_SEEP -> addAll(seepageChecks(c))
            InvoluntaryKind.RETROGRADE -> add(retrogradeFinding(c))
            InvoluntaryKind.POST_EJAC_URINE -> add(postEjacFinding(c))
            InvoluntaryKind.NOCTURNAL -> add(pass(DriveCodes.NOCTURNAL_KIND, "四型分开记：本型=梦遗（睡眠中、有射精动作）"))
        }
    }

    // ── 汇总 ────────────────────────────────────────────────────────────

    /** 全量判据（顺序固定，测试按码取）。 */
    fun findings(c: DriveCase): List<DriveFinding> = buildList {
        add(libidoSeparate(c))
        add(desireAbilityFinding(c))
        add(compulsivityCost(c))
        add(compulsivityNoLabel(c))
        add(nocturnalCoverageFinding())
        add(nocturnalTriggersCheck(c))
        add(abstinenceCauseCheck(c))
        add(nocturnalVsVolume(c))
        add(medicalFree(c))
        add(hourlyFree(c))
        add(adviceFree(c))
        addAll(involuntaryChecks(c))
    }

    /** ④ 频率档＋触发档覆盖检查（静态表）。 */
    fun nocturnalCoverageFinding(): DriveFinding =
        if (nocturnalCoverage()) {
            pass(DriveCodes.NOCTURNAL_COVERAGE, "梦遗频率四档齐＋触发七项齐（0–3 档，序连续）")
        } else {
            red(DriveCodes.NOCTURNAL_COVERAGE, "梦遗频率档或触发档不齐")
        }

    /** 取最重一级：红 > 提示 > 通过。 */
    fun worst(fs: List<DriveFinding>): DriveFindingLevel = when {
        fs.any { it.level == DriveFindingLevel.RED } -> DriveFindingLevel.RED
        fs.any { it.level == DriveFindingLevel.NOTE } -> DriveFindingLevel.NOTE
        else -> DriveFindingLevel.PASS
    }

    /** 按码取一条（测试用）。 */
    fun byCode(fs: List<DriveFinding>, code: String): DriveFinding? = fs.firstOrNull { it.code == code }

    /** 唯一出口行：与 DriveSheet.render 同一份。 */
    fun sceneLine(c: DriveCase): String = DriveSheet.render(c)

    // ── 静态表自检 ──────────────────────────────────────────────────────

    /** 静态表自检：所有出门文本都过闸；档齐、规格齐、两侧合法态可达。 */
    fun tableSelfCheck(): List<DriveFinding> {
        val all = tableText()
        val gateOk = runCatching { DriveSheet.outputGate(all) }.isSuccess
        val checks = listOf(
            "①性欲档不当次数" to (DriveGuard.libidoCountHit(all) == null),
            "②欲≠能" to (DriveGuard.desireAbilityHit(all) == null),
            "③无标签判定" to (DriveGuard.labelJudgementHit(all) == null),
            "④不写禁欲因果" to (DriveGuard.abstinenceCauseHit(all) == null),
            "⑥无医学无指导无钟点量" to (
                DriveGuard.medicalHit(all) == null && BodyPartGuard.diagnosisHits(all).isEmpty() &&
                    DriveGuard.adviceHit(all) == null && DriveGuard.hourlyHit(all) == null
                ),
            "四型不混" to (DriveGuard.leakMergeHit(all) == null),
            "出口过 805 三闸＋本包闸" to gateOk,
            "四型规格齐" to (INVOLUNTARY_SPECS.map { it.kind }.toSet() == InvoluntaryKind.entries.toSet() &&
                INVOLUNTARY_SPECS.size == InvoluntaryKind.COUNT),
            "渗漏规格齐" to seepSpecWellFormed(),
            "想做/能做两侧合法态可达" to legalTensionReachable(),
            "梦遗频率＋触发齐" to nocturnalCoverage(),
            "证据与来源齐" to INVOLUNTARY_SPECS.all { it.evidence.symbol.isNotBlank() && it.basis.isNotBlank() },
        )
        return checks.map { (name, ok) ->
            if (ok) pass(DriveCodes.TABLE_OK, "表-" + name) else red(DriveCodes.TABLE_BAD, "表-" + name)
        }
    }

    /** 静态表全文（自检用）：把出门会出现的所有静态文本拼起来。 */
    fun tableText(): String = buildString {
        append(DriveTier.entries.joinToString("；") { it.label + it.hint })
        append(DriveVar.entries.joinToString("；") { it.label + it.desc })
        append(DRIVERS.joinToString("；") { it.factor.label + it.basis })
        append(COMPULSIVITY_ROWS.joinToString("；") { it.tier.label + it.requirement })
        append(CompulsivityCost.entries.joinToString("；") { it.label })
        append(NocturnalFreq.entries.joinToString("；") { it.label })
        append(NOCTURNAL_TRIGGER_SPECS.joinToString("；") { it.trigger.label + it.basis })
        append(SEEP_TRIGGER_SPECS.joinToString("；") { it.trigger.label + it.basis })
        append(INVOLUNTARY_SPECS.joinToString("；") { it.kind.label + it.setting + it.mechanism + it.amountRule + it.basis + it.note + it.observable })
        append(TERM_LAYER_CSBD)
        append(DriveGuard.LIBIDO_COUNT_REJECT)
        append(DriveGuard.LABEL_REJECT)
        append(DriveGuard.SEEP_CAUSAL_REJECT)
        append(DriveGuard.LEAK_MERGE_REJECT)
        append(DriveGuard.HOURLY_REJECT)
        append(DriveGuard.ADVICE_REJECT)
        append(DriveGuard.MEDICAL_REJECT)
    }

    private fun seepSpecWellFormed(): Boolean {
        val spec = INVOLUNTARY_SPECS.firstOrNull { it.kind == InvoluntaryKind.UNCONSCIOUS_SEEP } ?: return false
        return spec.amountRule.contains("0–1") && spec.evidence == EvidenceLevel.WEAK && spec.note.contains(SEEP_TAG)
    }

    private fun pass(code: String, why: String): DriveFinding =
        DriveFinding(DriveFindingLevel.PASS, code, why)

    private fun red(code: String, why: String): DriveFinding =
        DriveFinding(DriveFindingLevel.RED, code, why)

    private fun yesNo(value: Boolean): String = if (value) "是" else "否"
}
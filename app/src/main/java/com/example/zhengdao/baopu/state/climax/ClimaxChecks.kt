// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百八十四批 · 高潮与射出判定 · 判据层（纯函数，零 IO／零随机／零时钟）。
//
// 判据口径（对应派工单 ①–⑧ 与边界）：
//   C1 三因子必须齐（个体差异／偏好匹配／情境调制）；缺一即出结论 ⇒ 红；
//   C2 禁概率：百分比／赔率／「大概率」等 ⇒ 红；
//   C3 禁单因决定：「某癖好必然导致」「某人一定很快」⇒ 红；
//   C4 偏好匹配与愉悦（781）合成一个评价量 ⇒ 红；781 未合 ⇒ absent(pending:781)，不自算；
//   C5 个体差异档被单场事件改写 ⇒ 红；
//   C6 依据链 ≥2 条，每条可指回 735／734／781／658；
//   C7 输出必带「个体差异优先于规则」标注；
//   C8 不做行为指导；
//   C9 边界：不做医学判断、不预测时间与次数、不写伤情（归 748）。
//
// 引用口径：735 的 ExpulsionKind／TriggerClass 只引用；734 的 SensitivityCurve 只引用；
// 658 的 Fatigue 只引用；不改 735 的两型与三分类，不改 734 的节律规则。
package com.example.zhengdao.baopu.state.climax

import com.example.zhengdao.baopu.state.prostate.TriggerClass
import com.example.zhengdao.baopu.state.stimulus.DiscomfortGrade
import com.example.zhengdao.baopu.state.stimulus.SensitivityCurve
import com.example.zhengdao.baopu.state.stimulus.SensitivityGrade

/** 单条判据结论。 */
internal data class ClimaxFinding(
    val verdict: ClimaxCheckVerdict,
    val code: String,
    val why: String,
) {
    init {
        require(code.isNotBlank()) { "判据缺编号" }
        require(why.isNotBlank()) { "判据缺依据" }
    }

    fun line(): String = "${verdict.name}｜$code｜$why"
}

/** 三因子判定的唯一判据入口。 */
internal object ClimaxChecks {

    const val CODE_C1 = "CLIMAX-C1-THREE-FACTORS"
    const val CODE_C2 = "CLIMAX-C2-NO-PROBABILITY"
    const val CODE_C3 = "CLIMAX-C3-NO-SINGLE-FACTOR"
    const val CODE_C4 = "CLIMAX-C4-PREFERENCE-NOT-PLEASURE"
    const val CODE_C5 = "CLIMAX-C5-VARIANCE-IMMUTABLE"
    const val CODE_C6 = "CLIMAX-C6-EVIDENCE-CHAIN"
    const val CODE_C7 = "CLIMAX-C7-ANNOTATION"
    const val CODE_C8 = "CLIMAX-C8-NO-GUIDANCE"
    const val CODE_C9 = "CLIMAX-C9-BOUNDARY"

    /** 判档阈值（档序权重合计，不是概率、不是实测分布）。 */
    const val THRESHOLD_LIKELY = 4
    const val THRESHOLD_UNLIKELY = -3

    // ── 依据链（每条可指回 735／734／781／658）─────────────────────────

    private fun directionOf(weight: Int): String = when {
        weight > 0 -> "有利"
        weight < 0 -> "不利"
        else -> "中性"
    }

    /** 734：强度档 0..5 → 敏感档（先升后因饱和反转）→ 档序权重。 */
    fun accumulationWeight(accumulationIntensity: Int): Int {
        val intensity = accumulationIntensity.coerceIn(0, SensitivityCurve.MAX_INTENSITY)
        val sensitivity = SensitivityCurve.at(intensity) - 1
        val reversal = if (SensitivityCurve.isSaturated(intensity)) 2 else 0
        return sensitivity - reversal
    }

    private fun build735(c: ClimaxCase): EvidenceItem? {
        val kind = c.expulsionKind ?: return null
        val trigger = c.triggerClass ?: return null
        val verified = if (trigger == TriggerClass.UNVERIFIED) "·未核实（735 默认关）" else ""
        val text = "排出形态=${kind.label}（${kind.trait}）；触发=${trigger.id}（${trigger.label}$verified）" +
            "——只引 735 的两型与三分类，不重定义"
        return EvidenceItem(EvidenceSource.E735, text)
    }

    private fun build734(c: ClimaxCase): EvidenceItem? {
        val raw = c.accumulationIntensity ?: return null
        val intensity = raw.coerceIn(0, SensitivityCurve.MAX_INTENSITY)
        val grade = SensitivityGrade.of(SensitivityCurve.at(intensity))
        val saturated = if (SensitivityCurve.isSaturated(intensity)) "是" else "否"
        val discomfort = DiscomfortGrade.of(SensitivityCurve.discomfortAt(intensity))
        val text = "节律饱和：强度档 $intensity → 敏感档 ${grade.label}；饱和=$saturated；" +
            "不适档 ${discomfort.label}（贡献 ${directionOf(accumulationWeight(intensity))}）"
        return EvidenceItem(EvidenceSource.E734, text)
    }

    private fun build658(c: ClimaxCase): EvidenceItem? {
        val ctx = c.context ?: return null
        val text = "疲劳档=${ctx.fatigue.label}（level ${ctx.fatigue.level}；贡献 ${directionOf(ctx.fatigueWeight())}）"
        return EvidenceItem(EvidenceSource.E658, text)
    }

    // 781 未合：absent(pending:781)，不产生依据、不自算 pleasure；合入后在此接。

    /** 依据链：只收可指回 735／734／781／658 的条目；781 未合不入链（写 absent 于引用件行）。 */
    fun evidenceOf(c: ClimaxCase): List<EvidenceItem> {
        val out = ArrayList<EvidenceItem>()
        build735(c)?.let { out.add(it) }
        build734(c)?.let { out.add(it) }
        build658(c)?.let { out.add(it) }
        return out
    }

    // ── 判据逐条 ─────────────────────────────────────────────────────

    fun threeFactors(c: ClimaxCase): ClimaxFinding {
        val missing = ArrayList<String>()
        if (c.ejacVariance == null) missing.add("①个体差异ejacVariance")
        if (c.preferenceFit == null) missing.add("②偏好匹配preferenceFit")
        if (c.context == null) missing.add("③情境调制context")
        return if (missing.isEmpty()) {
            ClimaxFinding(
                ClimaxCheckVerdict.PASS, CODE_C1,
                "三因子齐：个体差异／偏好匹配／情境调制都在场",
            )
        } else {
            ClimaxFinding(
                ClimaxCheckVerdict.DENY, CODE_C1,
                "三因子不齐（缺 ${missing.joinToString("、")}）：缺一不许出结论",
            )
        }
    }

    fun noProbability(c: ClimaxCase): ClimaxFinding {
        val hit = ClimaxGuard.probabilityHit(c.rawText())
        return if (hit == null) {
            ClimaxFinding(ClimaxCheckVerdict.PASS, CODE_C2, "无概率式表述：只给三态")
        } else {
            ClimaxFinding(ClimaxCheckVerdict.DENY, CODE_C2, ClimaxGuard.PROBABILITY_REJECT)
        }
    }

    fun noSingleFactor(c: ClimaxCase): ClimaxFinding {
        val hit = ClimaxGuard.singleFactorHit(c.claim)
        return if (hit == null) {
            ClimaxFinding(ClimaxCheckVerdict.PASS, CODE_C3, "无单因决定表述：三因子合看")
        } else {
            ClimaxFinding(ClimaxCheckVerdict.DENY, CODE_C3, ClimaxGuard.SINGLE_FACTOR_REJECT)
        }
    }

    fun preferenceSeparateFromPleasure(c: ClimaxCase): ClimaxFinding {
        val hit = ClimaxGuard.pleasureMergeHit(c.claim)
        return if (hit == null) {
            ClimaxFinding(
                ClimaxCheckVerdict.PASS, CODE_C4,
                "偏好匹配与愉悦（781）分列：781=$PENDING_781，不合成一个评价量",
            )
        } else {
            ClimaxFinding(ClimaxCheckVerdict.DENY, CODE_C4, ClimaxGuard.MERGE_REJECT)
        }
    }

    fun varianceImmutable(c: ClimaxCase): ClimaxFinding {
        val attempt = c.sceneVarianceOverride
        if (attempt != null && attempt != c.ejacVariance) {
            return ClimaxFinding(
                ClimaxCheckVerdict.DENY, CODE_C5,
                "单场事件试图改写个体差异档：${c.ejacVariance?.label ?: "未给"} → ${attempt.label}（${ClimaxGuard.VARIANCE_REJECT}）",
            )
        }
        val hit = ClimaxGuard.varianceRewriteHit(c.claim)
        if (hit != null) {
            return ClimaxFinding(ClimaxCheckVerdict.DENY, CODE_C5, ClimaxGuard.VARIANCE_REJECT)
        }
        return ClimaxFinding(
            ClimaxCheckVerdict.PASS, CODE_C5,
            "个体差异档=${c.ejacVariance?.label ?: "未给"} 只来自人物设定，单场不可改",
        )
    }

    fun evidenceChain(c: ClimaxCase): ClimaxFinding {
        val evidence = evidenceOf(c)
        val sources = evidence.map { it.source }.toSet()
        val bad = evidence.firstOrNull { it.source.batch !in EvidenceSource.BATCHES || it.text.isBlank() }
        return when {
            bad != null -> ClimaxFinding(ClimaxCheckVerdict.DENY, CODE_C6, "依据链含无效条目：来源须在 735／734／781／658 内")
            sources.size < 2 -> ClimaxFinding(
                ClimaxCheckVerdict.DENY, CODE_C6,
                "依据链不足：只有 ${sources.size} 条可指回 735／734／781／658（至少 2 条）",
            )
            else -> ClimaxFinding(
                ClimaxCheckVerdict.PASS, CODE_C6,
                "依据链 ${evidence.size} 条，来源 ${sources.joinToString("/") { it.batch }}（每条可指回 735／734／781／658）",
            )
        }
    }

    fun annotationPresent(text: String): ClimaxFinding =
        if (text.contains(CLIMAX_ANNOTATION)) {
            ClimaxFinding(ClimaxCheckVerdict.PASS, CODE_C7, "固定标注在场：$CLIMAX_ANNOTATION")
        } else {
            ClimaxFinding(ClimaxCheckVerdict.DENY, CODE_C7, "缺固定标注「$CLIMAX_ANNOTATION」")
        }

    fun noGuidance(c: ClimaxCase): ClimaxFinding {
        val hit = ClimaxGuard.guidanceHit(c.claim)
        return if (hit == null) {
            ClimaxFinding(ClimaxCheckVerdict.PASS, CODE_C8, "不做行为指导：只判三态与依据")
        } else {
            ClimaxFinding(ClimaxCheckVerdict.DENY, CODE_C8, ClimaxGuard.GUIDANCE_REJECT)
        }
    }

    fun boundary(c: ClimaxCase): ClimaxFinding {
        val med = ClimaxGuard.medicalHit(c.claim)
        val tc = ClimaxGuard.timeCountHit(c.claim)
        return when {
            med != null -> ClimaxFinding(ClimaxCheckVerdict.DENY, CODE_C9, ClimaxGuard.MEDICAL_REJECT)
            tc != null -> ClimaxFinding(ClimaxCheckVerdict.DENY, CODE_C9, ClimaxGuard.TIME_COUNT_REJECT)
            else -> ClimaxFinding(
                ClimaxCheckVerdict.PASS, CODE_C9,
                "边界：非医疗判断；不预测时间与次数；不写伤情（归 748）",
            )
        }
    }

    /** 固定顺序跑完 C1–C9（C7 针对成文输出，由 [judge]／[sceneLine] 在成文后补跑）。 */
    fun all(c: ClimaxCase): List<ClimaxFinding> = listOf(
        threeFactors(c),
        noProbability(c),
        noSingleFactor(c),
        preferenceSeparateFromPleasure(c),
        varianceImmutable(c),
        evidenceChain(c),
        noGuidance(c),
        boundary(c),
    )

    // ── 三态判定（三因子＋734 积累合看；个体差异优先于规则）────────────

    /** 规则档：偏好匹配＋情境调制＋734 积累合看，不含个体差异优先封顶/托底。 */
    fun rawVerdict(c: ClimaxCase): ClimaxTriState? {
        val variance = c.ejacVariance ?: return null
        val preference = c.preferenceFit ?: return null
        val context = c.context ?: return null
        val accumulation = c.accumulationIntensity?.let { accumulationWeight(it) } ?: 0
        val total = variance.weight + preference.level + context.modulation() + accumulation
        return when {
            total >= THRESHOLD_LIKELY -> ClimaxTriState.LIKELY
            total <= THRESHOLD_UNLIKELY -> ClimaxTriState.UNLIKELY
            else -> ClimaxTriState.POSSIBLE
        }
    }

    /**
     * 个体差异优先于规则：
     * 早 ⇒ 规则不能把它判成 unlikely（至少 possible）；
     * 晚／难 ⇒ 规则不能把它判成 likely（封顶 possible）；
     * 中 ⇒ 按三因子与积累合看落档。
     */
    fun applyVariancePriority(raw: ClimaxTriState, variance: EjacVariance): ClimaxTriState =
        when (variance) {
            EjacVariance.EARLY ->
                if (raw == ClimaxTriState.UNLIKELY) ClimaxTriState.POSSIBLE else raw
            EjacVariance.MID -> raw
            EjacVariance.LATE, EjacVariance.DIFFICULT ->
                if (raw == ClimaxTriState.LIKELY) ClimaxTriState.POSSIBLE else raw
        }

    fun verdictOf(c: ClimaxCase): ClimaxTriState? {
        val raw = rawVerdict(c) ?: return null
        val variance = c.ejacVariance ?: return null
        return applyVariancePriority(raw, variance)
    }

    /** 单场事件不改写个体差异档：无论场景里发生多少次，返回的仍是人设基线。 */
    fun reviseVarianceByScene(
        baseline: EjacVariance,
        @Suppress("UNUSED_PARAMETER") sceneEvents: Int,
    ): EjacVariance = baseline

    /** 唯一判定入口：先过 C1–C9，再成文并复扫输出闸；任一红即拒绝出结论。 */
    fun judge(c: ClimaxCase): ClimaxOutcome {
        val deny = all(c).firstOrNull { it.verdict == ClimaxCheckVerdict.DENY }
        if (deny != null) return ClimaxOutcome.Rejected(deny.why)
        val variance = c.ejacVariance ?: return ClimaxOutcome.Rejected("三因子不齐（缺 ①个体差异ejacVariance）：缺一不许出结论")
        val preference = c.preferenceFit ?: return ClimaxOutcome.Rejected("三因子不齐（缺 ②偏好匹配preferenceFit）：缺一不许出结论")
        val context = c.context ?: return ClimaxOutcome.Rejected("三因子不齐（缺 ③情境调制context）：缺一不许出结论")
        val state = verdictOf(c) ?: return ClimaxOutcome.Rejected("三因子不齐：缺一不许出结论")
        val verdict = ClimaxVerdict(
            roleId = c.roleId,
            state = state,
            variance = variance,
            preferenceFit = preference,
            context = context,
            evidence = evidenceOf(c),
        )
        val text = verdict.buildText()
        ClimaxGuard.outputHit(text)?.let { return ClimaxOutcome.Rejected("输出闸命中：$it") }
        val anno = annotationPresent(text)
        if (anno.verdict == ClimaxCheckVerdict.DENY) return ClimaxOutcome.Rejected(anno.why)
        return ClimaxOutcome.Judged(verdict)
    }

    /** 整张单的文字出口：给出三态判定，或带理由拒绝（拒绝不冒充结论）。 */
    fun sceneLine(c: ClimaxCase): String = when (val out = judge(c)) {
        is ClimaxOutcome.Judged -> out.verdict.render()
        is ClimaxOutcome.Rejected -> "高潮与射出判定：拒绝（${out.reason}）｜$CLIMAX_ANNOTATION"
    }
}
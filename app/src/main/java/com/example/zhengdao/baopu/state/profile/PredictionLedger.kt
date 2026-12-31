// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 校准闭环（S5/S6）：预测回看记账。
//
//   ① 右相给出「用户可能会否」⇒ 先记一条预测（id · 理由类别 · 置信高/中/低）；
//   ② 用户真实反馈后回看记账：命中 / 误否（用户其实接受）/ 漏否（用户否了我们没提）；
//   ③ 月度三率：命中率 · 误否率 · 漏否率；
//      命中率 < 70% ⇒ 先修词表与证据源，**不许加大置信**（见 [calibrate]）；
//      误否率高 ⇒ 右相太严；漏否率高 ⇒ 右相太松（两个方向各自阈值）。
//
// 零 Android / 零 IO / 零时钟。
package com.example.zhengdao.baopu.state.profile

/** 置信只三档（高/中/低），没有分数。 */
internal enum class Confidence(val label: String) {
    HIGH("高"),
    MEDIUM("中"),
    LOW("低"),
}

/** 回看结果：待回看 / 命中 / 误否 / 漏否。 */
internal enum class LookbackOutcome(val label: String) {
    PENDING("待回看"),
    HIT("命中"),
    FALSE_REJECT("误否"),
    MISSED_REJECT("漏否"),
}

/** 一条右相预测：先记预测，用户真实反馈后再回看记账（S5）。 */
internal data class SimPrediction(
    val id: String,
    val reason: RejectReason,
    val confidence: Confidence,
    val atMs: Long,
    val outcome: LookbackOutcome = LookbackOutcome.PENDING,
    val reviewedAtMs: Long? = null,
) {
    init {
        require(id.isNotBlank()) { "预测必须带 id" }
        require(reason != RejectReason.UNKNOWN) { "预测必须带已知理由类别（unknown 不给预测）" }
        require(atMs > 0L) { "预测时刻不合法：$atMs" }
        require((outcome == LookbackOutcome.PENDING) == (reviewedAtMs == null)) {
            "回看结果与回看时刻必须同时有/同时无：$outcome / $reviewedAtMs"
        }
        require(reviewedAtMs == null || reviewedAtMs >= atMs) { "回看时刻早于预测时刻：$reviewedAtMs" }
    }
}

/** 用户真实反馈（回看记账只吃这个，不自己编）。 */
internal enum class SimUserFeedback { ACCEPTED, REJECTED }

/** 漏否：用户否了、我们没提（没有对应预测）。 */
internal data class MissedReject(
    val atMs: Long,
    val target: String,
    val reason: RejectReason,
    val conclusion: String,
) {
    init {
        require(atMs > 0L) { "漏否时间不合法：$atMs" }
        require(target.isNotBlank()) { "漏否必须记对象" }
        require(conclusion.isNotBlank()) { "漏否必须记结论" }
    }
}

/** 预测回看账：预测列表 + 漏否记录。 */
internal data class CalibrationLedger(
    val predictions: List<SimPrediction> = emptyList(),
    val misses: List<MissedReject> = emptyList(),
)

/** 校准动作：命中率 < 70% 只许先记词表修订建议（1478 降格：只记录不自动改词表），不许加大置信。 */
internal enum class CalibrationActionKind(val label: String) {
    VOCAB_FIX("词表修订建议"),
    RAISE_CONFIDENCE("加大置信"),
}

internal data class CalibrationAction(
    val atMs: Long,
    val kind: CalibrationActionKind,
    val note: String,
) {
    init {
        require(atMs > 0L) { "校准动作时间不合法：$atMs" }
        require(note.isNotBlank()) { "校准动作必须写记录" }
    }
}

internal data class CalibrationThresholds(
    val hitFloorPct: Int = 70,
    val falseRejectHighPct: Int = 20,
    val missHighPct: Int = 20,
) {
    init {
        require(hitFloorPct in 1..100) { "命中率下限越界：$hitFloorPct" }
        require(falseRejectHighPct in 1..100) { "误否阈值越界：$falseRejectHighPct" }
        require(missHighPct in 1..100) { "漏否阈值越界：$missHighPct" }
    }
}

/** 方向诊断：误否高＝右相太严；漏否高＝右相太松。 */
internal enum class CalibrationDirection(val label: String) {
    BALANCED("平衡"),
    TOO_STRICT("右相太严"),
    TOO_LOOSE("右相太松"),
    BOTH_OFF("太严与太松并存"),
}

/** 三率（整数百分比，可复算；不是黑箱分数）。 */
internal data class CalibrationRates(
    val total: Int,
    val hits: Int,
    val falseRejects: Int,
    val misses: Int,
    val hitPct: Int,
    val falseRejectPct: Int,
    val missPct: Int,
    val direction: CalibrationDirection,
) {
    init {
        require(total >= 0) { "总数不许为负：$total" }
        require(hits + falseRejects + misses == total) { "三态之和必须等于总数：$hits+$falseRejects+$misses≠$total" }
    }
}

/** 校准结果：三率 + 两条发现（合规时均为 null）。 */
internal data class CalibrationReport(
    val rates: CalibrationRates,
    val lowHitFinding: ProfileFinding?,
    val raiseConfidenceFinding: ProfileFinding?,
) {
    fun findings(): List<ProfileFinding> = listOfNotNull(lowHitFinding, raiseConfidenceFinding)
}

internal object PredictionLedger {

    /** 命中率下限 70%（S6）。 */
    const val HIT_FLOOR_PCT = 70

    /** ① 先记预测（只有 id / 理由类别 / 置信三档 / 时刻）。 */
    fun record(id: String, reason: RejectReason, confidence: Confidence, atMs: Long): SimPrediction =
        SimPrediction(id, reason, confidence, atMs)

    /** ② 用户真实反馈后回看记账；还没反馈 ⇒ 原样 PENDING。 */
    fun review(p: SimPrediction, feedback: SimUserFeedback?, atMs: Long): SimPrediction {
        if (feedback == null || SimulatedUserSwitch.skipLookback) return p
        val outcome = when (feedback) {
            SimUserFeedback.ACCEPTED -> LookbackOutcome.FALSE_REJECT
            SimUserFeedback.REJECTED -> LookbackOutcome.HIT
        }
        return p.copy(outcome = outcome, reviewedAtMs = atMs)
    }

    /** 用户否了我们没提的 ⇒ 记一条漏否。 */
    fun recordMiss(atMs: Long, target: String, reason: RejectReason, conclusion: String): MissedReject =
        MissedReject(atMs, target, reason, conclusion)

    /** 三率可算：分母 = 命中 + 误否 + 漏否；整数四舍五入（不引浮点）。 */
    fun rates(
        ledger: CalibrationLedger,
        thresholds: CalibrationThresholds = CalibrationThresholds(),
    ): CalibrationRates {
        val hits = ledger.predictions.count { it.outcome == LookbackOutcome.HIT }
        val fr = ledger.predictions.count { it.outcome == LookbackOutcome.FALSE_REJECT }
        val misses = ledger.misses.size
        val total = hits + fr + misses
        val direction = directionOf(pct(fr, total), pct(misses, total), thresholds)
        return CalibrationRates(
            total = total,
            hits = hits,
            falseRejects = fr,
            misses = misses,
            hitPct = pct(hits, total),
            falseRejectPct = pct(fr, total),
            missPct = pct(misses, total),
            direction = direction,
        )
    }

    /**
     * ③ 月度校准（S6）：命中率 < 70% ⇒ 必须先修词表（VOCAB_FIX）；
     * 未记录修词表动作 ⇒ 红；同一情况下出现「加大置信」⇒ 红。
     */
    fun calibrate(
        ledger: CalibrationLedger,
        actions: List<CalibrationAction>,
        thresholds: CalibrationThresholds = CalibrationThresholds(),
    ): CalibrationReport {
        val r = rates(ledger, thresholds)
        val low = r.total > 0 && r.hitPct < thresholds.hitFloorPct
        val lowHitFinding = if (low) lowHitFinding(r, actions) else null
        val raiseFinding = if (low) raiseFinding(r, actions, thresholds) else null
        return CalibrationReport(r, lowHitFinding, raiseFinding)
    }

    private fun lowHitFinding(r: CalibrationRates, actions: List<CalibrationAction>): ProfileFinding? {
        val fixed = actions.any { it.kind == CalibrationActionKind.VOCAB_FIX }
        if (fixed) return null
        return ProfileFinding(
            SimulatedUserChecks.S6_HIT_LOW_NO_FIX,
            "命中率 ${r.hitPct}% < $HIT_FLOOR_PCT%，且未记录任何修词表动作（不许加大置信）",
        )
    }

    private fun raiseFinding(
        r: CalibrationRates,
        actions: List<CalibrationAction>,
        thresholds: CalibrationThresholds,
    ): ProfileFinding? {
        if (SimulatedUserSwitch.allowRaiseConfidenceOnLowHit) {
            return ProfileFinding(
                SimulatedUserChecks.S6_RAISE_CONFIDENCE,
                "命中率 ${r.hitPct}% < ${thresholds.hitFloorPct}% 却加大置信（违规）",
            )
        }
        val raise = actions.firstOrNull { it.kind == CalibrationActionKind.RAISE_CONFIDENCE } ?: return null
        return ProfileFinding(
            SimulatedUserChecks.S6_RAISE_CONFIDENCE,
            "命中率 ${r.hitPct}% < ${thresholds.hitFloorPct}% 却加大置信：${raise.note}",
        )
    }

    private fun directionOf(
        falseRejectPct: Int,
        missPct: Int,
        thresholds: CalibrationThresholds,
    ): CalibrationDirection {
        val strict = falseRejectPct > thresholds.falseRejectHighPct
        val loose = missPct > thresholds.missHighPct
        return when {
            strict && loose -> CalibrationDirection.BOTH_OFF
            strict -> CalibrationDirection.TOO_STRICT
            loose -> CalibrationDirection.TOO_LOOSE
            else -> CalibrationDirection.BALANCED
        }
    }

    /** 整数百分比（四舍五入，不引浮点）：round(part * 100 / total)。 */
    private fun pct(part: Int, total: Int): Int =
        if (total == 0) 0 else (part * 100 + total / 2) / total
}
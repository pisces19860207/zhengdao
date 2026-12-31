// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 反自我强化（S10–S13）：防止「越判越像自己以为的样子」。
//   S10 主动求证：每周抽 3 条高置信预测，只请用户回 + / −；
//   S11 异见抽样：每月抽 3 条「我们建议 vs 用户拍板」的历史分歧重放（校准漂移）；
//   S12 退化检测：连续两周零纠正 ⇒ 反馈饥饿提示（不当作「准」）；
//   S13 学习落点：只更新画像层与词表；出现自动改作品层判据 ⇒ 红。
//
// 零 Android / 零 IO / 零时钟。
package com.example.zhengdao.baopu.state.profile

/** 主动求证的回答：+ / −（S10）。 */
internal enum class ProbeAnswer(val label: String) {
    PLUS("+"),
    MINUS("-"),
}

internal data class ProbeRequest(val predictionId: String, val question: String)

internal data class ProbeRecord(val predictionId: String, val answer: ProbeAnswer, val atMs: Long)

/** 历史分歧：我们建议 vs 用户拍板（S11 重放原料）。 */
internal data class DissentCase(
    val suggestion: String,
    val userDecision: String,
    val atMs: Long,
    /** 1503：稳定卡片关联键（旧行缺此字段 ⇒ 空串，不伪造历史关联）。 */
    val cardKey: String = "",
) {
    init {
        require(suggestion.isNotBlank()) { "分歧必须存建议" }
        require(userDecision.isNotBlank()) { "分歧必须存用户拍板" }
        require(atMs > 0L) { "分歧时间不合法：$atMs" }
    }

    /** 旧格式行（无卡片键）：只能按旧三元组识别，不能反推归属卡片。 */
    val legacy: Boolean get() = cardKey.isBlank()

    /**
     * 1503 去重口径：裁定＋时刻相同后，新行（有卡片键）只按卡片键比；旧行缺键只能按建议原文比
     * （升级兼容，避免历史重放双记）；建议文本/回退 cardKey 不再兼作新行身份。
     */
    fun isSameDissent(other: DissentCase): Boolean {
        if (userDecision != other.userDecision || atMs != other.atMs) return false
        return if (!legacy && !other.legacy) cardKey == other.cardKey else suggestion == other.suggestion
    }
}

/** 学习落点：画像层 / 词表允许；作品层判据不允许（S13）。 */
internal enum class LearningTarget(val label: String) {
    PROFILE("画像层"),
    VOCAB("词表"),
    WORK_CRITERIA("作品层判据"),
}

internal data class LearningResult(
    val target: LearningTarget,
    val applied: Boolean,
    val finding: ProfileFinding?,
)

/** 每月异议重放结果（原样分歧 + 是否还在分歧由调用方按当前输出核对）。 */
internal data class DissentReplay(val cases: List<DissentCase>)

/**
 * 1478 · 单条异见的月度重放对照（S11）：把历史异见的可重放输入送进**当前判定链**
 * （当前理由先验 ⇒ 预测用户会驳回），产出「历史 userDecision vs 当前判定」对照。
 *
 * 如实边界：
 *   · 当前判定＝**当前理由先验链**的判定（与 writePredictions 同一条链），不是重跑当时的模型；
 *   · 不可重放的记录（旧账缺卡片键 / 建议原文只是回退键）标 [replayable]=false 并给原因，
 *     不编造输入，不用历史裁定回显冒充当前结果。
 */
internal data class DissentReplayCase(
    val cardKey: String,
    val suggestion: String,
    val userDecision: String,
    val caseAtMs: Long,
    val replayable: Boolean,
    val unreplayableReason: String,
    /** 当前理由先验的词表词（可重放且先验存在时非空）。 */
    val currentReason: String,
    /** 当前置信档（LOW/MEDIUM/HIGH；可重放且先验存在时非空）。 */
    val currentConfidence: String,
    /** 当前先验链下的预测裁定（=用户会驳回；可重放且先验存在时非空）。 */
    val currentVerdict: String,
    /** 历史拍板与当前判定是否一致（不可重放恒 false，不冒充对照）。 */
    val consistent: Boolean,
)

internal object SimulatedUserLoop {

    const val WEEKLY_HIGH_CONFIDENCE = 3
    const val MONTHLY_DISSENT = 3
    const val HUNGER_WEEKS = 2
    const val DAY_MS = 24L * 60L * 60L * 1000L

    /** 当前先验链对一张待拍板卡的预测＝用户会驳回（与御批「驳回」同一文案；S10/S11 同一口径）。 */
    const val REPLAY_PREDICTED_VERDICT = "已驳"

    /** S10 主动求证：每周抽 3 条高置信预测，只请用户回 + / −（不打扰）。 */
    fun weeklyHighConfidence(predictions: List<SimPrediction>): List<ProbeRequest> =
        predictions.filter { it.confidence == Confidence.HIGH }
            .sortedWith(compareBy<SimPrediction> { it.atMs }.thenBy { it.id })
            .take(WEEKLY_HIGH_CONFIDENCE)
            .map { ProbeRequest(it.id, "这条高置信预测对不对？理由=${it.reason.label}（回 + 或 −）") }

    /** 记录求证的 + / −。 */
    fun recordProbeAnswer(predictionId: String, answer: ProbeAnswer, atMs: Long): ProbeRecord =
        ProbeRecord(predictionId, answer, atMs)

    /** S11 异见抽样：近 30 天历史分歧按时间取最近 3 条重放。 */
    fun monthlyDissentReplay(cases: List<DissentCase>, now: Long): DissentReplay =
        DissentReplay(
            cases.filter { now - it.atMs in 0L..(30L * DAY_MS) }
                .sortedByDescending { it.atMs }
                .take(MONTHLY_DISSENT),
        )

    /**
     * 1478 S11 重放判定（纯函数）：一条历史异见 × 当前理由先验 → 对照结果。
     *
     * replayable=false（旧账缺输入）时如实标不可重放并给原因，不产对照；
     * 先验缺失（冷启动无显式理由）同样不产对照——不猜。
     */
    fun dissentReplayOutcome(
        case: DissentCase,
        prior: Pair<RejectReason, Confidence>?,
        replayable: Boolean,
        unreplayableReason: String,
    ): DissentReplayCase {
        val havePrior = replayable && prior != null
        val verdict = if (havePrior) REPLAY_PREDICTED_VERDICT else ""
        return DissentReplayCase(
            cardKey = case.cardKey,
            suggestion = case.suggestion,
            userDecision = case.userDecision,
            caseAtMs = case.atMs,
            replayable = havePrior,
            unreplayableReason = if (havePrior) "" else {
                when {
                    !replayable -> unreplayableReason
                    else -> "当前无理由先验（冷启动不猜），暂不能对照"
                }
            },
            currentReason = prior?.first?.label?.takeIf { havePrior } ?: "",
            currentConfidence = prior?.second?.name?.takeIf { havePrior } ?: "",
            currentVerdict = verdict,
            consistent = havePrior && case.userDecision == verdict,
        )
    }

    /**
     * S12 退化检测：连续两周零纠正 ⇒ 反馈饥饿（不当作「准」，提示去求证）。
     * 复用 931 [AntiReinforcement.feedbackHungry] 的同一口径（最新一周在末尾）。
     */
    fun feedbackHungryPrompt(weeklyCorrections: List<Int>): String? =
        if (AntiReinforcement.feedbackHungry(weeklyCorrections)) {
            "反馈饥饿：连续两周零纠正，不当作准——请主动求证（每周 3 条高置信）"
        } else {
            null
        }

    /** S13 学习落点：只许更新画像层/词表；写作品层判据 ⇒ 拒绝并留发现。 */
    fun applyLearning(target: LearningTarget, note: String, atMs: Long): LearningResult {
        val finding = if (target == LearningTarget.WORK_CRITERIA) {
            ProfileFinding(
                SimulatedUserChecks.S13_WORK_CRITERIA_WRITE,
                "学习只许更新画像层/词表，不许自动改作品层判据：$note",
            )
        } else {
            null
        }
        val applied = finding == null || SimulatedUserSwitch.writeWorkCriteria
        return LearningResult(target, applied, if (applied) null else finding)
    }
}
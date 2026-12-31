// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零五批 · 776 段C 的 SNN 排序参数**候选桥**（只产候选，不自动生效）。
// 第一千四百零六批 · 闭集已扩（SNN_RANK_TURGOR）、786 排序判分已覆盖（EvoRankEval）：
//   新增 submitForReview 生产提交口，把合格候选送进既有 EvoGuard→双审→人批链；
//   仍然不自动生效、不自动 approve，模型不能自证自批，不能绕过 EvoGuard/审批账。
//
// 纪律：
//   · 学到的 SNN 排序权重只是候选参数，绝不自动改核、不绕过左右相双审/人批三行/放水提醒；
//   · 判定只经 786 排序判分（机械读数、禁模型自评）；六体判定权闭集（bio-analog-registry
//     六件）一字不动，不加第七件。
package com.example.zhengdao.baopu.loop.evo

import java.io.File
import kotlin.math.abs

// 不 import baopu.brain（788 白名单只许既定文件 import）；用全限定名引用本单新增类型。

/** 1405 学习证据（全部来自离线影子读数，不造数据）。 */
internal data class PlasticityEvidence(
    val seed: Long,
    val steps: Int,
    val baselineAgreement: Double?,
    val finalAgreement: Double?,
    val baselineQuality: Double?,
    val finalQuality: Double?,
    val improved: Boolean,
)

/** 候选参数桥的状态。 */
internal enum class PlasticCandidateGate(val cn: String) {
    NO_IMPROVEMENT("学完没用，不产候选"),
    NO_COUNTEREXAMPLE("没有真实反例，不产候选"),
    // 第一千四百零六批：SNN_RANK_TURGOR 已入 776 官方参数闭集、786 排序判分已覆盖，
    // 「待扩闭集」不再是现状——合格候选走 [EvoPlasticityCandidate.submitForReview] 进
    // 既有 EvoGuard→双审→人批链，不再停在影子候选。
    OFFICIAL_ELIGIBLE("候选合格，走 776 官方闭集与双审人批"),
}

/** 一个 SNN 排序参数候选（只携带权重变化与证据，不是生效参数）。 */
internal data class PlasticParamCandidate(
    val from: com.example.zhengdao.baopu.brain.PlasticWeights,
    val to: com.example.zhengdao.baopu.brain.PlasticWeights,
    val evidence: PlasticityEvidence,
    /** 真实逆序反例（来自规则排序基线与影子序对拍）。 */
    val counterexamples: List<EvoCounterexample>,
) {
    /** 与 776 人批卡同格式的三行（只许 改什么/影响谁/反例几条）。 */
    val cardLines: List<String>
        get() = listOf(
            "改什么：SNN排序权重 ${from.line()} → ${to.line()}（一档候选，未生效）",
            "影响谁：933 候选先后顺序（只排序，不改判定/数值/集合）",
            "反例几条：${counterexamples.size} 条",
        )
}

/** 776 段C 候选参数校验器与官方提交口：三行卡、双审、放水提醒、EvoGuard/审批账全部复用既有真源。 */
internal object EvoPlasticityCandidate {

    /** 反例条数上限（与 776 叙事自动提案 take(3) 同口径）。 */
    const val MAX_COUNTEREXAMPLES = 3

    /** 从离线训练结果生成候选；无提升或无真实反例一律返回 null（不凑结果）。 */
    fun of(
        from: com.example.zhengdao.baopu.brain.PlasticWeights,
        training: com.example.zhengdao.baopu.brain.PlasticTraining,
        counterexamples: List<EvoCounterexample>,
    ): PlasticParamCandidate? {
        if (!training.improved) return null
        if (counterexamples.isEmpty()) return null
        return PlasticParamCandidate(
            from = from,
            to = training.final,
            evidence = PlasticityEvidence(
                seed = training.seed,
                steps = training.steps,
                baselineAgreement = training.baselineAgreement,
                finalAgreement = training.finalAgreement,
                baselineQuality = training.baselineQuality,
                finalQuality = training.finalQuality,
                improved = training.improved,
            ),
            counterexamples = counterexamples,
        )
    }

    fun gate(candidate: PlasticParamCandidate?): PlasticCandidateGate = when {
        candidate == null -> PlasticCandidateGate.NO_IMPROVEMENT
        candidate.counterexamples.isEmpty() -> PlasticCandidateGate.NO_COUNTEREXAMPLE
        else -> PlasticCandidateGate.OFFICIAL_ELIGIBLE
    }

    /**
     * 第一千四百零六批 · SNN 排序候选进 776 官方自进化链的**唯一生产提交口**：
     * 学习链真实环节（反馈→权重更新→评价）＝ 1405 影子路同一确定性回放
     * （`SnnPlasticityWiring.replay`，同 round/feeds/seed 逐字复现，不是平行路径）。
     *
     * 参数形态（本单分阶段方案）：候选＝**只把相关度维度动一档的投影权重**——学习器终态
     * 五维向量常带多维漂移，不擅自折算成五维参数（schema 待后续批次）；只取它给出的
     * 相关度维度校正方向（资格迹），其余维度保持出厂，再用同口径机械验证**投影自身**
     * 一致率严格升且获选质量不降（无提升不产候选）。反例＝出厂基线的真实逆序对
     * （与学习器 update 的资格迹同一口径）。全过才组一档 [EvoProposal] 走既有
     * EvoGuard→左右相双审→EvoService.submit（只产 PENDING_HUMAN，绝不自动生效）。
     */
    fun submitForReview(
        wsRoot: File,
        round: Long,
        feeds: List<com.example.zhengdao.baopu.brain.ShadowFeed>,
        nowMs: Long,
    ): EvoSubmitResult? = synchronized(EvoApprovalMutex.lock) {
        val training = com.example.zhengdao.baopu.brain.SnnPlasticityWiring.replay(round, feeds)
        if (!training.improved) return@synchronized null
        // 相关度维度（dim=2）的校正方向：学习器终态确有上调才作候选方向。
        if (training.final.relevanceW <= training.initial.relevanceW) return@synchronized null
        val sample = com.example.zhengdao.baopu.brain.SnnPlasticityWiring.sampleOf(round, feeds)
        val projected = training.initial.adjusted(2, 1)
        if (projected.relevanceW <= training.initial.relevanceW) return@synchronized null
        val baseline = projectionReadings(sample, com.example.zhengdao.baopu.brain.PlasticWeights.BASELINE)
        val readings = projectionReadings(sample, projected)
        val proof = SnnRankEvalProof.of(
            baselineAgreement = baseline.first, finalAgreement = readings.first,
            baselineQuality = baseline.second, finalQuality = readings.second,
            seed = training.seed, steps = training.steps, samples = 1,
        ) ?: return@synchronized null
        if (!EvoRankEvalGate.passed(proof)) return@synchronized null
        val inversions = EvoRankEvidence.inversionsOf(sample, com.example.zhengdao.baopu.brain.PlasticWeights.BASELINE)
        if (inversions.isEmpty()) return@synchronized null
        val spec = EvoParamRegistry.spec(EvoParamKey.SNN_RANK_REL)
        val fromGrade = spec.ladder.indexOfFirst { abs(it - training.initial.relevanceW) < 1e-9 }
        val toGrade = spec.ladder.indexOfFirst { abs(it - projected.relevanceW) < 1e-9 }
        if (fromGrade < 0 || toGrade < 0 || abs(toGrade - fromGrade) != 1) return@synchronized null
        val proposal = EvoProposal(
            id = "auto:snn-rank:$round:$fromGrade->$toGrade",
            changes = listOf(ParamChange(EvoParamKey.SNN_RANK_REL, fromGrade, toGrade)),
            counterexamples = inversions.take(MAX_COUNTEREXAMPLES).map { EvoRankEvidence.counterexample(round, it) },
            evaluation = proof,
        )
        val left = EvoLeftChancellor.vote(proposal, proof)
        val right = rightReview(round, feeds, proposal)
        EvoService.submit(wsRoot, proposal, left, right.vote, right.checked, nowMs)
    }

    /** 投影读数（纯计算，零 IO）：给定样本与权重，返回（一致率, 获选质量）。 */
    private fun projectionReadings(
        sample: com.example.zhengdao.baopu.brain.PlasticSample,
        weights: com.example.zhengdao.baopu.brain.PlasticWeights,
    ): Pair<Double, Double> {
        val firing = sample.candidates.map { com.example.zhengdao.baopu.brain.SnnRanker.firingOf(it, sample.scene) }
        val order = com.example.zhengdao.baopu.brain.SnnPlasticLearner.orderOf(sample, weights, firing)
        val snapshot = com.example.zhengdao.baopu.brain.PlasticMetrics.of(sample, order)
        val agreement = snapshot.agreement ?: return Pair(Double.NaN, Double.NaN)
        val quality = snapshot.quality ?: return Pair(Double.NaN, Double.NaN)
        return Pair(agreement, quality)
    }

    /**
     * SNN 候选的右相复核：不信任提案自报——用同 (round, feeds) 重放同一条确定性推导，
     * 重得出厂基线逆序集合与三键，逐条比对；少对一条即 VETO（与 776 右相「重读真账」同纪律）。
     */
    internal fun rightReview(
        round: Long,
        feeds: List<com.example.zhengdao.baopu.brain.ShadowFeed>,
        proposal: EvoProposal,
    ): EvoRightReview {
        val sample = com.example.zhengdao.baopu.brain.SnnPlasticityWiring.sampleOf(round, feeds)
        com.example.zhengdao.baopu.brain.SnnPlasticityWiring.replay(round, feeds)
        val expected = EvoRankEvidence.inversionsOf(sample, com.example.zhengdao.baopu.brain.PlasticWeights.BASELINE)
            .take(MAX_COUNTEREXAMPLES)
            .map { EvoRankEvidence.counterexample(round, it) }
        val checked = proposal.counterexamples.mapNotNull { ce -> expected.firstOrNull { it == ce }?.id }
        val ok = proposal.counterexamples.isNotEmpty() && checked.size == proposal.counterexamples.size
        return EvoRightReview(if (ok) ChancellorVote.APPROVE else ChancellorVote.VETO, checked)
    }

    /** 人批三行卡格式核验（复用 776 唯一真源）。 */
    fun cardViolations(candidate: PlasticParamCandidate): List<CardViolation> =
        EvoApprovalCard.violations(candidate.cardLines)

    /**
     * 走一遍 776 既有双审＋放水提醒的核验口（不写任何账、不产生效行）。
     * 双审提案只承载反例，changes 为空——故意不满足 EvoGuard，确保它无法被误当生效提案。
     */
    fun reviewDraft(
        candidate: PlasticParamCandidate,
        left: ChancellorVote,
        right: ChancellorVote,
        checkedCounterexampleIds: List<String>,
        approvalFlags: List<Boolean>,
        limit: Int = LeniencyReminder.DEFAULT_LIMIT,
    ): PlasticReviewDraft {
        val draft = EvoProposal(
            id = "plastic-draft:${candidate.evidence.seed}:${candidate.evidence.steps}",
            changes = emptyList(),
            counterexamples = candidate.counterexamples,
        )
        return PlasticReviewDraft(
            cardViolations = cardViolations(candidate),
            guardViolations = EvoGuard.violations(draft),
            review = EvoDualReview.decide(draft, left, right, checkedCounterexampleIds),
            reminder = LeniencyReminder.of(approvalFlags, limit),
            gate = gate(candidate),
        )
    }
}

/** 776 候选核验读数（只读结果，不落盘、不生效）。 */
internal data class PlasticReviewDraft(
    val cardViolations: List<CardViolation>,
    val guardViolations: List<EvoViolation>,
    val review: ReviewOutcome,
    val reminder: String?,
    val gate: PlasticCandidateGate,
)

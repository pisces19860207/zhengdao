// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零五批 · 776 段C 的 SNN 排序参数**候选桥**（只产候选，不自动生效）。
//
// 纪律：
//   · 学到的 SNN 排序权重只是候选参数，绝不自动改核、不绕过左右相双审/人批三行/放水提醒；
//   · 776 现有 EvoParamKey 参数闭集未登记 SNN 排序键、786 判分器也不覆盖排序一致率
//     （三处钉死断言锁住闭集恰好三项），故本单不写 EvoLedger、不调 approveByUser、
//     不产生任何生效行，只把候选参数＋三行卡＋反例送进 776 既有流程的校验口；
//   · 六体判定权闭集（bio-analog-registry 六件）一字不动，不加第七件。
package com.example.zhengdao.baopu.loop.evo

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

/** 候选参数桥的状态：未登记闭集前一律停在候选，不进生效链。 */
internal enum class PlasticCandidateGate(val cn: String) {
    NO_IMPROVEMENT("学完没用，不产候选"),
    NO_COUNTEREXAMPLE("没有真实反例，不产候选"),
    WAITING_PARAM_REGISTRY("候选参数待扩 776 参数闭集并配 786 判分，未自动生效"),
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

/** 776 段C 候选参数校验器：复用既有三行卡、双审、放水提醒，不扩闭集不自动生效。 */
internal object EvoPlasticityCandidate {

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
        else -> PlasticCandidateGate.WAITING_PARAM_REGISTRY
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

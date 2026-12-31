// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零六批 · 786 排序判分（SNN 排序一致率/获选质量/真实逆序反例）。
//
// 纪律：
//   · 判分读数只能从 1405 确定性学习器的回放产出（[SnnRankEvalProof.fromTraining] 唯一构造口，
//     构造器私有）：同 round/feeds/seed 逐字可复现，禁模型自评、禁手填分数；
//   · 判定语义＝只看排序读数：一致率严格升且获选质量不降才算实际改善（与学习器
//     isImproved 同口径、同一组 1e-9 界），绝不碰 PASS/FAIL/UNVERIFIABLE/calc 数值；
//   · 反例＝规则序在前、影子序在后的真实逆序对，由 [inversionsOf] 从样本＋权重机械推导，
//     不造数据；右相复核用同一推导逐条对 id/输入/观察（不信任提案自报）；
//   · brain 包类型一律全限定引用（788 白名单纪律，不新增 import）。
package com.example.zhengdao.baopu.loop.evo

/** 一条真实逆序反例：规则序 [beforeId] 在前、影子序却落在 [afterId] 之后。 */
internal data class PlasticInversion(
    val beforeId: String,
    val afterId: String,
    /** 规则序里 before 领先 after 的位差（≥1）。 */
    val ruleGap: Int,
    /** 影子序里 before 落后 after 的位差（≥1）。 */
    val plasticGap: Int,
)

/** 786 排序判分读数（私有构造：只能由 [Companion.fromTraining] 从确定性学习器读数产出）。 */
internal data class SnnRankEvalProof private constructor(
    val grader: GraderAuthority,
    val baselineAgreement: Double,
    val finalAgreement: Double,
    val baselineQuality: Double,
    val finalQuality: Double,
    val seed: Long,
    val steps: Int,
    val samples: Int,
) : EvoEvalEvidence {

    fun line(): String =
        "agree=${fmt(baselineAgreement)}->${fmt(finalAgreement)}|" +
            "quality=${fmt(baselineQuality)}->${fmt(finalQuality)}|" +
            "seed=$seed|steps=$steps|samples=$samples"

    private fun fmt(v: Double): String =
        String.format(java.util.Locale.ROOT, "%.6f", v)

    companion object {
        private const val EPS = 1e-9

        /** 唯一构造口：只收确定性机械读数；任一读数缺失/非有限就不产证明，不猜不补。 */
        fun of(
            baselineAgreement: Double,
            finalAgreement: Double,
            baselineQuality: Double,
            finalQuality: Double,
            seed: Long,
            steps: Int,
            samples: Int,
        ): SnnRankEvalProof? {
            val ok = listOf(baselineAgreement, finalAgreement, baselineQuality, finalQuality).all { it.isFinite() }
            if (!ok) return null
            return SnnRankEvalProof(
                grader = GraderAuthority.SNN_RANK_786,
                baselineAgreement = baselineAgreement,
                finalAgreement = finalAgreement,
                baselineQuality = baselineQuality,
                finalQuality = finalQuality,
                seed = seed,
                steps = steps,
                samples = samples,
            )
        }

        fun agreementGain(proof: SnnRankEvalProof): Double = proof.finalAgreement - proof.baselineAgreement

        fun qualityDelta(proof: SnnRankEvalProof): Double = proof.finalQuality - proof.baselineQuality

        fun isImproved(proof: SnnRankEvalProof): Boolean =
            agreementGain(proof) > EPS && qualityDelta(proof) >= -EPS
    }
}

/** 排序判分三态闸：先判退步，再按与学习器同口径的严格升判实际改善；读数一致就是无改善。 */
internal object EvoRankEvalGate {

    fun verdict(proof: SnnRankEvalProof): EvoEvalVerdict = when {
        proof.finalAgreement < proof.baselineAgreement - 1e-9 ||
            proof.finalQuality < proof.baselineQuality - 1e-9 -> EvoEvalVerdict.REGRESSION
        SnnRankEvalProof.isImproved(proof) -> EvoEvalVerdict.ACTUAL_IMPROVEMENT
        else -> EvoEvalVerdict.NO_IMPROVEMENT
    }

    fun passed(proof: SnnRankEvalProof): Boolean = verdict(proof) == EvoEvalVerdict.ACTUAL_IMPROVEMENT

    fun failures(proof: SnnRankEvalProof): List<EvoEvalFail> = when (verdict(proof)) {
        EvoEvalVerdict.ACTUAL_IMPROVEMENT -> emptyList()
        EvoEvalVerdict.NO_IMPROVEMENT -> listOf(EvoEvalFail.NO_ACTUAL_IMPROVEMENT)
        EvoEvalVerdict.REGRESSION -> listOf(EvoEvalFail.HALLUCINATION_REGRESSION)
    }
}

/** 排序反例与证明的机械推导（全部来自真实样本与权重，零自造读数）。 */
internal object EvoRankEvidence {

    /**
     * 真实逆序对：规则序在前、影子序在后。确定性：按规则序枚举、按位差降序排，
     * 同输入逐字一致；位差与 1405 学习器 update 的逆序枚举同义（不另造一套口径）。
     */
    fun inversionsOf(
        sample: com.example.zhengdao.baopu.brain.PlasticSample,
        weights: com.example.zhengdao.baopu.brain.PlasticWeights,
    ): List<PlasticInversion> {
        val firing = sample.candidates.map { com.example.zhengdao.baopu.brain.SnnRanker.firingOf(it, sample.scene) }
        val order = com.example.zhengdao.baopu.brain.SnnPlasticLearner.orderOf(sample, weights, firing)
        val rulePos = sample.ruleOrder.withIndex().associate { it.value to it.index }
        val plasticPos = order.withIndex().associate { it.value to it.index }
        val out = ArrayList<PlasticInversion>()
        for (a in sample.ruleOrder) {
            for (b in sample.ruleOrder) {
                if (a == b) continue
                if (rulePos.getValue(a) < rulePos.getValue(b) && plasticPos.getValue(a) > plasticPos.getValue(b)) {
                    out += PlasticInversion(
                        beforeId = a,
                        afterId = b,
                        ruleGap = rulePos.getValue(b) - rulePos.getValue(a),
                        plasticGap = plasticPos.getValue(a) - plasticPos.getValue(b),
                    )
                }
            }
        }
        return out.sortedByDescending { it.plasticGap }
    }

    /** 反例三键（id/输入/观察）：round 进 id 与文本，右相用同推导逐字复核。 */
    fun counterexample(round: Long, inv: PlasticInversion): EvoCounterexample = EvoCounterexample(
        id = "snn-inv:$round:${inv.beforeId}:${inv.afterId}",
        input = "round=$round 规则序 ${inv.beforeId}→${inv.afterId}",
        observed = "影子序 ${inv.afterId}→${inv.beforeId}（落后 ${inv.plasticGap} 位）",
    )
}

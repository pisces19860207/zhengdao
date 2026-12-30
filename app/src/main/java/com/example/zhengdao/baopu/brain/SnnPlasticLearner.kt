// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零五批 · 离线可塑性学习规则（reward-modulated STDP 的离散档位实现）。
//
// 学习规则（只学排序）：
//   ① 用当前 [PlasticWeights] 给候选排影子序，与规则排序基线对拍出一致率与获选质量；
//   ② 与出厂基线读数比较得 RPE 三值反馈（+1/0/-1），映射成 [PlasticModulator]；
//   ③ 只调学习率/阈值/探索度，不裁决；对「规则序在前、影子序在后」的逆序对，
//      取突触前相对突触后优势最大的特征维度（放电/适应/相关/紧迫/规则），
//      按 reward 符号调整该维度全局权重 1 档并夹界（有界、离散、不发散）；
//   ④ 确定性 LCG 供探索探查，同 seed/步骤/读数逐位可回放；零 Random、零时钟、零 IO。
package com.example.zhengdao.baopu.brain

/** 一条可回放的训练步读数（seed/步骤/读数齐，逐字确定）。 */
internal data class PlasticStepReading(
    val step: Int,
    val sampleId: String,
    val reward: Int,
    val modulator: PlasticModulator,
    val agreement: Double?,
    val quality: Double?,
    val weights: PlasticWeights,
) {
    fun line(): String =
        "step=$step|sample=$sampleId|reward=$reward|mod=${modulator.name}|" +
            "agree=${fmt(agreement)}|quality=${fmt(quality)}|w=${weights.line()}"

    private fun fmt(v: Double?): String =
        if (v == null) "absent" else String.format(java.util.Locale.ROOT, "%.6f", v)
}

/** 一次离线训练的完整结果（基线/终态/每步读数/可回放行）。 */
internal data class PlasticTraining(
    val seed: Long,
    val initial: PlasticWeights,
    val final: PlasticWeights,
    val baselineAgreement: Double?,
    val finalAgreement: Double?,
    val baselineQuality: Double?,
    val finalQuality: Double?,
    val steps: Int,
    val history: List<PlasticStepReading>,
    val improved: Boolean,
) {
    fun replayLine(): String =
        "[SNN可塑性] seed=$seed|steps=$steps|" +
            "agree=${fmt(baselineAgreement)}->${fmt(finalAgreement)}|" +
            "quality=${fmt(baselineQuality)}->${fmt(finalQuality)}|" +
            "improved=${if (improved) "是" else "没用"}|w=${final.line()}"

    private fun fmt(v: Double?): String =
        if (v == null) "absent" else String.format(java.util.Locale.ROOT, "%.6f", v)
}

/** 离线学习器：输入样本/初始权重/seed/预算步数，输出确定性的影子权重与读数。 */
internal object SnnPlasticLearner {

    /** 独立 seed 0x5eed；与 788 同源，不共享主链随机源。 */
    const val DEFAULT_SEED = 0x5eedL

    /** 每个样本最多处理的逆序对（同预算对照的硬上限）。 */
    const val MAX_PAIRS_PER_SAMPLE = 12

    /** 确定性 LCG 步进（不引入 Random，逐位可回放）。 */
    fun nextSeed(current: Long): Long = (current * 1103515245L + 12345L) and 0x7fffffffL

    /** 按给定权重排影子序：同集合、稳定、原序兜底；firing 由调用方注入（复用 933）。 */
    fun orderOf(
        sample: PlasticSample,
        weights: PlasticWeights,
        firing: List<RankFiring>,
    ): List<String> {
        val sorted = sample.candidates.indices.sortedWith(
            compareByDescending<Int> { weights.score(sample.candidates[it], firing[it]) }
                .thenBy { it },
        )
        return sorted.map { sample.candidates[it].id }
    }

    /**
     * 离线训练入口（纯函数、无 IO、无时钟）。
     * @param maxSteps 同预算步数上限；样本不足时按实际样本数收敛。
     */
    fun learn(
        samples: List<PlasticSample>,
        initial: PlasticWeights = PlasticWeights.BASELINE,
        seed: Long = DEFAULT_SEED,
        maxSteps: Int = samples.size,
        firingOf: (RankCandidate, RankScene) -> RankFiring = SnnRanker::firingOf,
    ): PlasticTraining {
        require(maxSteps >= 0) { "预算步数不许为负：$maxSteps" }
        val prepared = samples.map { s ->
            val firing = s.candidates.map { firingOf(it, s.scene) }
            PlasticMetrics.requireSameOrder(s, s.ruleOrder, firing)
            Prepared(s, firing)
        }
        // 反馈参照恒为出厂基线（不是 initial）：否则 initial=BASELINE 时 reward 恒 0、永远学不动。
        val baselineSnaps = prepared.map {
            PlasticMetrics.of(it.sample, orderOf(it.sample, PlasticWeights.BASELINE, it.firing))
        }
        val baselineAgreement = PlasticMetrics.average(baselineSnaps) { it.agreement }
        val baselineQuality = PlasticMetrics.average(baselineSnaps) { it.quality }
        var weights = initial
        var rng = seed
        val history = ArrayList<PlasticStepReading>()
        val limit = minOf(maxSteps, prepared.size)
        for (step in 0 until limit) {
            val p = prepared[step]
            val order = orderOf(p.sample, weights, p.firing)
            val reward = PlasticMetrics.rewardOf(p.sample, order)
            val modulator = PlasticModulator.of(reward)
            rng = nextSeed(rng)
            weights = if (modulator.learningRate > 0) {
                update(p, weights, order, modulator, rng)
            } else {
                weights
            }
            val finalOrder = orderOf(p.sample, weights, p.firing)
            val finalSnap = PlasticMetrics.of(p.sample, finalOrder)
            history += PlasticStepReading(step, p.sample.id, reward, modulator, finalSnap.agreement, finalSnap.quality, weights)
        }
        val finalSnaps = prepared.map { PlasticMetrics.of(it.sample, orderOf(it.sample, weights, it.firing)) }
        val finalAgreement = PlasticMetrics.average(finalSnaps) { it.agreement }
        val finalQuality = PlasticMetrics.average(finalSnaps) { it.quality }
        return PlasticTraining(
            seed = seed,
            initial = initial,
            final = weights,
            baselineAgreement = baselineAgreement,
            finalAgreement = finalAgreement,
            baselineQuality = baselineQuality,
            finalQuality = finalQuality,
            steps = limit,
            history = history,
            improved = isImproved(baselineAgreement, finalAgreement, baselineQuality, finalQuality),
        )
    }

    /** 学完有没有用：一致率严格升且获选质量不降（绝不挑 seed 凑结果）。 */
    fun isImproved(
        a0: Double?,
        a1: Double?,
        q0: Double?,
        q1: Double?,
    ): Boolean {
        if (a0 == null || a1 == null || q0 == null || q1 == null) return false
        return a1 > a0 + 1e-9 && q1 >= q0 - 1e-9
    }

    private class Prepared(val sample: PlasticSample, val firing: List<RankFiring>)

    /** 一次 reward-modulated 离散更新：只动排序权重，最多 [MAX_PAIRS_PER_SAMPLE] 对。 */
    private fun update(
        p: Prepared,
        weights: PlasticWeights,
        order: List<String>,
        modulator: PlasticModulator,
        rng: Long,
    ): PlasticWeights {
        val rulePos = p.sample.ruleOrder.withIndex().associate { it.value to it.index }
        val plasticPos = order.withIndex().associate { it.value to it.index }
        // 规则序在原序之后才算逆序，所以必须枚举全部有序对（不能只扫 i<j）。
        val inversions = p.sample.candidates.indices.flatMap { i ->
            val a = p.sample.candidates[i]
            p.sample.candidates.indices.mapNotNull { j ->
                if (i == j) return@mapNotNull null
                val b = p.sample.candidates[j]
                val distance = plasticPos.getValue(a.id) - plasticPos.getValue(b.id)
                if (rulePos.getValue(a.id) < rulePos.getValue(b.id) && distance > 0) {
                    Triple(a, b, distance)
                } else {
                    null
                }
            }
        }.sortedByDescending { it.third }.take(MAX_PAIRS_PER_SAMPLE)
        var out = weights
        for ((a, b, _) in inversions) {
            val dim = dominantDim(a, p.firing[p.sample.candidates.indexOf(a)], b, p.firing[p.sample.candidates.indexOf(b)])
                ?: continue
            // reward 三值只经 modulator 调学习率/阈值/探索度；校正方向由逆序对资格迹给出。
            out = out.adjusted(dim.first, dim.second * modulator.learningRate)
        }
        if (modulator.explore > 0) {
            val dim = (rng % PlasticWeights.DIM_COUNT).toInt()
            val dir = if ((rng ushr 8) and 1L == 0L) 1 else -1
            out = out.adjusted(dim, dir * modulator.explore)
        }
        return out
    }

    /**
     * 资格迹：找能纠正逆序的维度。
     * 优先取「突触前 a 严格优于突触后 b」的最大优势维度（应加权）；
     * 全无优势时取「b 严格优于 a」的最大维度（应减权）；全相等返回 null 不更新。
     */
    private fun dominantDim(a: RankCandidate, fa: RankFiring, b: RankCandidate, fb: RankFiring): Pair<Int, Int>? {
        val diffs = intArrayOf(
            fa.turgorTier - fb.turgorTier,
            fa.adaptTier - fb.adaptTier,
            a.relevanceTier - b.relevanceTier,
            a.urgencyTier - b.urgencyTier,
            a.ruleTier - b.ruleTier,
        )
        var bestPos = -1
        var bestNeg = -1
        for (i in diffs.indices) {
            if (diffs[i] > 0 && (bestPos < 0 || diffs[i] > diffs[bestPos])) bestPos = i
            if (diffs[i] < 0 && (bestNeg < 0 || diffs[i] < diffs[bestNeg])) bestNeg = i
        }
        return when {
            bestPos >= 0 -> bestPos to 1
            bestNeg >= 0 -> bestNeg to -1
            else -> null
        }
    }
}

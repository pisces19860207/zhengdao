// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零五批 · SNN 排序可塑性 v0（只学排序 · 影子路 · 离线 · 默认关）。
//
// 边界：
//   · 本件只学「候选先后顺序」用的离散档位权重，绝不产生 PASS/FAIL/UNVERIFIABLE，
//     绝不改 calc 数值、候选集合、判定/事实/证据/授权/回滚语义；
//   · [PlasticWeights.BASELINE] 严格等价 933 的字典序（turgor 降序 → adapt 降序 → 原序），
//     证明：turgorW=4、adaptW=1，adapt 最大 3，故 4*(t1-t2)+(a1-a2) ≥ 1 > 0 当 t1>t2；
//   · 权重全是 Int 离散档位（人格/特征一路落档，不塞连续值）；
//   · 神经调质（RPE 三值 -1/0/+1）只调学习率/阈值/探索度，不裁决任何判定；
//   · 零随机源（确定性 LCG）、零时钟、零 IO、零 Android、零第三方框架。
package com.example.zhengdao.baopu.brain

/** 排序专用离散权重（全 Int 档位；下标即特征档，不做连续归一化）。 */
internal data class PlasticWeights(
    val turgorW: Int = 4,
    val adaptW: Int = 1,
    val relevanceW: Int = 0,
    val urgencyW: Int = 0,
    val ruleW: Int = 0,
) {
    init {
        require(turgorW in 0..6 && adaptW in 0..6) { "放电/适应权重只收 0..6" }
        require(relevanceW in 0..3 && urgencyW in 0..3 && ruleW in 0..3) { "候选权重只收 0..3" }
    }

    /** 纯整数排序分；同分由调用方按原序稳定兜底。 */
    fun score(candidate: RankCandidate, firing: RankFiring): Int =
        turgorW * firing.turgorTier +
            adaptW * firing.adaptTier +
            relevanceW * candidate.relevanceTier +
            urgencyW * candidate.urgencyTier +
            ruleW * candidate.ruleTier

    /** 逐字可回放的一行权重读数（只给档位，不给任何判定结论）。 */
    fun line(): String =
        "turgor=$turgorW,adapt=$adaptW,rel=$relevanceW,urg=$urgencyW,rule=$ruleW"

    /** 按维度取权重（0=放电 1=适应 2=相关 3=紧迫 4=规则）。 */
    fun at(dim: Int): Int = when (dim) {
        0 -> turgorW
        1 -> adaptW
        2 -> relevanceW
        3 -> urgencyW
        4 -> ruleW
        else -> error("权重维度越界：$dim")
    }

    /** 按维度调整 1 档并夹在合法界内，返回新权重（不可变）。 */
    fun adjusted(dim: Int, delta: Int): PlasticWeights = when (dim) {
        0 -> copy(turgorW = (turgorW + delta).coerceIn(0, 6))
        1 -> copy(adaptW = (adaptW + delta).coerceIn(0, 6))
        2 -> copy(relevanceW = (relevanceW + delta).coerceIn(0, 3))
        3 -> copy(urgencyW = (urgencyW + delta).coerceIn(0, 3))
        4 -> copy(ruleW = (ruleW + delta).coerceIn(0, 3))
        else -> error("权重维度越界：$dim")
    }

    companion object {
        /** 与 933 现有排序键严格等价的出厂权重；回滚即回到此值。 */
        val BASELINE: PlasticWeights = PlasticWeights()
        const val DIM_COUNT = 5
    }
}

/**
 * 神经调质（RPE 三值）：只调学习率/阈值/探索度，**不裁决**。
 *  [learningRate] 每步允许的更新档；[threshold] 误差门槛；[explore] 确定性探查档。
 */
internal enum class PlasticModulator(
    val rpe: Int,
    val learningRate: Int,
    val threshold: Int,
    val explore: Int,
) {
    NEGATIVE(-1, 1, 0, 0),
    NEUTRAL(0, 0, 1, 0),
    POSITIVE(1, 1, 1, 1);

    companion object {
        /** 只认三值，其余当场红（不把连续奖励偷渡进来）。 */
        fun of(reward: Int): PlasticModulator = when (reward) {
            -1 -> NEGATIVE
            0 -> NEUTRAL
            1 -> POSITIVE
            else -> error("神经调质只收 RPE 三值 -1/0/+1，收到 $reward")
        }
    }
}

/** 离线训练样本：候选＋上下文档位＋规则排序基线＋真反馈（均不来自本件自造）。 */
internal data class PlasticSample(
    val id: String,
    val candidates: List<RankCandidate>,
    val scene: RankScene,
    /** 规则排序基线（规则侧按既有档给出，SNN 只读它做对拍）。 */
    val ruleOrder: List<String>,
    /** 逐候选真反馈：+1 影子档与既有代理档一致 / -1 不一致 / 0 缺（absent 不造档）。 */
    val proxyFeedback: Map<String, Int>,
) {
    init {
        require(id.isNotBlank()) { "样本 id 不许为空" }
        require(candidates.map { it.id }.toSet() == ruleOrder.toSet() && candidates.size == ruleOrder.size) {
            "样本候选集与规则基线必须同集合"
        }
    }
}

/** 一次影子排序的读数快照（只用于度量，不参与任何判定）。 */
internal data class PlasticSnapshot(
    val agreement: Double?,
    val quality: Double?,
)

/**
 * 度量与反馈信号（什么算好）：
 *   · 一致率＝[RankAgreement.concordance]（规则排序基线 vs 影子排序，成对一致率）；
 *   · 获选质量＝影子 top-k 命中「真反馈 +1 候选」的比例；
 *     若本轮反馈全缺（无 +1/-1），退化为影子 top-k 命中「规则基线 top-k」的比例，
 *     绝不拿常量充读数；
 *   · 反馈信号 reward（什么算好）＝影子序 top-k 中真反馈之和的符号：
 *     被排到前列的候选，其影子放电档与既有代理档一致（+1）多于不一致（-1）⇒ +1，
 *     反之 ⇒ -1，相抵或全缺（absent 不造档）⇒ 0（RPE 三值，只调学习率/阈值/探索度）。
 */
internal object PlasticMetrics {

    const val TOP_K = 3

    fun of(sample: PlasticSample, order: List<String>): PlasticSnapshot = PlasticSnapshot(
        agreement = RankAgreement.concordance(sample.ruleOrder, order),
        quality = topKQuality(sample.ruleOrder, order, sample.proxyFeedback),
    )

    fun topKQuality(
        ruleOrder: List<String>,
        plasticOrder: List<String>,
        feedback: Map<String, Int>,
        k: Int = TOP_K,
    ): Double? {
        if (plasticOrder.size < 2) return null
        val take = minOf(k, plasticOrder.size)
        val positive = feedback.filter { it.value > 0 }.keys
        val hasFeedback = positive.isNotEmpty() || feedback.values.any { it < 0 }
        val expected = if (hasFeedback) positive else ruleOrder.take(take).toSet()
        return plasticOrder.take(take).count { it in expected }.toDouble() / take
    }

    /** 真反馈三值信号（来自 1440 既有代理档对拍，不来自任何自评或模型打分）。 */
    fun rewardOf(sample: PlasticSample, order: List<String>): Int {
        val take = minOf(TOP_K, order.size)
        var score = 0
        for (i in 0 until take) score += sample.proxyFeedback[order[i]] ?: 0
        return when {
            score > 0 -> 1
            score < 0 -> -1
            else -> 0
        }
    }

    fun average(items: List<PlasticSnapshot>, selector: (PlasticSnapshot) -> Double?): Double? {
        val values = items.mapNotNull(selector)
        return if (values.isEmpty()) null else values.average()
    }

    /** 断言排序只改顺序、不增删候选（对拍前先过同一把锁）。 */
    fun requireSameOrder(
        sample: PlasticSample,
        order: List<String>,
        firing: List<RankFiring>,
    ) {
        require(firing.size == sample.candidates.size) { "放电档数与候选数不符" }
        SnnRanker.requireSameSet(
            sample.candidates,
            sample.candidates.mapIndexed { i, c ->
                RankedCandidate(c, firing[i], i, "")
            },
        )
        require(order.toSet() == sample.candidates.map { it.id }.toSet() && order.size == sample.candidates.size) {
            "影子排序改变了候选集合"
        }
    }
}

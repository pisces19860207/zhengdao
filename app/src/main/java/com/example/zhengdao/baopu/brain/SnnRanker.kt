// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十三批 · 类脑排序器（SnnRanker）：**只排候选顺序，不做通过/否决判定**。
//
// 边界（派工单 933 一、三）：
//   · 输入＝候选列表（每项带 0..3 档位特征）＋ 上下文档位（values/states 已由
//     [PersonaTierMap] 落成档位，绝不塞连续值）；
//   · 输出＝排序后的候选（**同集合，不增删**，排序后逐 id 对账）；
//   · 稳定排序：放电特征档相同的候选按原序（绝不随机抖动）；
//     排序键＝放电档（turgor）降序 → 适应档（adapt）降序 → 原序；
//     兴奋度档已随 828 作废（膜电位非单调，当前无实现），1400 起不再参与排序与理由；
//   · 可解释：每项附「被提前的理由」——哪几个放电特征，**只给档，不给权重数值**；
//   · 确定性：同输入两次排序逐位一致；零随机源（拓扑种子在 788 的 ShadowNet）；
//   · 无训练路径：本文件没有可变权重、没有更新循环、没有学习入口；
//   · 开关：默认开（2026-12-16 用户定），不接任何用户设置项；只留兜底关参数。
//   · 1460：turgor 读数默认吃末尾 300ms 窗均值（稳定口径，本轮窗率导出）；
//     旧末窗单窗 rates.last() 留 TAIL_MEAN_READING_DEFAULT=false 一行回滚。
package com.example.zhengdao.baopu.brain

/** 排序开关：默认开；不读偏好、没有用户设置键（兜底关＝调用方显式传 false）。 */
internal object SnnRankSwitch {

    /** 默认开（用户 2026-12-16 定；原派工单「默认关」已被此条覆盖）。 */
    const val ENABLED_DEFAULT: Boolean = true

    /** 1460：true＝末尾 300ms 窗均值（默认稳定口径）；false＝旧末窗单窗 rates.last()（回滚开关）。 */
    const val TAIL_MEAN_READING_DEFAULT: Boolean = true
}

/**
 * 一个候选的档位特征（全部 0..3，离散档位；构造即校验，越界当场红）。
 *
 * [ruleTier] 是规则侧给的优先级档（只用于对拍与特征输入，不决定候选去留）。
 */
internal data class RankCandidate(
    val id: String,
    val relevanceTier: Int,
    val urgencyTier: Int,
    val ruleTier: Int,
) {
    init {
        require(id.isNotBlank()) { "候选 id 不许为空" }
        requireTier("相关度", relevanceTier)
        requireTier("紧迫度", urgencyTier)
        requireTier("规则档", ruleTier)
    }
}

/** 上下文档位：人格 values/states 进网络前的档位（由 [PersonaTierMap] 映射而来）。 */
internal data class RankScene(
    val valueTier: Int,
    val stateTier: Int,
) {
    init {
        requireTier("values 档", valueTier)
        requireTier("states 档", stateTier)
    }
}

/**
 * 一个候选的放电特征档（只给档，不给权重数值）。
 *
 * 1400：兴奋度档已移除——828 判定膜电位映射在 LIF 下非单调并作废，
 * 当前无实现；不再保留字段或 0 档哨兵冒充特征，排序与理由只认两个有效档。
 */
internal data class RankFiring(
    val turgorTier: Int,
    val adaptTier: Int,
)

/** 排序后的一项：候选＋放电特征档＋原序下标＋可解释理由。 */
internal data class RankedCandidate(
    val candidate: RankCandidate,
    val firing: RankFiring,
    val originalIndex: Int,
    val reason: String,
)

/** 排序结果：开关状态＋排好的候选（同集合由 [SnnRanker.rank] 内断言保证）。 */
internal data class RankResult(
    val enabled: Boolean,
    val ordered: List<RankedCandidate>,
) {
    /** 排完的 id 序列。 */
    fun ids(): List<String> = ordered.map { it.candidate.id }

    /** 是否真的改了序（与原序逐位比较）。 */
    val changed: Boolean
        get() = ordered.indices.any { i -> ordered[i].originalIndex != i }
}

/** 只做排序的类脑排序器。 */
internal object SnnRanker {

    /** 排序专用固定网络 id：同一网、同一 input 档 ⇒ 同一串放电（确定性）。 */
    private const val RANK_ZONE = "snn-rank"

    /**
     * 排序轮步数：与 788 同一整轮口径（1200 步＝6 个 100 ms 窗），
     * 这样 MapToTier 的切点才与实测稳态读数对齐；不改任何 LIF 参数。
     */
    private const val RANK_STEPS = LifParams.MAX_STEPS

    /**
     * 特征档之和（0..15）→ 刺激档（0..3）的**写死映射表**（下标即和，表长 16）。
     * 四档等宽分桶（每 4 个档位一档），只做档位分桶，不引入连续值；
     * 改表须走批（测试钉住表长与边界）。
     */
    private val STIMULUS_BUCKETS = intArrayOf(
        0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3,
    )

    /** 表长自检（测试用）。 */
    fun bucketTableSize(): Int = STIMULUS_BUCKETS.size

    /** 1460：尾均值窗数＝3×100ms＝300ms（828 实测口径，改窗长只动这行）。 */
    internal const val TAIL_MEAN_WINDOWS = 3

    /** 稳定读数：[round] 本轮真实窗率的末尾 [TAIL_MEAN_WINDOWS] 窗平均（窗不足取全部，单轮内导出）。 */
    internal fun tailMeanOf(round: ShadowRound) =
        round.windowRates.takeLast(TAIL_MEAN_WINDOWS).average()

    /** 候选＋上下文档位 → 刺激档（0..3）。 */
    fun stimulusTier(candidate: RankCandidate, scene: RankScene): Int {
        val sum = candidate.relevanceTier + candidate.urgencyTier + candidate.ruleTier +
            scene.valueTier + scene.stateTier
        return STIMULUS_BUCKETS[sum]
    }

    /**
     * 跑一次固定网络，取两套有效放电特征档（复用 788 的 ShadowNet/Encode/MapToTier，
     * 不改任何 LIF 参数）。828 作废的兴奋度档不入特征、不调用已下线的膜电位映射。
     * 1460：turgor 默认切在 [tailMeanOf] 稳定读数上；[tailMeanReading]=false 回落旧末窗单窗口径。
     */
    fun firingOf(
        candidate: RankCandidate,
        scene: RankScene,
        tailMeanReading: Boolean = SnnRankSwitch.TAIL_MEAN_READING_DEFAULT,
    ): RankFiring {
        val net = ShadowNet(RANK_ZONE)
        val round = net.runRound(Encode.currentOf(stimulusTier(candidate, scene)), RANK_STEPS)
        val turgorRate = if (tailMeanReading) tailMeanOf(round) else round.spikeRate
        return RankFiring(
            turgorTier = MapToTier.turgor(turgorRate),
            adaptTier = MapToTier.adaptation(round.adaptSlope),
        )
    }

    /**
     * 排序入口：同集合、稳定、可解释、确定性。
     *
     * @param candidates 原候选列表（顺序即原序）
     * @param scene 上下文档位（values/states 已落档）
     * @param enabled 默认开；显式 false 时原样返回（逐字节一致，兜底关）
     */
    fun rank(
        candidates: List<RankCandidate>,
        scene: RankScene,
        enabled: Boolean = SnnRankSwitch.ENABLED_DEFAULT,
    ): RankResult {
        if (!enabled) {
            val kept = candidates.mapIndexed { index, candidate ->
                RankedCandidate(candidate, RankFiring(0, 0), index, "")
            }
            return RankResult(false, kept)
        }
        val scored = candidates.mapIndexed { index, candidate ->
            RankedCandidate(candidate, firingOf(candidate, scene), index, "")
        }
        val sorted = scored.sortedWith(RANK_ORDER)
        val explained = sorted.mapIndexed { newIndex, item ->
            item.copy(reason = reasonOf(item, newIndex))
        }
        requireSameSet(candidates, explained)
        return RankResult(true, explained)
    }

    /** 只要排好的 id 序列（同集合断言的轻入口）。 */
    fun rankIds(
        candidates: List<RankCandidate>,
        scene: RankScene,
        enabled: Boolean = SnnRankSwitch.ENABLED_DEFAULT,
    ): List<String> = rank(candidates, scene, enabled).ids()

    /** 同集合断言：输入与输出的 id 多重集必须完全相等（多一个少一个当场红）。 */
    fun requireSameSet(input: List<RankCandidate>, output: List<RankedCandidate>) {
        val before = input.groupingBy { it.id }.eachCount()
        val after = output.groupingBy { it.candidate.id }.eachCount()
        require(before == after) { "排序改变了候选集合：$before -> $after" }
        require(input.size == output.size) { "排序改变了候选数：${input.size} -> ${output.size}" }
    }

    /**
     * 稳定比较：放电档（turgor）降序 → 适应档（adapt）降序 → 原序（同档保持原序）。
     * 1400：已作废的兴奋度档不再是排序键；内部可见仅供源码/行为测试直接钉住比较器。
     */
    internal val RANK_ORDER: Comparator<RankedCandidate> =
        compareByDescending<RankedCandidate> { it.firing.turgorTier }
            .thenByDescending { it.firing.adaptTier }
            .thenBy { it.originalIndex }

    /**
     * 可解释理由：只写两个有效放电特征档（不写任何权重数值）。
     * 被提前的候选明确写「被提前」；未提前照实写「未提前」；不再出现已作废的兴奋度档。
     */
    private fun reasonOf(item: RankedCandidate, newIndex: Int): String {
        val f = item.firing
        val head = if (newIndex < item.originalIndex) "被提前" else "未提前"
        return "$head：放电档=${f.turgorTier}，适应档=${f.adaptTier}"
    }
}

private fun requireTier(label: String, value: Int) {
    require(value in 0..MapToTier.TIER_MAX) { "$label 只收 0..${MapToTier.TIER_MAX}，收到 $value" }
}

/** 与规则排序的对拍读数：成对一致率（只数两序都有的候选对）。 */
internal object RankAgreement {

    /**
     * 成对一致率 = 规则序与 SNN 序方向一致的候选对 ÷ 全部候选对；0 对 ⇒ null（不造 0）。
     * 输入不是同集合 ⇒ 抛异常（对拍前先过同集合断言）。
     */
    fun concordance(ruleOrder: List<String>, snnOrder: List<String>): Double? {
        require(ruleOrder.toSet() == snnOrder.toSet() && ruleOrder.size == snnOrder.size) {
            "对拍两序必须是同一集合"
        }
        if (ruleOrder.size < 2) return null
        val snnPos = snnOrder.withIndex().associate { it.value to it.index }
        var same = 0
        var total = 0
        for (i in ruleOrder.indices) {
            for (j in i + 1 until ruleOrder.size) {
                total += 1
                if (snnPos.getValue(ruleOrder[i]) < snnPos.getValue(ruleOrder[j])) same += 1
            }
        }
        return same.toDouble() / total
    }
}
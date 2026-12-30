// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零五批 · SNN 排序可塑性的**影子路生产接线**（默认关、可回滚、可回放）。
//
// 接在哪：TriggerWiring.onRunSettled 末尾一行旁路，默认关；开启时消费 1440 生产给源
//   BrainFeedSource.memoryRoot / roundOf / feedsOf 已经算好的真实读数（轮次/物类档/刺激档/时长），
//   不自己解析账根、不自己构造 ShadowFeed、不参与产出 ran 计数。
//
// 只学排序：读 1440 既有的 `proxyTier` 与 933 `SnnRanker.firingOf` 的放电档做真反馈
//   （同档 +1 / 异档 -1 / 缺 0），与规则排序基线对拍出一致率与获选质量，
//   沿 [SnnPlasticLearner] 更新影子权重并追加脑影可塑性.jsonl；
//   **绝不调用** CardDecision / LeftPhaseBridge / RightChancellorBridge / ChancellorGate，
//   现行排序（SnnRanker.rank）与 PASS/FAIL/UNVERIFIABLE 判定边界逐字节不动。
package com.example.zhengdao.baopu.brain

import java.io.File

/** 默认关的影子排序可塑性接线件（进程内影子权重，不进主链）。 */
internal object SnnPlasticityWiring {

    /** 默认关：与 933 排序开关默认开相反，关闭时一步不跑、不建目录、不写盘。 */
    const val ENABLED_DEFAULT = false

    const val SNAPSHOT_HEAD = "[SNN可塑性]"
    const val ABSENT = "$SNAPSHOT_HEAD absent"

    @Volatile
    private var snapshot: String = ABSENT

    @Volatile
    private var currentWeights: PlasticWeights = PlasticWeights.BASELINE

    /** 只读回显（未跑/已回滚 ⇒ absent）。 */
    fun snapshotLine(): String = snapshot

    /** 当前影子排序权重（出厂即 BASELINE）。 */
    fun weights(): PlasticWeights = currentWeights

    /** 一键回滚：权重回出厂基线、回显清 absent；不删既有影子账。 */
    fun rollback() {
        currentWeights = PlasticWeights.BASELINE
        snapshot = ABSENT
    }

    /**
     * 轮末影子入口：关 ⇒ 立即返回 0，零读零写。
     * 开 ⇒ 用真实 feeds 构造 1 条离线样本学一步，落一行可塑性影子账，返回写行数。
     * 写盘失败抛给外层 safe 兜底，绝不把收工链带下去。
     */
    fun onRunSettled(
        root: File,
        round: Long,
        feeds: List<ShadowFeed>,
        enabled: Boolean = ENABLED_DEFAULT,
    ): Int {
        snapshot = ABSENT
        if (!enabled) return 0
        rollback()
        if (feeds.isEmpty()) return 0
        val training = replay(round, feeds, currentWeights)
        currentWeights = training.final
        ShadowRecorder.under(root).recordPlasticity(root, round, training)
        snapshot = "$SNAPSHOT_HEAD 轮=$round｜写=1｜${training.replayLine()}"
        return 1
    }

    /**
     * 纯计算回放口（零 IO、不改内存权重）：同 (round, feeds, initial) 逐字一致。
     * 训练样本完全由 1440 真实读数构成，规则排序基线只按既有档给出。
     */
    fun replay(
        round: Long,
        feeds: List<ShadowFeed>,
        initial: PlasticWeights = PlasticWeights.BASELINE,
    ): PlasticTraining {
        val sample = sampleOf(round, feeds)
        return SnnPlasticLearner.learn(
            samples = listOf(sample),
            initial = initial,
            seed = SnnPlasticLearner.DEFAULT_SEED xor round,
            maxSteps = 1,
            firingOf = SnnRanker::firingOf,
        )
    }

    /** 由 1440 真实 feeds 构造 1 条离线样本；真反馈＝影子放电档与既有代理档是否同档。 */
    fun sampleOf(round: Long, feeds: List<ShadowFeed>): PlasticSample {
        val scene = RankScene(0, feeds.maxOf { it.stimulusTier })
        val candidates = feeds.map {
            RankCandidate(
                id = it.zoneId,
                relevanceTier = it.proxyTier,
                urgencyTier = it.stimulusTier,
                ruleTier = it.proxyTier,
            )
        }
        val ruleOrder = candidates.indices.sortedWith(
            compareByDescending<Int> { candidates[it].ruleTier }
                .thenByDescending { candidates[it].relevanceTier }
                .thenByDescending { candidates[it].urgencyTier }
                .thenBy { it },
        ).map { candidates[it].id }
        val feedback = candidates.associate { c ->
            val firing = SnnRanker.firingOf(c, scene)
            val proxy = feeds.first { it.zoneId == c.id }
            c.id to if (firing.turgorTier == proxy.proxyTier) 1 else -1
        }
        return PlasticSample("round:$round", candidates, scene, ruleOrder, feedback)
    }
}

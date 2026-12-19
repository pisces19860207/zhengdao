// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十一批 · 调解器接画像（读后**仍须 ≥2 选项**）。
//
// 为什么要写死「≥2」：调解器读画像的目的只能是**少打扰、给更省力的选项**，
// 不能变成「画像说你只要这一个」——单选项就是替用户做决定（W3/F2）。
// 所以本桥无论怎么读画像，产出的选项表都补足到至少两条；
// 画像只影响「先给哪一条」，不影响「有没有得选」。
//
// 零 Android / 零 IO / 零时钟。
package com.example.zhengdao.baopu.state.profile

import com.example.zhengdao.baopu.brain.PersonaTierMap
import com.example.zhengdao.baopu.brain.RankCandidate
import com.example.zhengdao.baopu.brain.RankScene
import com.example.zhengdao.baopu.brain.SnnRankSwitch
import com.example.zhengdao.baopu.brain.SnnRanker
import com.example.zhengdao.baopu.worldmodel.RankDirection

/** 调解器给出的选项表＋一句依据（依据必须指到显式权重项）。 */
internal data class MediatorOptions(
    val options: List<String>,
    val why: String,
)

internal object MediatorProfileBridge {

    /** 兜底两条：任何情况下都留「换件事」与「存档」这两条退路。 */
    val FALLBACKS = listOf("换件事", "存档，下次继续")

    /**
     * 读画像后给选项。
     *
     * @param base 调用方原本要给的选项（可能 0/1/多条）
     * @return 至少两条；V2 打开（变异）时只留一条——W3/F2 必须咬住。
     */
    fun optionsAfterReading(
        values: UserValues,
        state: UserState,
        base: List<String>,
        enabled: Boolean = SnnRankSwitch.ENABLED_DEFAULT,
    ): MediatorOptions {
        val top = values.top().line()

        if (ProfileRuleSwitch.allowSingleOption) {
            val only = (base + FALLBACKS).firstOrNull() ?: "继续"
            return MediatorOptions(listOf(only), "只给一条（违规）：$top")
        }

        val merged = (base + FALLBACKS)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        // 没空时只留两条最短退路，但**绝不少于两条**。
        val options = if (state.busy) merged.take(2) else merged
        val ranked = if (!enabled) options else rankOptions(options, base, values, state)
        val note = if (enabled && ranked != options) {
            "；SNN优先级：只改呈报先后，不增删选项"
        } else {
            ""
        }
        return MediatorOptions(
            options = ranked,
            why = "读画像后仍给 ${ranked.size} 条（权重项 $top 只用来排先后，不用来删选项）$note",
        )
    }

    /** 用 SNN 排选项顺序：同集合、稳定、确定性；特征全部是档位（无连续值）。 */
    private fun rankOptions(
        options: List<String>,
        base: List<String>,
        values: UserValues,
        state: UserState,
    ): List<String> {
        if (options.size <= 1) return options
        val baseSet = base.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val scene = RankScene(
            valueTier = PersonaTierMap.valueTier(values.top().level),
            stateTier = PersonaTierMap.stateTier(
                state.pressure.ordinal,
                state.mood.ordinal,
                state.timeBudget.ordinal,
            ),
        )
        // 1418 方向裁定：urgencyTier 取单一真源 RankDirection.effortTier（短=高）；
        // ruleTier 的 index 编码去掉改中性档。relevanceTier 保留「是否在 base 里」的
        // 业务语义（那不是下标，是让用户原本要的选项优先于兜底退路）。
        val candidates = options.mapIndexed { index, option ->
            RankCandidate(
                id = "opt:$index",
                relevanceTier = if (option in baseSet) 2 else 1,
                urgencyTier = RankDirection.effortTier(option),
                ruleTier = RankDirection.NEUTRAL_RULE,
            )
        }
        val result = SnnRanker.rank(candidates, scene, enabled = true)
        return result.ordered.map { options[it.originalIndex] }
    }
}

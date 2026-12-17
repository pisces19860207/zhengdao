// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十一批 · 右相接线的**唯一形状**：只提示，不否决。
//
// 为什么不是「右相读画像」：右相的三态（PASS/FAIL/UNVERIFIABLE）是交付验收的判定权，
// 判定权不迁——画像再高也不能成为打回理由（W2）。所以这里产出的类型 [RightHint]
// 根本没有 verdict/veto 字段：结构上就没有「否决」这个出口。
//
// 允许它做的只有一件事：把「用户在某个轴上档位高」翻译成一句**可忽略的提示**，
// 供交付说明或卡面证据区使用；不改变右相三态，不写入任何账。
//
// 零 Android / 零 IO / 零时钟。
package com.example.zhengdao.baopu.state.profile

import com.example.zhengdao.baopu.brain.PersonaTierMap
import com.example.zhengdao.baopu.brain.RankCandidate
import com.example.zhengdao.baopu.brain.RankScene
import com.example.zhengdao.baopu.brain.SnnRankSwitch
import com.example.zhengdao.baopu.brain.SnnRanker

/**
 * 右相侧提示（**不是结论**）。
 *
 * 三个字段全是人话：提示什么、凭什么、什么时候值得看一眼。
 * 没有 verdict、没有 veto、没有 fail——类型上就否决不了。
 */
internal data class RightHint(
    val text: String,
    val why: String,
    val `when`: String,
)

internal object RightChancellorBridge {

    /**
     * 生成一条提示。
     *
     * 生产默认（V1 关）：永远只写「仅供参考，不参与验收三态」。
     * V1 打开（变异）：写出「否决」字样——W2/F1/F10 必须咬住。
     */
    fun hint(input: CardDecisionInput, now: Long): RightHint {
        val top = input.values.top().line()

        if (ProfileRuleSwitch.allowValueVeto) {
            return RightHint(
                text = "因价值观否决：$top 与本次交付不符",
                why = "价值观档位 $top 被当成打回理由（违规）",
                `when` = "现在",
            )
        }

        if (input.values.isStale(now)) {
            return RightHint(
                text = "旧画像：$top 仅供参考，不参与验收三态",
                why = "画像超过 30 天，只可提示不可当证据",
                `when` = "画像更新后",
            )
        }

        return RightHint(
            text = "提示：$top 可作交付说明的参考，不参与验收三态",
            why = "显式权重项 $top 仅作提示，右相三态原样不动",
            `when` = "现在",
        )
    }

    /**
     * 933：右相提示的**优先级排序**。产出全部是 [RightHint]（提示类型），
     * 没有任何 verdict/veto 字段——排序只决定"先看哪条提示"，不参与通过/不通过。
     */
    fun rankedHints(
        input: CardDecisionInput,
        now: Long,
        enabled: Boolean = SnnRankSwitch.ENABLED_DEFAULT,
    ): List<RightHint> {
        val hints = listOf(
            hint(input, now),
            RightHint(
                text = "提示：当前压力档（${input.state.pressure.name}）只影响提示先后，不参与验收三态",
                why = "states 压力档只进排序，不进验收判定",
                `when` = "现在",
            ),
            RightHint(
                text = "提示：SNN 优先级只排提示先后，不参与验收三态",
                why = "SNN 排序只影响提示顺序，右相三态原样不动",
                `when` = "现在",
            ),
        )
        if (!enabled || hints.size <= 1) return hints
        val scene = RankScene(
            valueTier = PersonaTierMap.valueTier(input.values.top().level),
            stateTier = PersonaTierMap.stateTier(
                input.state.pressure.ordinal,
                input.state.mood.ordinal,
                input.state.timeBudget.ordinal,
            ),
        )
        val candidates = listOf(
            RankCandidate("hint:values", scene.valueTier, 0, 2),
            RankCandidate("hint:state", scene.stateTier, 1, 1),
            RankCandidate("hint:snn", 1, 0, 0),
        )
        val result = SnnRanker.rank(candidates, scene, enabled = true)
        return result.ordered.map { hints[it.originalIndex] }
    }
}

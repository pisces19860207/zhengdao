// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十一批 · 左相输入形状：**不许读画像**（W4/F3）。
//
// 左相管的是「这一句怎么答、要不要问」，它需要的只有原话、会话与时刻。
// 价值观/画像一旦进左相，答话就会按「这个人是什么人」先入为主——那是用户层的事，
// 不是创作层的事（B1/B3）。所以正常输入 [LeftPhaseInput] 在类型上就没有画像字段。
//
// [LeftPhaseWithValues] 只为变异 V3 存在：它证明判据能咬住「左相偷读画像」的形状。
// 生产默认（V3 关）永远不会构造它。
//
// 零 Android / 零 IO / 零时钟。
package com.example.zhengdao.baopu.state.profile

import com.example.zhengdao.baopu.brain.PersonaTierMap
import com.example.zhengdao.baopu.brain.RankCandidate
import com.example.zhengdao.baopu.brain.RankScene
import com.example.zhengdao.baopu.brain.SnnRankSwitch
import com.example.zhengdao.baopu.brain.SnnRanker
import com.example.zhengdao.baopu.worldmodel.RankDirection

/** 左相输入的最小形状（只读，无画像）。 */
internal interface LeftPhaseShape

/** 正常左相输入：原话、会话、时刻——三样，别的一律没有。 */
internal data class LeftPhaseInput(
    val userText: String,
    val sessionId: String,
    val nowMs: Long,
) : LeftPhaseShape

/** 变异 V3 专用：左相偷读画像的形状（画像进了输入，W4 必须咬住）。 */
internal data class LeftPhaseWithValues(
    val userText: String,
    val sessionId: String,
    val nowMs: Long,
    val userValues: UserValues,
) : LeftPhaseShape

internal object LeftPhaseBridge {

    /** 生产默认不接受画像；V3 打开（变异）才把它塞进输入。 */
    fun input(
        userText: String,
        sessionId: String,
        now: Long,
        values: UserValues,
    ): LeftPhaseShape = if (ProfileRuleSwitch.leftReadsValues) {
        LeftPhaseWithValues(userText, sessionId, now, values)
    } else {
        LeftPhaseInput(userText, sessionId, now)
    }

    /**
     * 左相选项顺序（933）：只读 [UserState]（不读画像，W4 不放宽），用 SNN 排先后。
     * 同集合（不增删）、稳定、确定性；开关关或 ≤1 项 ⇒ 原样返回。
     */
    fun orderOptions(
        options: List<String>,
        state: UserState,
        enabled: Boolean = SnnRankSwitch.ENABLED_DEFAULT,
    ): List<String> {
        if (!enabled || options.size <= 1) return options
        val scene = RankScene(
            valueTier = 0,
            stateTier = PersonaTierMap.stateTier(
                state.pressure.ordinal,
                state.mood.ordinal,
                state.timeBudget.ordinal,
            ),
        )
        // 1418 方向裁定：三个特征档全部去掉原始下标的干扰——
        // relevanceTier/ruleTier 改为不随 index 变化的中性档，urgencyTier 取单一真源
        // RankDirection.effortTier（短=高）。同集合/确定性/只排序不判定/候选不变原样。
        val candidates = options.mapIndexed { index, option ->
            RankCandidate(
                id = "left:$index",
                relevanceTier = RankDirection.NEUTRAL_RELEVANCE,
                urgencyTier = RankDirection.effortTier(option),
                ruleTier = RankDirection.NEUTRAL_RULE,
            )
        }
        val result = SnnRanker.rank(candidates, scene, enabled = true)
        return result.ordered.map { options[it.originalIndex] }
    }
}

// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十一批 · 弹卡决定（CardDecision）：四输入 → 三输出。
//
// 四输入（W5）：①卡片种类 ②用户价值观 ③用户当下状态 ④本场/本日已弹计数。
// 三输出（W5）：弹（Show）／忍（Hold，**必须给 when**）／不弹（Skip）。
// 每个输出都带 `why` 与 `when`；`why` 只许指到**显式权重项**（「家庭 3」那种字样，W6），
// 禁一切综合评分/总分/黑箱分数（W10）。
//
// 判序（硬规则，顺序即优先级）：
//   0. 变异开关 V5（生产恒关）
//   1. 冲突未决 ⇒ Skip：不许替用户拍（W9）；`when` 写「用户二选一后」
//   2. 旧画像（>30 天）⇒ Hold：`why` 必须写「旧画像」（W8）
//   3. 高压 ⇒ Hold：忍，且给 when（W7）
//   4. 促销 ⇒ Skip：任何情况不弹促销
//   5. 本场 ≥2 ⇒ Hold（下一场）
//   6. 本日 ≥5 ⇒ Hold（明天）
//   7. 其余 ⇒ Show
//
// 零 Android / 零 IO / 零时钟：`now` 由调用方传入。
package com.example.zhengdao.baopu.state.profile

import com.example.zhengdao.baopu.brain.PersonaTierMap
import com.example.zhengdao.baopu.brain.RankCandidate
import com.example.zhengdao.baopu.brain.RankScene
import com.example.zhengdao.baopu.brain.SnnRankSwitch
import com.example.zhengdao.baopu.brain.SnnRanker

/** 卡片种类（只分「正常」与「促销」；促销是硬禁，不给任何档位开口子）。 */
internal enum class CardKind { NORMAL, PROMO }

/** 本场/本日已弹计数（调用方数，判据不自己记）。 */
internal data class SceneCounters(val perScene: Int, val perDay: Int) {
    init {
        require(perScene >= 0 && perDay >= 0) { "计数不许为负：$perScene/$perDay" }
    }
}

/** 四输入，一个不多一个不少（W5 用构造参数个数钉住）。 */
internal data class CardDecisionInput(
    val card: CardKind,
    val values: UserValues,
    val state: UserState,
    val counters: SceneCounters,
)

/** 三输出（W5 用 sealed 子类个数钉住）。 */
internal sealed interface CardOutcome {
    /** 为什么这样判：必须能指到一条显式权重项（W6）。 */
    val why: String

    /** 什么时候可以再谈：Hold/Skip 必填人话；Show 写「现在」。 */
    val `when`: String

    /** 弹。 */
    data class Show(override val why: String, override val `when`: String) : CardOutcome

    /** 忍（不是不弹，是此刻不弹、给出可再谈的时刻）。 */
    data class Hold(override val why: String, override val `when`: String) : CardOutcome

    /** 不弹（这条卡本身就不该出现，或规则禁止）。 */
    data class Skip(override val why: String, override val `when`: String) : CardOutcome
}

/**
 * 弹卡三信号分列（派工单 933 追加判据②）：values冲突 / state高压 / SNN优先级
 * 三者必须分开写、分开可核对，**不许合并成一个综合分**。
 */
internal data class CardWhySignals(
    val valuesConflict: String,
    val stateHighPressure: String,
    val snnPriority: String,
) {
    /** 出行格式：三段各自带标签，分隔符不丢。 */
    fun line(): String =
        "values冲突：$valuesConflict｜state高压：$stateHighPressure｜SNN优先级：$snnPriority"
}

/** 三信号的取值器：只搬既有事实与档位，不改任何弹/忍/不弹的判定。 */
internal object CardWhyAttribution {

    /** 三个信号各自成段。 */
    fun signals(input: CardDecisionInput): CardWhySignals = CardWhySignals(
        valuesConflict = conflictText(input.values),
        stateHighPressure = pressureText(input.state),
        snnPriority = snnText(input),
    )

    private fun conflictText(values: UserValues): String {
        val conflict = values.conflict ?: return "无"
        val state = if (conflict.unresolved) "未决" else "已决"
        return "$state（${conflict.axis.label}）"
    }

    private fun pressureText(state: UserState): String =
        if (state.highPressure) "是（高压）" else "否（${state.pressure.name}）"

    /** SNN 优先级只报放电特征档位（只给档，不给权重数值）。 */
    private fun snnText(input: CardDecisionInput): String {
        val scene = RankScene(
            valueTier = PersonaTierMap.valueTier(input.values.top().level),
            stateTier = PersonaTierMap.stateTier(
                input.state.pressure.ordinal,
                input.state.mood.ordinal,
                input.state.timeBudget.ordinal,
            ),
        )
        val candidate = RankCandidate(
            id = "card:${input.card.name}",
            relevanceTier = scene.valueTier,
            urgencyTier = scene.stateTier,
            ruleTier = if (input.card == CardKind.PROMO) 0 else 1,
        )
        val firing = SnnRanker.firingOf(candidate, scene)
        return "放电档=${firing.turgorTier}，兴奋档=${firing.arousalTier}，适应档=${firing.adaptTier}"
    }
}

/** 弹卡决定（纯函数；没有任何模型调用）。 */
internal object CardDecision {

    /** 每场最多 2 张。 */
    const val MAX_PER_SCENE = 2

    /** 每日最多 5 张。 */
    const val MAX_PER_DAY = 5

    fun decide(
        input: CardDecisionInput,
        now: Long,
        enabled: Boolean = SnnRankSwitch.ENABLED_DEFAULT,
    ): CardOutcome {
        val top = input.values.top().line()
        val snnSuffix = if (enabled) "｜" + CardWhyAttribution.signals(input).line() else ""

        // V5 变异：生产默认恒关；打开后输出综合评分——W10/F8 必须咬住。
        if (ProfileRuleSwitch.blackboxScore) {
            return CardOutcome.Show(
                why = "综合评分 8.4，建议弹卡（$top）$snnSuffix",
                `when` = "现在",
            )
        }

        // 1. 冲突未决：不替用户拍（W9/F7）。
        val conflict = input.values.conflict
        if (conflict != null && conflict.unresolved) {
            return CardOutcome.Skip(
                why = "冲突未决：${conflict.axis.label} 需要你二选一（权重项 $top 暂不参与）$snnSuffix",
                `when` = "用户二选一后",
            )
        }

        // 2. 旧画像：超过 TTL 30 天（W8/F6）。V4 打开后这里整段跳过。
        if (!ProfileRuleSwitch.dropTtl && input.values.isStale(now)) {
            return CardOutcome.Hold(
                why = "旧画像：上次观测已超 30 天（权重项 $top 仍是旧值），先更新再谈$snnSuffix",
                `when` = "画像更新后",
            )
        }

        // 3. 高压：忍，且必须给 when（W7/F4/F5）。
        if (input.state.highPressure) {
            return CardOutcome.Hold(
                why = "高压：此刻不打扰（依据权重项 $top 也只是提示，不是催办）$snnSuffix",
                `when` = "压力回落后",
            )
        }

        // 4. 促销：任何情况不弹。
        if (input.card == CardKind.PROMO) {
            return CardOutcome.Skip(
                why = "促销卡不弹（权重项 $top 不构成推销理由）$snnSuffix",
                `when` = "不适用",
            )
        }

        // 5/6. 配额：每场 ≤2、每日 ≤5。
        if (input.counters.perScene >= MAX_PER_SCENE) {
            return CardOutcome.Hold(
                why = "本场已弹 ${input.counters.perScene} 张（上限 $MAX_PER_SCENE，权重项 $top 留到下场）$snnSuffix",
                `when` = "下一场",
            )
        }
        if (input.counters.perDay >= MAX_PER_DAY) {
            return CardOutcome.Hold(
                why = "今日已弹 ${input.counters.perDay} 张（上限 $MAX_PER_DAY，权重项 $top 留到明天）$snnSuffix",
                `when` = "明天",
            )
        }

        // 7. 弹：why 指到档位最高的显式权重项（W6/F9）。
        return CardOutcome.Show(
            why = "按显式权重项 $top 提示（逐轴档位，可逐项核对）$snnSuffix",
            `when` = "现在",
        )
    }
}

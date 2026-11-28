// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十一批 · 反自我强化（画像不能越用越像自己以为的样子）。
//
// 三条硬配额（⑤）：
//   ① 每周抽 3 条**高置信**条目向用户求证——高置信只按**证据条数 ≥3 且用户还没确认**判定，
//      不是模型自评分数（W10 同一口径）；
//   ② 每月拿 3 条**异见**（用户纠正过的记录）重放——只放用户说过「不对」的那几条；
//   ③ 连续两周**零纠正** ⇒ 反馈饥饿：画像可能在自我循环，必须主动找反例。
//
// 零 Android / 零 IO / 零时钟：`now` 由调用方传入。
package com.example.zhengdao.baopu.state.profile

/** 一条待求证的画像条目（只有计数与布尔，没有分数）。 */
internal data class EvidenceItem(
    val id: String,
    /** 支撑这条的证据条数（≥3 才算高置信）。 */
    val evidenceCount: Int,
    /** 用户是否已经明确确认过；确认过的不再打扰。 */
    val userConfirmed: Boolean,
)

/** 一条用户纠正（异见重放的原料；`line` 是人话原样，不做摘要）。 */
internal data class Correction(
    val atMs: Long,
    val axis: UserValueAxis?,
    val line: String,
)

/** 一周的反自我强化计划（三条配额各自给结果）。 */
internal data class AntiReinforcementPlan(
    /** 本周要拿去求证的条目 id（目标 3 条，不足按实有）。 */
    val weeklyProbes: List<String>,
    /** 本月要重放的异见（目标 3 条，不足按实有）。 */
    val monthlyDissent: List<String>,
    /** 连续两周零纠正 ⇒ true。 */
    val feedbackHungry: Boolean,
)

internal object AntiReinforcement {

    const val WEEKLY_PROBES = 3
    const val MONTHLY_DISSENT = 3
    const val HUNGER_WEEKS = 2
    const val HIGH_CONFIDENCE_EVIDENCE = 3
    const val DAY_MS = 24L * 60L * 60L * 1000L

    /** 高置信且未被用户确认的条目，按证据条数降序取 3 条。 */
    fun weeklyProbes(items: List<EvidenceItem>): List<String> = items
        .filter { it.evidenceCount >= HIGH_CONFIDENCE_EVIDENCE && !it.userConfirmed }
        .sortedByDescending { it.evidenceCount }
        .take(WEEKLY_PROBES)
        .map { it.id }

    /** 近 30 天的用户纠正，取最近 3 条（按时刻降序）。 */
    fun monthlyDissent(corrections: List<Correction>, now: Long): List<String> = corrections
        .filter { now - it.atMs in 0L..(30L * DAY_MS) }
        .sortedByDescending { it.atMs }
        .take(MONTHLY_DISSENT)
        .map { it.line }

    /**
     * 连续两周零纠正。
     *
     * @param weeklyCorrections 每周纠正条数，**最新一周在末尾**；不足两周一律 false（还没资格判饥饿）。
     */
    fun feedbackHungry(weeklyCorrections: List<Int>): Boolean {
        if (weeklyCorrections.size < HUNGER_WEEKS) return false
        return weeklyCorrections.takeLast(HUNGER_WEEKS).all { it == 0 }
    }

    /** 三条配额一次算完（调用方只读这一份计划）。 */
    fun plan(
        items: List<EvidenceItem>,
        corrections: List<Correction>,
        weeklyCorrections: List<Int>,
        now: Long,
    ): AntiReinforcementPlan = AntiReinforcementPlan(
        weeklyProbes = weeklyProbes(items),
        monthlyDissent = monthlyDissent(corrections, now),
        feedbackHungry = feedbackHungry(weeklyCorrections),
    )
}

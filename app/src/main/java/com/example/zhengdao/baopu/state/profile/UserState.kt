// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十一批 · 用户当下状态（心境 / 压力 / 时间预算）。
//
// 与价值观分开的理由：价值观是「这个人长期看重什么」，状态是「这一刻还能不能被打扰」。
// 两者都属用户层（不进虚构世界模型），但判断顺序不同——状态是闸，价值观只是提示依据。
//
// 零 Android / 零 IO / 零时钟。
package com.example.zhengdao.baopu.state.profile

/** 心境（只三档；不存情绪明细，不做情绪识别）。 */
internal enum class UserMood { CALM, TIRED, IRRITABLE }

/** 压力（**高压是硬闸**：一律忍，不许弹，且必须给 when）。 */
internal enum class UserPressure { LOW, MEDIUM, HIGH }

/** 时间预算（紧/没有时间时，卡要更短或干脆不弹）。 */
internal enum class UserTimeBudget { PLENTY, TIGHT, NONE }

/**
 * 用户当下状态。
 *
 * 三个字段都是**枚举**，没有「压力分 0–100」这种可调分数——W10 禁黑箱，
 * 状态也不许变成一个说不清来路的数字。
 */
internal data class UserState(
    val mood: UserMood = UserMood.CALM,
    val pressure: UserPressure = UserPressure.LOW,
    val timeBudget: UserTimeBudget = UserTimeBudget.PLENTY,
) {
    /** 高压：弹卡闸的最高优先级（仅次于未决冲突）。 */
    val highPressure: Boolean get() = pressure == UserPressure.HIGH

    /** 明显没空：时间预算没有，或心境已经烦。 */
    val busy: Boolean get() = timeBudget == UserTimeBudget.NONE || mood == UserMood.IRRITABLE
}

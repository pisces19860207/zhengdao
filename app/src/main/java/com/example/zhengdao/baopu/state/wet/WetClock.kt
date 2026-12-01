// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十七批 · 固定拍钟：与 730 同一拍口径（固定步长、步上限、整数毫档）。
// 1/3/6 是 726 派工单的**计划口径（未合）**，溯源见 889；不可把它写成已实现的口径。
// 726 落地后须回读核对；本包不引用、不修改 726/730 源码，也不把计划口径写成已实现的口径。
// 注（889 溯源核对 2026-11-29）：核对结论＝726 派工单原文（§一①）只有快/中/慢三档名与节拍数概念，
// 未写 1/3/6 数值；数值系已合代码（730 起）自定的工程假设 · 726 合入 ⇒ 核对口径与数值，区间变则回填。
package com.example.zhengdao.baopu.state.wet

import com.example.zhengdao.baopu.science.time.Clock
import com.example.zhengdao.baopu.science.time.RealClock

/**
 * 拍与毫档的常量集中处，源码里不散落 MagicNumber。
 * 拍是无量纲刻度，不给秒；毫档是整档的千分刻度，不给长度/体积。
 *
 * 1032：从"域内自带节拍的 object"收编为"统一 [Clock] 注入的类"。
 * 原有常量、1/3/6 预算和所有静态调用点一律不动（它们移到 companion，调用写法逐字不变）；
 * 新增的钟口只提供回放刻度，不新增任何物理间隔、不改任何阈值（边界：不做时间推进器，等 923 契约）。
 */
internal class WetClock(
    /** 生产默认真实钟；单测给 FixedClock。 */
    private val clock: Clock = RealClock,
) {
    companion object {
        /** 固定步长：1 拍。 */
        const val DT = 1

        /** 一次推进上限 6 拍，与 730 的最慢恢复预算同口径。 */
        const val MAX_STEPS = 6

        /** 判据②的三拍时间夹具。 */
        const val DRY_CHECK_BEATS = 3

        /** 每整档的毫档刻度。 */
        const val PER_GRADE = 1000

        /** 湿身上限：三档。 */
        const val WET_MAX = 3 * PER_GRADE

        /** 偏温上限：两档。 */
        const val WARM_MAX = 2 * PER_GRADE

        /** 最慢的衰减也保底每拍半个档：三拍后必降一整档以上。 */
        const val MIN_DECAY = PER_GRADE / 2

        /** 726 派工单计划口径（未合，见 889）：快一拍 / 中三拍 / 慢六拍。 */
        private val RECOVERY_BEATS = intArrayOf(1, 3, 6)

        fun recoveryBeats(level: Int): Int = RECOVERY_BEATS[level.coerceIn(0, RECOVERY_BEATS.lastIndex)]
    }

    /**
     * 注入钟的单调读数（1032）：只作为回放刻度喂给既有 `advance(beats)`。
     * 1 单调毫秒 = 1 拍刻度仅是测试驱动约定，**不是新增物理间隔**；
     * DT=1 / MAX_STEPS=6 / 1-3-6 预算 / PER_GRADE 常量全未改。
     */
    fun beatsSince(sinceUptime: Long): Int =
        (clock.uptimeMillis() - sinceUptime).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    /** 注入钟的墙钟读数（1032）：供需要与落库时刻对齐的调用点，语义与系统墙钟同义。 */
    fun nowMillis(): Long = clock.nowMillis()
}

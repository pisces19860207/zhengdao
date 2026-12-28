// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百三十批 P0 · 参数唯一真源：时间步/子步上限/τ/边界/旧版开关集中一处。
// 全部常量为 ○ 工程参数：不代表人体实测值，不代表真实响应时间，只用于档位方向与一致性。
package com.example.zhengdao.baopu.state.thermo

internal object ThermoModelConfig {

    /** 模型版本：834 与快照记录可读，不随单次输入变化。 */
    const val MODEL_VERSION = "thermo-p0-2026-12-25"

    /** P1 演化内核版本：只给新内核快照用；P0 旧契约版本号不动。 */
    const val EVOLVE_MODEL_VERSION = "thermo-p1-2026-12-26"

    // ── 时间与推进（○ 工程参数，无量纲拍刻度；不给秒） ──────────────────
    /** 固定步长：1 拍（旧 [ThermoClock.DT]）。 */
    const val DELTA_TIME_TICKS = 1

    /** 一次推进最多 6 拍（旧 [ThermoClock.MAX_STEPS]）。 */
    const val SUBSTEP_LIMIT = 6

    /** 装载时间常数：1 拍（○ 工程假设，对应旧提睾第 1 拍抬升）。 */
    const val TAU_LOAD_TICKS = 1

    /** 恢复时间常数：3 拍（○ 工程假设，对应旧生产恢复档 level=1）。 */
    const val TAU_RECOVER_TICKS = 3

    /** 趋势窗口：最多覆盖 6 拍（Tick 计数，不是秒/分钟）。 */
    const val TREND_WINDOW_TICKS = 6

    /** 旧恢复预算（拍）：快 1 / 中 3 / 慢 6，与 [ThermoClock.recoveryBeats] 逐项一致。 */
    val RECOVERY_BEATS: List<Int> = listOf(1, 3, 6)

    /**
     * 1518 P2 真实七机制开关：默认关，关时走 LEGACY，旧路径逐字节不变。
     * ○ 工程参数：只控制接线路径，不代表任何人体实测值。
     */
    const val REAL_SEVEN_ENABLED_DEFAULT = false

    /** 1518 P2 快照版本号；P0/P1 版本号不动。 */
    const val P2_MODEL_VERSION = "thermo-p2-2026-12-29"

    // ── 内部刻度与边界（○ 工程参数） ──────────────────────────────────
    /** 每整档 1000 毫档（旧 [ThermoClock.PER_GRADE]）。 */
    const val PER_GRADE_MILLI = 1000

    /** 湿膜上限 3000 毫档（旧 [ThermoClock.FILM_MAX]）。 */
    const val FILM_MAX_MILLI = 3000

    /** 温度偏移上限 ±1000 毫档（旧 [ThermoClock.TEMP_MAX]）。 */
    const val TEMP_MAX_MILLI = 1000

    /** 温度偏移全跨度 2000 毫档（-1000..+1000）。 */
    const val TEMP_SPAN_MILLI = 2000

    /** 湿膜每拍分量的毫档单位：100（旧 PER_GRADE / 10）。 */
    const val FILM_DELTA_UNIT_MILLI = 100

    /** 温度每拍趋近步长：500 毫档（旧 PER_GRADE / 2）。 */
    const val TEMP_STEP_MILLI = 500

    /** 提睾顶点：3000 毫档（旧 3 * PER_GRADE）。 */
    const val LIFT_TOP_MILLI = 3000

    /** 档域：0..3 档；血管可见 0..2 档。 */
    const val GRADE_MIN = 0
    const val GRADE_MAX = 3
    const val SURFACE_WET_MAX = 3
    const val SURFACE_COLOR_MAX = 3
    const val SURFACE_VESSEL_MAX = 2

    /** 中性基线档（旧 [EvalBase.LEVEL]）。 */
    const val EVAL_BASE_LEVEL = 1

    /** 内层定点域：0..100（只给内部 MechanismState，不外泄）。 */
    const val FIXED_MIN = 0
    const val FIXED_MAX = 100

    /** 索引/步号下界与首步：纯计数，不是时间。 */
    const val INDEX_MIN = 0
    const val STEP_INDEX_MIN = 1

    // ── 914 P1 演化内核（○ 工程参数；Tick 刻度，不是秒） ──────────────────
    /** 内层 0–100 定点：每 1 单位 100 个最小刻度（两位小数精度，仅内核内部）。 */
    const val EVOLVE_FIXED_SCALE = 100

    /** 内层 0–100 定点满量程（100 × 100 = 10000）。 */
    const val EVOLVE_FIXED_MAX = FIXED_MAX * EVOLVE_FIXED_SCALE

    /** 1 Tick 拆成 1000 毫 Tick（只做等长子步整除，不是秒）。 */
    const val EVOLVE_TICK_SCALE = 1000

    /** 最大子步 0.25 Tick = min(τ)=1 Tick 的 1/4（配置构造期复核）。 */
    const val EVOLVE_MAX_SUBSTEP_MILLI_TICKS = 250

    /** 骤变速率上限：每 Tick 单状态最多变化 20/100（配置上限）。 */
    const val EVOLVE_MAX_STEP_CHANGE_UNITS = 20

    /**
     * 单次 advance/recover 的 dtTicks 硬上限（1512；Tick 计数，不是秒）。
     * 依据：旧路径单次最多 [SUBSTEP_LIMIT]=6 拍、趋势窗 6 拍、τ_recover=3 拍；
     * 现有测试最大单步为 10 拍（10× 时间步）；取 64 拍留足余量，
     * 同时默认子步下最多 [EVOLVE_MAX_SUBSTEPS]=256 个子步（约 2 KiB），单次分配有界。
     * 更大跨度须由调用方拆成多次推进（每批生成真实一步，保留步历史与置信度）。
     */
    const val EVOLVE_MAX_ADVANCE_TICKS = 64

    /**
     * 单次 advance/recover 的最多子步数（1512）。
     * 默认 0.25 拍/子步时恰为 64 / 0.25 = 256；配置更小 maxSubStepTicks 时更早触发拒绝，
     * 有效 dt 上限 = min([EVOLVE_MAX_ADVANCE_TICKS], EVOLVE_MAX_SUBSTEPS × maxSubStepTicks)。
     */
    const val EVOLVE_MAX_SUBSTEPS = 256

    /** 趋势稳定带：窗口净变化不足 1/100 记 stable（○ 工程假设）。 */
    const val EVOLVE_TREND_STABLE_UNITS = 1

    /** 退化/恢复基线：0 档（内层 0/100 定点）。 */
    const val EVOLVE_BASELINE_UNITS = 0

    /**
     * 单步缺失输入导致的置信度下降档数（按缺失项个数，最多降到 UNKNOWN）。
     * 仅用于观测完整度语义的 ADVANCE 重算；RECOVER 无新观测，沿用原置信度。
     */
    const val EVOLVE_CONFIDENCE_DROP_PER_MISSING = 1

    /** 置信度分档阈值（○ 工程假设，按缺失项个数分档）。 */
    const val CONFIDENCE_MEDIUM_MAX_MISSING = 2
    const val CONFIDENCE_LOW_MAX_MISSING = 4

    /** 量级守卫：输入档与输出档相差超过 2 档必须有显著事件。 */
    const val MAX_MAGNITUDE_JUMP = 2

    // ── 旧七机制方向表的数值权重（○ 工程参数，值逐项等于旧实现） ──────
    const val FILM_HUMIDITY_DRY = -3
    const val FILM_HUMIDITY_NORMAL = -2
    const val FILM_HUMIDITY_HUMID = 1
    const val FILM_HUMIDITY_SATURATED = 2

    const val FILM_WIND_STILL = 0
    const val FILM_WIND_BREEZE = -1
    const val FILM_WIND_WINDY = -2
    const val FILM_WIND_GUSTY = -3

    const val FILM_MEDIUM_NONE = 0
    const val FILM_MEDIUM_WATER = 2
    const val FILM_MEDIUM_SAND = -1
    const val FILM_MEDIUM_WET_CLOTH = 2

    const val FILM_THERMAL_COOL = 0
    const val FILM_THERMAL_MILD = 0
    const val FILM_THERMAL_WARM = 1
    const val FILM_THERMAL_HOT = 1

    /** 温度偏移初值目标（毫档）：偏凉 -1 档 / 适中 0 / 偏暖 +1 / 偏热 +1。 */
    const val TEMP_TARGET_COOL_MILLI = -1000
    const val TEMP_TARGET_MILD_MILLI = 0
    const val TEMP_TARGET_WARM_MILLI = 1000
    const val TEMP_TARGET_HOT_MILLI = 1000

    /** 方向聚合步值：升 +1 / 降 -1 / 平 0（只用于方向，不给物理量）。 */
    const val DIRECTION_STEP_UP = 1
    const val DIRECTION_STEP_DOWN = -1
    const val DIRECTION_STEP_FLAT = 0

    // ── 旧版开关（默认旧行为；新契约并行） ─────────────────────────────
    /** 默认走旧路径；新契约默认关。 */
    const val LEGACY_ENABLED_DEFAULT = true
    const val NEW_CONTRACT_ENABLED_DEFAULT = false

    /** 旧恢复预算读取：非法档钳在快/慢两端。 */
    fun recoveryBeats(level: Int): Int = RECOVERY_BEATS[level.coerceIn(INDEX_MIN, RECOVERY_BEATS.lastIndex)]
}

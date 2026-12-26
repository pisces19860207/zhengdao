// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百三十批 P1 · 确定性状态演化内核（只做内核，不接七个真实机制）。
// 内层：0–100 定点（两位小数，int 存）＋ deltaTime（Tick，不是秒）；
// 外层：仍只出 0–3 档与方向（见 ThermoEvolver.snapshot / ThermoEvolver.render）。
// 全部参数是 ○ 工程假设，标在 ThermoModelConfig，不宣称人体实测或真实响应时间。
package com.example.zhengdao.baopu.state.thermo

import kotlin.math.min

/**
 * 演化配置：默认值全部引用 [ThermoModelConfig] 的 ○ 工程参数。
 * [maxSubStepTicks] 必须 ≤ min(τ_load, τ_recover) / 4，构造期硬校验。
 */
internal data class ThermoEvolveConfig(
    val tauLoadTicks: Double = ThermoModelConfig.TAU_LOAD_TICKS.toDouble(),
    val tauRecoverTicks: Double = ThermoModelConfig.TAU_RECOVER_TICKS.toDouble(),
    val maxSubStepTicks: Double =
        ThermoModelConfig.EVOLVE_MAX_SUBSTEP_MILLI_TICKS.toDouble() /
            ThermoModelConfig.EVOLVE_TICK_SCALE,
    val maxStepChangeUnits: Int = ThermoModelConfig.EVOLVE_MAX_STEP_CHANGE_UNITS,
    val trendWindowTicks: Int = ThermoModelConfig.TREND_WINDOW_TICKS,
) {
    init {
        require(tauLoadTicks > 0.0 && tauRecoverTicks > 0.0) { "τ 必须为正" }
        require(maxSubStepTicks > 0.0) { "maxSubStep 必须为正" }
        val minTau = min(tauLoadTicks, tauRecoverTicks)
        require(maxSubStepTicks <= minTau / SUBSTEP_DIVISOR + EPS) { "maxSubStep 必须≤min(τ)/4" }
        require(maxStepChangeUnits in MIN_STEP_CHANGE_UNITS..MAX_STEP_CHANGE_UNITS) {
            "单步速率上限越界"
        }
        require(trendWindowTicks in MIN_TREND_WINDOW..ThermoModelConfig.SUBSTEP_LIMIT) {
            "趋势窗口越界"
        }
    }

    companion object {
        private const val EPS = 1e-9
        private const val SUBSTEP_DIVISOR = 4
        private const val MIN_STEP_CHANGE_UNITS = 1
        private const val MAX_STEP_CHANGE_UNITS = 100
        private const val MIN_TREND_WINDOW = 1
    }
}

/**
 * 内核 0–100 定点：raw ∈ [0, EVOLVE_FIXED_MAX]，1 单位 = EVOLVE_FIXED_SCALE。
 * 只给内核内部状态/贡献/边界记录使用，绝不进外部快照。
 */
@JvmInline
internal value class EvolverFixed private constructor(val raw: Int) {

    companion object {
        const val RAW_MAX = ThermoModelConfig.EVOLVE_FIXED_MAX
        const val RAW_ONE_UNIT = ThermoModelConfig.EVOLVE_FIXED_SCALE
        private const val GRADE_DIVISOR = ThermoModelConfig.GRADE_MAX

        fun ofRaw(raw: Int): EvolverFixed {
            require(raw in ThermoModelConfig.FIXED_MIN..RAW_MAX) { "定点越界" }
            return EvolverFixed(raw)
        }

        /** 越界夹紧并保留原值供边界记录。 */
        fun clamped(raw: Int): EvolverFixed = EvolverFixed(raw.coerceIn(0, RAW_MAX))

        fun ofUnits(units: Int): EvolverFixed {
            require(units in ThermoModelConfig.FIXED_MIN..ThermoModelConfig.FIXED_MAX) {
                "定点单位越界"
            }
            return EvolverFixed(units * RAW_ONE_UNIT)
        }

        fun ofGrade(level: Int): EvolverFixed {
            val grade = level.coerceIn(ThermoModelConfig.GRADE_MIN, ThermoModelConfig.GRADE_MAX)
            return ofRaw((grade * RAW_MAX + GRADE_DIVISOR - 1) / GRADE_DIVISOR)
        }
    }
}

/** 一步后的一条状态采样（只存内部定点）。 */
internal data class EvolverSample(val values: Map<OutDim, EvolverFixed>)

/** 演化内核状态：不可变、无随机、无系统时钟；同输入同序推进逐位一致。 */
internal data class EvolverState(
    val step: Int,
    val values: Map<OutDim, EvolverFixed>,
    /** 观测完整度置信度（非模型内部确定性）；RECOVER 原样沿用，不自动回升。 */
    val confidence: Confidence,
    val history: List<EvolverSample>,
    val trendWindow: Int,
) {
    init {
        require(step >= ThermoModelConfig.INDEX_MIN) { "step 不能为负" }
        require(values.keys == OutDim.entries.toSet()) { "状态必须恰含八维" }
        require(trendWindow in MIN_WINDOW..ThermoModelConfig.SUBSTEP_LIMIT) { "趋势窗口越界" }
        require(history.isNotEmpty()) { "历史至少含初态" }
        require(history.size <= trendWindow + 1) { "历史长度超过趋势窗口" }
    }

    fun valueOf(dim: OutDim): EvolverFixed = values.getValue(dim)

    companion object {
        private const val MIN_WINDOW = 1

        /** 全维 0 基线初态；历史含初态样本，便于第一步即可判趋势。 */
        fun initial(config: ThermoEvolveConfig = ThermoEvolveConfig()): EvolverState {
            val values = OutDim.entries.associateWith { EvolverFixed.clamped(0) }
            return EvolverState(
                step = 0,
                values = values,
                confidence = Confidence.HIGH,
                history = listOf(EvolverSample(values)),
                trendWindow = config.trendWindowTicks,
            )
        }
    }
}

/** 趋势三值：升 / 稳 / 降（只出闭集，不出数值）。 */
internal enum class Trend(val label: String) {
    RISING("升"),
    STABLE("稳"),
    FALLING("降"),
}

/** 演化操作：暴露推进或脱离暴露后的恢复。 */
internal enum class EvolverOperation {
    ADVANCE,
    RECOVER,
}

/** 一条机制对某一维的贡献量（raw 为内部定点差，仅内核/解释/回放用）。 */
internal data class StepContribution(
    val mechanismId: String,
    val dim: OutDim,
    val amountRaw: Int,
) {
    init {
        require(mechanismId.isNotBlank()) { "mechanismId 不能为空" }
    }

    val direction: Direction
        get() = when {
            amountRaw > 0 -> Direction.UP
            amountRaw < 0 -> Direction.DOWN
            else -> Direction.FLAT
        }

    /** 对外只给方向与可读依据，不带数值。 */
    fun toPublic(label: String): Contribution =
        Contribution(mechanismId, dim, direction, label + "演化贡献")
}

/** 一次越界记录：请求值与夹紧后的值都留在内核 trace 里。 */
internal data class BoundaryEvent(
    val dim: OutDim,
    val requestedRaw: Int,
    val clampedRaw: Int,
    val stepIndex: Int,
)

/** 边界夹紧纯函数结果。 */
internal data class BoundaryClamp(
    val requestedRaw: Int,
    val clampedRaw: Int,
) {
    val clamped: Boolean get() = requestedRaw != clampedRaw
}

/** 一步完整 trace：可独立回放（含操作、输入环境、dt、前后态、贡献、边界与趋势）。 */
internal data class EvolverStep(
    val index: Int,
    val operation: EvolverOperation,
    val dtTicks: Double,
    val before: EvolverState,
    val after: EvolverState,
    val environment: EnvironmentSnapshot?,
    val contributions: List<StepContribution>,
    val boundaries: List<BoundaryEvent>,
    val missingInputs: List<String>,
    val trend: Trend,
    val config: ThermoEvolveConfig,
)

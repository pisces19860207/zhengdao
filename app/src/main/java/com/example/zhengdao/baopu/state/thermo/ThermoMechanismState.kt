// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百三十批 P0 · 内层状态契约：0–100 定点与上次更新 Tick。
// 只给演化内部用；绝不进入 StateSnapshot / 对外渲染 / 日志。
package com.example.zhengdao.baopu.state.thermo

/** 内层定点值 0–100（○ 工程刻度）：构造期即钳死，非法值直接拒绝。 */
@JvmInline
internal value class Fixed100 private constructor(val raw: Int) {
    companion object {
        fun of(raw: Int): Fixed100 {
            require(raw in ThermoModelConfig.FIXED_MIN..ThermoModelConfig.FIXED_MAX) {
                "定点越界: $raw"
            }
            return Fixed100(raw)
        }
    }
}

/**
 * 一机制内部状态：定点值 + 上次更新时间（Tick 计数，不是墙钟秒）。
 * 与对外 StateSnapshot 分离；外层禁止出现本类型或其 raw 值。
 */
internal data class MechanismState(
    val mechanismId: String,
    val fixedPoint: Fixed100,
    val updatedAtTick: Long,
) {
    init {
        require(mechanismId.isNotBlank()) { "mechanismId 不能为空" }
        require(updatedAtTick >= ThermoModelConfig.INDEX_MIN.toLong()) { "updatedAtTick 不能为负" }
    }
}

// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 输入事件流（8 通道）。
// ② 世界模型事件 / 档位变化 / 工具成败 / RPE / 延迟 / 异常 / 惊异 / session·zone 上下文。
// 全部是"喂给 reservoir 的观测"，不是裁决；安静事件（7 个信号通道全 0）不触发步进。
package com.example.zhengdao.baopu.reservoir

internal data class TemporalEvent(
    val session: String = "",
    val zone: String = "",
    val timeMs: Long = 0L,
    /** 世界模型事件强度档 0..3。 */
    val worldEventTier: Int = 0,
    /** 档位变化量 -3..3。 */
    val tierChange: Int = 0,
    /** 工具结果：0 无 / 1 成功 / 2 失败。 */
    val toolOutcome: Int = 0,
    /** 奖励预测误差档 -3..3。 */
    val rpe: Int = 0,
    /** 延迟档 0..3。 */
    val latencyBucket: Int = 0,
    /** 异常档 0..3。 */
    val anomaly: Int = 0,
    /** 惊异档 0..3。 */
    val surprise: Int = 0,
) {

    /** 至少一个信号通道非 0 才算活跃；只有上下文变化不算活跃（安静轮跳过）。 */
    fun isActive(): Boolean =
        worldEventTier != 0 || tierChange != 0 || toolOutcome != 0 || rpe != 0 ||
            latencyBucket != 0 || anomaly != 0 || surprise != 0

    /** 8 通道归一化输入值（0..1）；通道 7 为 session/zone 上下文。 */
    fun channels(): FloatArray = floatArrayOf(
        normTier(worldEventTier),
        ((tierChange + 3).coerceIn(0, 6)) / 6f,
        when (toolOutcome) {
            1 -> 0.5f
            2 -> 1.0f
            else -> 0.0f
        },
        ((rpe + 3).coerceIn(0, 6)) / 6f,
        normTier(latencyBucket),
        normTier(anomaly),
        normTier(surprise),
        contextValue(session, zone),
    )

    companion object {
        const val CH_COUNT = ReservoirParams.CHANNELS

        private fun normTier(v: Int): Float = v.coerceIn(0, 3) / 3f

        /** session/zone 上下文哈希到 0..7 桶，非空上下文取值 0.25..1。 */
        fun contextValue(session: String, zone: String): Float {
            if (session.isEmpty() && zone.isEmpty()) return 0f
            val bucket = contextBucket(session, zone)
            return 0.25f + 0.75f * (bucket / 7f)
        }

        /** FNV-1a 32 位，确定性的上下文桶（不依赖平台字符串 hash）。 */
        fun contextBucket(session: String, zone: String): Int {
            var hash = 0x811c9dc5L
            for (ch in "$session|$zone") {
                hash = hash xor ch.code.toLong()
                hash = (hash * 0x01000193L) and 0xffffffffL
            }
            return (hash % 8L).toInt()
        }
    }
}
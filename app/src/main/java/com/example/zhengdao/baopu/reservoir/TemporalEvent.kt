// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 输入事件流（8 通道）。
// ② 世界模型事件 / 档位变化 / 工具成败 / 缺席差代理 / 延迟 / 异常 / 待升级代理 / session·zone 上下文。
// 第一千四百七十七批 · 通道命名如实：原 rpe 改名 simAbsentDelta（生产态＝相邻 WORLD_STATE 的
// simAbsent 差，不是真实奖励预测误差）；原 surprise 改名 pendingEscalationProxy（生产态＝
// simPending＋ESCALATION，不是真实惊异）。离线 legacy 账本沿用同两通道：前者是 spikeRate 差量化，
// 后者是 !agree 代理。全部是"喂给 reservoir 的观测"，不是裁决；安静事件（7 个信号通道全 0）不触发步进。
package com.example.zhengdao.baopu.reservoir

internal data class TemporalEvent(
    val session: String = "",
    val zone: String = "",
    val timeMs: Long = 0L,
    /** 世界模型事件强度档 0..3。 */
    val worldEventTier: Int = 0,
    /** 档位变化量 -3..3（须有上一拍基准才算数）。 */
    val tierChange: Int = 0,
    /** 工具结果：0 无 / 1 成功 / 2 失败。 */
    val toolOutcome: Int = 0,
    /** 缺席差代理档 -3..3（simAbsent 相邻差；legacy 账本为 spikeRate 差量化；不是真实 RPE）。 */
    val simAbsentDelta: Int = 0,
    /** 延迟档 0..3。 */
    val latencyBucket: Int = 0,
    /** 异常档 0..3。 */
    val anomaly: Int = 0,
    /** 待升级代理档 0..3（simPending＋ESCALATION；legacy 账本为 !agree 代理；不是真实惊异）。 */
    val pendingEscalationProxy: Int = 0,
    /** 该 WORLD_STATE 是否有上一拍世界状态基准；false＝缺基准（档差/缺席差 absent，不以 0 冒充当拍）。 */
    val hasWorldBaseline: Boolean = true,
) {

    /** 至少一个信号通道非 0 才算活跃；只有上下文变化不算活跃（安静轮跳过）。 */
    fun isActive(): Boolean =
        worldEventTier != 0 || tierChange != 0 || toolOutcome != 0 || simAbsentDelta != 0 ||
            latencyBucket != 0 || anomaly != 0 || pendingEscalationProxy != 0

    /**
     * 8 通道归一化输入值（0..1）；通道 7 为 session/zone 上下文。
     * 缺世界基准时档差/缺席差两条差值通道给中性 0.5（absent），不拿 0 差冒充真实上一拍。
     */
    fun channels(): FloatArray = floatArrayOf(
        normTier(worldEventTier),
        if (hasWorldBaseline) ((tierChange + 3).coerceIn(0, 6)) / 6f else 0.5f,
        when (toolOutcome) {
            1 -> 0.5f
            2 -> 1.0f
            else -> 0.0f
        },
        if (hasWorldBaseline) ((simAbsentDelta + 3).coerceIn(0, 6)) / 6f else 0.5f,
        normTier(latencyBucket),
        normTier(anomaly),
        normTier(pendingEscalationProxy),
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

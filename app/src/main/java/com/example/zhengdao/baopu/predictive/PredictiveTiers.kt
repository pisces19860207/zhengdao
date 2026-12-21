// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十一批 · 规则版预测编码的惊异档与阈值（纯数据、零 IO、零时钟、零裁决）。
// 惊异按「预测档 vs 实际档」的档差分档；只有 HIGH 才上报，低档不刷屏；
// 冲突/缺数据 → UNKNOWN，不硬算、不报。
package com.example.zhengdao.baopu.predictive

/** 惊异档（闭集）。UNKNOWN 表示冲突/缺数据，不硬算、不上报。 */
internal enum class SurpriseTier(val wire: String, val cn: String) {
    NONE("none", "无差异"),
    LOW("low", "微差"),
    MID("mid", "中差"),
    HIGH("high", "高惊异"),
    UNKNOWN("unknown", "未知"),
    ;

    companion object {
        /** 认不出就 null（自造值不渲染——照 208/MisjudgeWhy 的解析纪律）。 */
        internal fun ofWire(wire: String): SurpriseTier? = entries.firstOrNull { it.wire == wire }
    }
}

/** 规则版口径：档差阈值与固定文本。换档只改这里一处。 */
internal object PredictivePolicy {
    private const val DELTA_ZERO = 0
    private const val DELTA_LOW = 1
    private const val DELTA_MID = 2

    /** 上报阈值档：档差达到 HIGH 才上报；低于此值不刷屏。 */
    val REPORT_TIER: SurpriseTier = SurpriseTier.HIGH

    const val LINE_HEAD = "[预测编码]"
    const val ABSENT_LINE = LINE_HEAD + " absent"

    /** 档差 → 惊异档；负档差（占位/坏数据）判 UNKNOWN，不硬算。 */
    fun tierOf(delta: Int): SurpriseTier = when {
        delta < DELTA_ZERO -> SurpriseTier.UNKNOWN
        delta == DELTA_ZERO -> SurpriseTier.NONE
        delta == DELTA_LOW -> SurpriseTier.LOW
        delta == DELTA_MID -> SurpriseTier.MID
        else -> SurpriseTier.HIGH
    }
}

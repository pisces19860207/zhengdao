// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百八十六批 · SNN 真实事件级编码器（在 EventEncode 外侧，不改 64 网/权重/runEvents）。
//
// 口径：
//   · 输入＝真实 776 事件账逐条事件经生产给源转成的 [RealEventPoint]；每条真实活动事件落成
//     一个 [ShadowEvent]，事件条数/顺序/逐条强度全部来自账本行，不再查写死刺激档表；
//   · 强度档 0..3 → 电流仍复用 [Encode.currentOf] 既有四值表（不新增模型参数）；缺强度字段的
//     事件行按 0 档（0.0，无驱动），不补默认 1 档；
//   · 落点按账本行序在名义步数内等距铺开（776 同轮行 validTimeMs 相同，行序是唯一可证顺序）；
//   · 窗口边界由真实时间校验（windowStart/windowEnd 取账本相邻两轮 ROUND_SETTLED 时间，要求
//     end > start 且每条事件时间落在闭区间内），越界/乱序/超容量/越档 ⇒ ABSENT（不夹取不截断）；
//   · 合法空事件（窗口有效但账内零条活动事件）⇒ EMPTY，空列表安全返回（安静轮，状态原样）。
package com.example.zhengdao.baopu.brain

/** 真实事件编码结果三类：ENCODED＝有事件；EMPTY＝合法空事件；ABSENT＝缺源/坏档/边界不足。 */
internal enum class RealTrainStatus { ENCODED, EMPTY, ABSENT }

/** 一条真实事件（由 776 账 LoopEvent 逐行翻译；id 仅审计，tier 为真实强度档 0..3）。 */
internal data class RealEventPoint(
    val id: String,
    val atMs: Long,
    val tier: Int,
)

/** 一轮真实事件列车（events 与 ShadowNet.runEvents 入参同型；absentReason 非空仅 ABSENT）。 */
internal data class RealEventTrain(
    val status: RealTrainStatus,
    val events: List<ShadowEvent> = emptyList(),
    val eventIds: List<String> = emptyList(),
    val windowStartMs: Long = 0L,
    val windowEndMs: Long = 0L,
    val nominalSteps: Int = 0,
    val absentReason: String = "",
)

internal object RealEventEncode {

    /** 一轮最多容得下的事件条数（1200 步 ÷ 60 步＝20 条，超容量不截断直接 ABSENT）。 */
    const val MAX_EVENTS = LifParams.MAX_STEPS / EventEncode.BURST_STEPS

    /** 本轮时长（毫秒）⇒ 名义步数：与 BrainShadow.stepsOf 同口径（20..1200）。 */
    fun nominalStepsOf(elapsedMs: Long): Int {
        val raw = (elapsedMs / LifParams.DT_MS.toLong()).toInt()
        return raw.coerceIn(LifParams.STEPS_PER_WINDOW, LifParams.MAX_STEPS)
    }

    /**
     * 真实事件点列 ⇒ 稀疏事件列车。纯函数、无 IO、无时钟、无随机：
     * 同一输入（同点列同顺序同窗口同名义步数）必然逐位相同。
     */
    fun encode(
        points: List<RealEventPoint>,
        windowStartMs: Long,
        windowEndMs: Long,
        nominalSteps: Int,
    ): RealEventTrain {
        val bad = reasonToAbsent(points, windowStartMs, windowEndMs, nominalSteps)
        val base = RealEventTrain(
            status = RealTrainStatus.EMPTY,
            windowStartMs = windowStartMs,
            windowEndMs = windowEndMs,
            nominalSteps = nominalSteps,
        )
        if (bad != null) return base.copy(status = RealTrainStatus.ABSENT, absentReason = bad)
        if (points.isEmpty()) return base
        val events = points.mapIndexed { index, point ->
            ShadowEvent(
                atStep = atStepOf(index, points.size, nominalSteps),
                steps = EventEncode.BURST_STEPS,
                current = Encode.currentOf(point.tier),
            )
        }
        return base.copy(
            status = RealTrainStatus.ENCODED,
            events = events,
            eventIds = points.map { it.id },
        )
    }

    /** 返回非空即 ABSENT 原因；空 ⇒ 可安全编码（含合法空事件）。 */
    private fun reasonToAbsent(
        points: List<RealEventPoint>,
        windowStartMs: Long,
        windowEndMs: Long,
        nominalSteps: Int,
    ): String? {
        if (nominalSteps !in LifParams.STEPS_PER_WINDOW..LifParams.MAX_STEPS) return "nominal_steps_out_of_range"
        if (windowEndMs <= windowStartMs) return "window_insufficient"
        val windowBad = points.firstOrNull { it.atMs < windowStartMs || it.atMs > windowEndMs }
        if (windowBad != null) return "event_out_of_window"
        if (!inOrder(points)) return "event_order_not_monotonic"
        if (points.any { it.tier !in 0..Encode.MAX_TIER }) return "tier_out_of_range"
        if (points.size.toLong() * EventEncode.BURST_STEPS > nominalSteps) return "window_capacity_exceeded"
        return null
    }

    private fun inOrder(points: List<RealEventPoint>): Boolean =
        (1 until points.size).all { points[it].atMs >= points[it - 1].atMs }

    /** 行序等距落点：首条 0，末条 nominalSteps - 60（单条落 0）。 */
    private fun atStepOf(index: Int, count: Int, nominalSteps: Int): Int {
        if (count <= 1) return 0
        val span = nominalSteps - EventEncode.BURST_STEPS
        return (index.toLong() * span / (count - 1)).toInt()
    }
}

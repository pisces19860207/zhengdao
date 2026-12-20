// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 共享 reservoir 的影子运行入口（纯计算、无盘、无时钟、无裁决）。
//
// 影子三条：
//   · 未装 / enabled=false / 无 feeds / 全安静轮 ⇒ 返回 null、不出行、不改任何状态
//     （`snapshotLine()` 恒为 `[SNN时序] absent`，与未装逐字节一致）；
//   · 活跃轮：共享一份 1024 reservoir 跑一轮（安静事件跳过，不步进），carry 只留压缩有界状态；
//   · 出口只给：排序分 / 下一状态惊异预测 / 异常分 / 门控建议 —— 不裁决、不改档、不写盘。
// 候选共享：16 个候选只读同一份 16 维特征的低维 readout，不按候选各开一张网。
package com.example.zhengdao.baopu.reservoir

import java.util.Locale

internal class ReservoirRoundReport(
    val round: Long,
    val output: ReservoirOutput,
    val features: FloatArray,
    val activeEvents: Int,
    val quietEvents: Int,
    val steps: Int,
    val windowSteps: Int,
    val windowsRolled: Int,
    val carryBytes: Int,
    val line: String,
)

internal object ReservoirShadow {

    const val LINE_HEAD = "[SNN时序]"
    const val ABSENT_LINE = LINE_HEAD + " absent"

    private var machine: ReservoirMachine? = null
    private var carry: ReservoirCarry? = null
    private var lastFeatures: FloatArray? = null
    private var lastLine: String? = null
    private var weights: ReservoirReadoutWeights = ReservoirPretrained.weights
    private var activeRounds: Long = 0L
    private var quietSkips: Long = 0L
    private var readoutCalls: Long = 0L
    private var candidateReads: Long = 0L

    /** 装配共享 reservoir（默认 1024）；清空跨轮 carry 与上次读数。 */
    fun install(n: Int = ReservoirParams.N_DEFAULT, readout: ReservoirReadoutWeights = ReservoirPretrained.weights) {
        require(ReservoirParams.support(n)) { "不支持的 reservoir 规模：$n" }
        machine = ReservoirMachine(n)
        carry = null
        lastFeatures = null
        lastLine = null
        weights = readout
        activeRounds = 0L
        quietSkips = 0L
        readoutCalls = 0L
        candidateReads = 0L
    }

    /** 摘缝：回到"未装"（无 feeds 时与未装完全一致）。 */
    fun detach() {
        machine = null
        carry = null
        lastFeatures = null
        lastLine = null
        activeRounds = 0L
        quietSkips = 0L
        readoutCalls = 0L
        candidateReads = 0L
    }

    fun resetForTest() = detach()

    fun isInstalled(): Boolean = machine != null

    /**
     * 轮末影子入口：只读事件流 → 跑共享 reservoir → 四出口读数。不裁决、不改档、不写盘。
     * 返回 null 表示本轮 absent（未装 / 关开关 / 无 feeds / 全安静轮），carry 与上次一致。
     */
    fun onRoundEnd(round: Long, events: List<TemporalEvent>, enabled: Boolean = true): ReservoirRoundReport? {
        lastFeatures = null
        lastLine = null
        val m = machine
        if (!enabled || m == null) return null
        if (events.isEmpty()) return null
        val result = m.runRound(events, carry)
        if (result.skipped) {
            quietSkips++
            return null
        }
        carry = result.carry
        val output = ReservoirReadout.score(weights, result.features)
        readoutCalls++
        activeRounds++
        lastFeatures = result.features.copyOf()
        val line = render(round, result, output)
        lastLine = line
        return ReservoirRoundReport(
            round = round,
            output = output,
            features = result.features.copyOf(),
            activeEvents = result.activeEvents,
            quietEvents = result.quietEvents,
            steps = result.steps,
            windowSteps = result.carry.windowSteps,
            windowsRolled = result.windowsRolled,
            carryBytes = result.carry.bytes,
            line = line,
        )
    }

    /** 只读行：本轮无读数/未装 ⇒ `[SNN时序] absent`（与未装逐字一致）。 */
    fun snapshotLine(): String = lastLine ?: ABSENT_LINE

    /**
     * 16 候选共享低维 readout：同一份 16 维特征算一次基分，每候选只加 4 个档位项；
     * 不重跑 reservoir、不新建网络。本轮无读数 ⇒ null（absent）。
     */
    fun rankCandidates(candidates: List<CandidateTiers>): List<CandidateRank>? {
        val features = lastFeatures ?: return null
        val ranked = ReservoirReadout.rankAll(ReservoirReadout.linear(weights.rank, features), candidates)
        candidateReads += candidates.size
        return ranked
    }

    fun memoryBytes(): Int = (machine?.memoryBytes() ?: 0) + (carry?.bytes ?: 0)

    fun activeRounds(): Long = activeRounds

    fun quietSkips(): Long = quietSkips

    fun readoutCalls(): Long = readoutCalls

    fun candidateReads(): Long = candidateReads

    fun currentCarry(): ReservoirCarry? = carry

    fun activeWeights(): ReservoirReadoutWeights = weights

    private fun render(round: Long, result: ReservoirRound, output: ReservoirOutput): String = buildString {
        append(LINE_HEAD).append(" 轮=").append(round)
        append(" 排序=").append(fmt(output.rankScore))
        append(" 下一惊异=").append(fmt(output.nextSurprise))
        append(" 异常=").append(fmt(output.anomalyScore))
        append(" 门控建议=").append(output.gateHint)
        append(" 活跃=").append(result.activeEvents)
        append(" 跳=").append(result.quietEvents)
        append(" 步=").append(result.carry.windowSteps).append("/").append(ReservoirParams.MAX_STEPS_PER_WINDOW)
    }

    private fun fmt(x: Double): String = String.format(Locale.ROOT, "%.3f", x)
}
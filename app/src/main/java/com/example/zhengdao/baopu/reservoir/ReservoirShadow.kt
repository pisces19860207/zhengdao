// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 共享 reservoir 的影子运行入口（纯计算、无盘、无时钟、无裁决）。
//
// 影子三条：
//   · 未装 / enabled=false / 无 feeds / 全安静轮 ⇒ 返回 null、不出行、不改任何状态
//     （`snapshotLine()` 恒为 `[SNN时序] absent`，与未装逐字节一致）；
//   · 活跃轮：共享一份 1024 reservoir 跑一轮（安静事件跳过，不步进），carry 只留压缩有界状态；
//   · 出口只给：排序分 / 下一升级代理预测 / 异常分 / 门控建议 —— 不裁决、不改档、自身不写盘。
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

    /** 1444 单会话入口的默认会话键（保持原 API 逐字兼容）。 */
    const val DEFAULT_SESSION = ""

    @Volatile
    private var activeSession: String = DEFAULT_SESSION
    private var machine: ReservoirMachine? = null
    private var carries: ReservoirCarryTable? = null
    @Volatile
    private var lastFeatures: FloatArray? = null
    @Volatile
    private var lastLine: String? = null
    private var weights: ReservoirReadoutWeights = ReservoirPretrained.weights
    private var activeRounds: Long = 0L
    private var quietSkips: Long = 0L
    private var readoutCalls: Long = 0L
    private var candidateReads: Long = 0L
    private var boundarySwitches: Long = 0L

    /** 装配共享 reservoir（默认 1024）；清空全部会话 carry 与上次读数。 */
    @Synchronized
    fun install(n: Int = ReservoirParams.N_DEFAULT, readout: ReservoirReadoutWeights = ReservoirPretrained.weights) {
        require(ReservoirParams.support(n)) { "不支持的 reservoir 规模：$n" }
        machine = ReservoirMachine(n)
        carries = ReservoirCarryTable()
        activeSession = DEFAULT_SESSION
        lastFeatures = null
        lastLine = null
        weights = readout
        activeRounds = 0L
        quietSkips = 0L
        readoutCalls = 0L
        candidateReads = 0L
        boundarySwitches = 0L
    }

    /** 摘缝：回到"未装"（无 feeds 时与未装完全一致）。 */
    @Synchronized
    fun detach() {
        machine = null
        carries = null
        activeSession = DEFAULT_SESSION
        lastFeatures = null
        lastLine = null
        activeRounds = 0L
        quietSkips = 0L
        readoutCalls = 0L
        candidateReads = 0L
        boundarySwitches = 0L
    }

    fun resetForTest() = detach()

    fun isInstalled(): Boolean = machine != null

    /**
     * 轮末影子入口：只读事件流 → 跑共享 reservoir → 四出口读数。不裁决、不改档、不写盘。
     * 返回 null 表示本轮 absent（未装 / 关开关 / 无 feeds / 全安静轮），carry 与上次一致。
     */
    @Synchronized
    fun onRoundEnd(
        round: Long,
        events: List<TemporalEvent>,
        enabled: Boolean = true,
        session: String = DEFAULT_SESSION,
    ): ReservoirRoundReport? = runFor(session, round, events, enabled)

    /**
     * 生产多会话入口：按会话键从 [ReservoirCarryTable] 取各自 carry，跨会话绝不串用；
     * 会话切换只记边界计数，真正的重置由装配层在会话边界调用 [resetSession]。
     * 整段同步，并发收工不会交错读写 carry。
     */
    @Synchronized
    fun onSessionRoundEnd(
        session: String,
        round: Long,
        events: List<TemporalEvent>,
        enabled: Boolean = true,
    ): ReservoirRoundReport? {
        if (!enabled || machine == null) {
            lastFeatures = null
            lastLine = null
            return null
        }
        if (carries == null) return null
        if (session != activeSession) {
            if (activeSession.isNotEmpty()) boundarySwitches++
            activeSession = session
        }
        return runFor(session, round, events, true)
    }

    /** 会话边界重置：清掉该会话 carry；若是当前会话，只读行同步回 absent。 */
    @Synchronized
    fun resetSession(session: String): Boolean {
        val removed = carries?.remove(session) == true
        if (session == activeSession) {
            activeSession = DEFAULT_SESSION
            lastFeatures = null
            lastLine = null
        }
        return removed
    }

    @Synchronized
    private fun runFor(
        session: String,
        round: Long,
        events: List<TemporalEvent>,
        enabled: Boolean,
    ): ReservoirRoundReport? {
        lastFeatures = null
        lastLine = null
        val m = machine
        val table = carries
        if (!enabled || m == null || table == null) return null
        if (events.isEmpty()) return null
        val result = m.runRound(events, table.get(session))
        if (result.skipped) {
            quietSkips++
            return null
        }
        table.put(session, result.carry)
        activeSession = session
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
    @Synchronized
    fun rankCandidates(candidates: List<CandidateTiers>): List<CandidateRank>? {
        val features = lastFeatures ?: return null
        val ranked = ReservoirReadout.rankAll(ReservoirReadout.linear(weights.rank, features), candidates)
        candidateReads += candidates.size
        return ranked
    }

    @Synchronized
    fun memoryBytes(): Int = (machine?.memoryBytes() ?: 0) + (carries?.totalBytes() ?: 0)

    fun activeRounds(): Long = activeRounds

    fun quietSkips(): Long = quietSkips

    fun readoutCalls(): Long = readoutCalls

    fun candidateReads(): Long = candidateReads

    fun boundarySwitches(): Long = boundarySwitches
    fun activeSession(): String = activeSession
    @Synchronized
    fun currentCarry(): ReservoirCarry? = carries?.get(activeSession)
    @Synchronized
    fun carryOf(session: String): ReservoirCarry? = carries?.get(session)
    /** 跨进程恢复：把持久化的该会话 carry 装回表（规模不符 → false，不装）。 */
    @Synchronized
    fun restoreCarry(session: String, carry: ReservoirCarry): Boolean {
        val m = machine ?: return false
        val table = carries ?: return false
        if (carry.n != m.n) return false
        table.put(session, carry)
        return true
    }
    /** 持久化读出：全部会话 carry 快照（排序写盘由装配层定）。 */
    @Synchronized
    fun carrySnapshot(): Map<String, ReservoirCarry> = carries?.snapshot().orEmpty()

    @Synchronized
    fun sessionCount(): Int = carries?.size() ?: 0

    fun activeWeights(): ReservoirReadoutWeights = weights

    private fun render(round: Long, result: ReservoirRound, output: ReservoirOutput): String = buildString {
        append(LINE_HEAD).append(" 轮=").append(round)
        append(" 排序=").append(fmt(output.rankScore))
        append(" 下一升级代理=").append(fmt(output.nextSurprise))
        append(" 异常=").append(fmt(output.anomalyScore))
        append(" 门控建议=").append(output.gateHint)
        append(" 活跃=").append(result.activeEvents)
        append(" 跳=").append(result.quietEvents)
        append(" 步=").append(result.carry.windowSteps).append("/").append(ReservoirParams.MAX_STEPS_PER_WINDOW)
    }

    private fun fmt(x: Double): String = String.format(Locale.ROOT, "%.3f", x)
}
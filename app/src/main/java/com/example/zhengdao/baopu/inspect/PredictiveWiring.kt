// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十七批 · 预测编码生产接线（真实推演环 · 只报不裁决 · 不改档）。
//
// 一条真实环：上一拍真实已给档（SceneState.levels 或上一轮终态档）→ 押下一拍 →
// 读下一拍实际档（本拍 ledger.accepted 并回上一拍档表）→ 惊异分级 → 预测账落盘。
// 挂在 WorldSimRuntime.lines() 调用 WorldModel.simulate 之后（生产唯一推演调用点）；
// 不进八阶段、不改 SimRun、不改任何 SimLevel；缺上一拍/缺实际 ⇒ 跳过（absent，不造）。
package com.example.zhengdao.baopu.inspect

import com.example.zhengdao.baopu.predictive.PredictiveHistoryReadPort
import com.example.zhengdao.baopu.predictive.PredictiveLevel
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimLevel
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.state.simulate.mergeLevels
import java.io.File

internal object PredictiveWiring {

    @Volatile
    private var rootProvider: (() -> File?)? = null

    @Volatile
    private var nowProvider: (() -> Long)? = null

    @Volatile
    private var sink: ((String) -> Unit)? = null

    private val lock = Any()
    private var lastLevels: List<SimLevel> = emptyList()
    private var recorded = 0L

    /** 生产初始化装配一次（与 1448 ReservoirWiring 同一处，交给工作区根与时钟）。 */
    fun install(root: () -> File?, now: () -> Long, sink: ((String) -> Unit)? = null) = synchronized(lock) {
        rootProvider = root
        nowProvider = now
        this.sink = sink
        lastLevels = emptyList()
        recorded = 0L
        PredictiveHistoryReadPort.reset()
    }

    /** 回滚：摘掉 provider，预测账回显回 absent，不再观察任何拍。 */
    fun detach() = synchronized(lock) {
        rootProvider = null
        nowProvider = null
        sink = null
        lastLevels = emptyList()
        recorded = 0L
        PredictiveHistoryReadPort.reset()
    }

    fun resetForTest() = detach()

    /**
     * 真实推演收口后走一条预测环；返回写入预测账的条数。
     * 未安装 / 推演被拒 / 缺上一拍 / 缺实际 ⇒ 0（absent，不造）。
     */
    fun onSimRun(initial: SceneState, run: SimRun): Int {
        val done = run as? SimRun.Done ?: return 0
        val root = rootProvider?.invoke() ?: return 0
        val now = nowProvider?.invoke() ?: return 0
        val ledger = PredictiveHistoryLedger(root)
        return synchronized(lock) {
            var prev = if (initial.levels.isNotEmpty()) initial.levels else lastLevels
            var written = 0
            for (step in done.trace.steps) {
                val actual = mergeLevels(prev, step.wrote)
                if (prev.isNotEmpty() && actual.isNotEmpty()) {
                    written += observeBeat(ledger, step.beat, prev, actual, now)
                }
                prev = actual
            }
            lastLevels = prev
            written
        }
    }

    private fun observeBeat(
        ledger: PredictiveHistoryLedger,
        beat: Int,
        previous: List<SimLevel>,
        actual: List<SimLevel>,
        atMs: Long,
    ): Int {
        val prev = toPredictiveLevels(previous)
        val act = toPredictiveLevels(actual)
        val reading = SimStep.predictiveObserve(beat, prev, act, sink ?: {})
        val rec = ledger.append(beat, prev, act, reading.delta, reading.tier, atMs) ?: return 0
        recorded++
        return if (rec.id.isNotBlank()) 1 else 0
    }

    private fun toPredictiveLevels(levels: List<SimLevel>): List<PredictiveLevel> =
        levels.sortedBy { it.dim.ordinal }.map { PredictiveLevel(it.dim.name, it.level) }

    fun historyLine(): String = PredictiveHistoryReadPort.line()

    fun recordedCount(): Long = synchronized(lock) { recorded }
}
// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百六十七批 · WorldModel 生产接线 v1（世界模型闭环 · 总装）。
//
// 由来：922 审计（2026-12-16）＋ ChatGPT 两轮——1183 的 WorldModel 四个口
// （calc/verify/rehearse/simulate）有实现有测试，**main 生产调用 0**；892 的 SimEngine
// 只被同包 SimReplay 与门面转发引用 ⇒ 整条链从运行期入口不可达（NOT_WIRED）。
// 本件是「推门」的那只手：**只做装配**——把门面的 simulate 口接进真实运行期入口
// （收工事件 EngineEvent.Settled → TriggerWiring.onRunSettled → 738 注入行出口），
// 让推演第一次从生产侧被调到，SimRun 的 trace 第一次被读到、被消费。
//
// 三条边界，一条都不越：
//   ① **不改 892 语义**：本件不碰 SimEngine/SimStep/SimReplay 一个字，simulate 口仍只转发
//      SimEngine.advance；冲突照报（trace.conflicts）、缺席照标（StageStatus.ABSENT）、
//      可回放（trace.beats 原文留在账里，SimReplay.rerun 可取）。
//   ② **缺项不冒充**：拒绝（SimRun.Refused）就写拒绝码，缺输入就照实写 absent，
//      绝不把没跑的推演说成 SIM-OK；渲染只读 trace 里已有的事实，不新造判定。
//   ③ **门面不搬家**：954-C 的搬家成果保住——门面仍在 baopu/worldmodel/WorldModel.kt，
//      本件也在同一包，只是门面的**生产消费者**，不把任何东西搬回 state/**。
//
// 复用现成缝，不另开缝：经 CalibrationWiring.addBodyLine 注册贡献者（与 1185 神经读数、
// 1125 外观读数同一条多贡献者出口），trace 接到 RunLog（与 1158 同款）。世界推演用自己
// 独立的行头 [世界推演]，不进既有九个 id 表，不动那批行头门禁。
package com.example.zhengdao.baopu.worldmodel

import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimClock
import com.example.zhengdao.baopu.state.simulate.SimConflict
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimTrace
import com.example.zhengdao.baopu.state.simulate.StageStatus
import java.util.concurrent.ConcurrentLinkedDeque

/**
 * 世界模型生产接线（1367）：门面 simulate 口在运行期的唯一装配层。
 *
 * 全 internal（硬规七：公开面零变化）。取值三条与 1185/1125 同款：
 *   · 未装配 ⇒ 没有这一行，与"没有本单"逐字节一致；
 *   · 读源抛错 ⇒ 当这一轮没有场景拍 ⇒ `[世界推演] absent`，不把异常带进主链；
 *   · 有拍 ⇒ 恰好一行，逐字来自 [WorldModel.simulate] 返回的 SimRun.trace，本层不重算、不改判。
 */
internal object WorldSimRuntime {

    /** 回执行标签——端到端判据要在回执里 grep 到的就是它。 */
    const val TRACE_TAG = "[world-sim]"

    /** 本单专用行头。不进 InjectionLineIds 那九个，避免动既有九行门禁。 */
    const val LINE_HEAD = "[世界推演]"

    private const val TRACE_KEEP = 64

    /**
     * 场景拍源缝。null ⇒ 未装配 ⇒ 不出行。
     *
     * 1402：默认源不再是写死的 defaultScene，而是 [WorldSimSceneSource.scene]（1369 真源）——
     * 角色卡 + 《生理读数.json》六维档。真源缺 ⇒ 源回 null ⇒ [lines] 出 absent，不造假。
     */
    @Volatile
    private var scene: (() -> SceneInput?)? = null

    /** 回执出口：装配方接到日志；null ⇒ 只留内存回执。 */
    @Volatile
    var traceSink: ((String) -> Unit)? = null

    /**
     * 一次推演的输入：起点 ＋ 一拍以上 ＋ 步数上限，与门面 simulate 三个参数一一对应。
     * 真值由调用方（装配层）给，本层不发明事件。
     */
    internal data class SceneInput(
        val initial: SceneState,
        val beats: List<SimBeat>,
        val maxSteps: Int = SimClock.MAX_STEPS,
    )

    /**
     * 一次推演 trace 的只读读数（776 段A 智能闭环事件账用）：逐字来自 [SimTrace] 既有字段，
     * 不改判定、不重算任何档；冲突保留 [SimConflict] 原样供事件账带两边证据。
     */
    internal data class SimReading(
        val code: String,
        val beats: Int,
        val called: Int,
        val conflicts: List<SimConflict>,
        val absent: Int,
        val pending: Int,
    )

    /** 最近一次真跑出/真拒绝的 trace 读数；未装配、本轮 absent、detach ⇒ null。只读。 */
    @Volatile
    private var reading: SimReading? = null

    fun lastReading(): SimReading? = reading

    /**
     * 1480 · 连续场景入口的起点缝：上一轮真走完（SimRun.Done）的终态。
     * 首拍/Reset（detach/resetForTest）后为 null ⇒ 调用方回落到 [WorldSimSceneSource.scene]；
     * Refused / absent 不推进它（失败那轮没有新终态）。只读。
     */
    @Volatile
    private var lastTerminal: SceneState? = null

    fun lastTerminalState(): SceneState? = lastTerminal

    /**
     * 738 尾部要的 0..1 行贡献者。存成字段而不是每次现取函数引用：
     * 摘缝要按同一性把它从表里去掉，bound callable reference 每次求值都是新对象（照 1185）。
     */
    val contributor: () -> List<String> = { lines() }

    /**
     * 一次装配：不改既有缝，只把源与回执口接上；真正的注册由 TriggerWiring 走 addBodyLine。
     * @param scene 场景拍源；不传 ⇒ [WorldSimSceneSource.scene]（真源，缺则 absent）
     * @param trace 回执接收；不传 ⇒ 只留内存回执
     */
    fun install(
        scene: (() -> SceneInput?)? = null,
        trace: ((String) -> Unit)? = null,
    ) {
        this.scene = scene ?: { WorldSimSceneSource.scene() }
        traceSink = trace
    }

    /** 回滚位：摘缝由装配层调 removeBodyLine；这里只把源与回执清掉（1480：同时清连续起点）。 */
    fun detach() {
        scene = null
        traceSink = null
        reading = null
        lastTerminal = null
        receipts.clear()
    }

    fun resetForTest() = detach()

    /**
     * 本轮的世界推演行：未装配 ⇒ 空表（与没有本单逐字节一致）；已装配 ⇒ 恰好一行。
     *
     * **这里是 main 生产侧调用门面 simulate 的唯一位置**（`WorldModel.simulate`）。
     * 一拍走完读到 SimRun：Done 渲染走完账，Refused 渲染拒绝码——两条路都带 trace，
     * 都如实写出，不把拒绝冒充走完。读源抛错仍出 absent 行，绝不把异常带进 738。
     */
    fun lines(): List<String> {
        if (scene == null) return emptyList()
        val input = runCatching { scene!!() }.getOrNull()
            ?: return emit(absent("本轮取不到场景拍"))
        val run = runCatching { WorldModel.simulate(input.initial, input.beats, input.maxSteps) }
            .getOrNull()
            ?: return emit(absent("推演未产出 SimRun"))
        // 1467：真实推演收口后走预测编码生产环（上一拍已给档 → 下一拍实际档 → 惊异分级）；
        // 旁路只报不裁决，未装/缺数据 absent，异常不外带（与上方读源同口径）。
        runCatching { com.example.zhengdao.baopu.inspect.PredictiveWiring.onSimRun(input.initial, run) }
        // 1480：真走完才推进连续起点（下一轮生产 scene 闭包据此经 sceneFrom 接上一拍终态）；
        // Refused 不推进，保留上一终态；detach 清空回到首拍。
        if (run is SimRun.Done) lastTerminal = run.state
        return emit(render(run))
    }

    /** 只读 trace 里已有的事实渲染一行，不新造判定、不重算任何档。 */
    private fun render(run: SimRun): String = when (run) {
        is SimRun.Done -> {
            reading = readingOf(run.trace)
            LINE_HEAD + " " + summary(run.trace) + "｜终态拍" + run.state.beat
        }
        is SimRun.Refused -> {
            reading = readingOf(run.trace)
            LINE_HEAD + " 拒绝｜" + run.code + "｜" + run.detail + "｜已走" + run.trace.steps.size + "拍"
        }
    }

    /** 只读摘要：逐项取 [SimTrace] 既有读数（776 段A 事件账/冲突检测的唯一来路）。 */
    private fun readingOf(t: SimTrace): SimReading = SimReading(
        code = t.code,
        beats = t.steps.size,
        called = t.calledTotal(),
        conflicts = t.conflicts,
        absent = t.steps.sumOf { s -> s.stages.count { it.status == StageStatus.ABSENT } },
        pending = t.pendingTotal(),
    )

    /** trace 摘要：终局码 / 走拍 / 调部件 / 冲突 / 缺席 / 未合层——都取自 [SimTrace] 既有读数。 */
    private fun summary(t: SimTrace): String {
        val absents = t.steps.sumOf { s -> s.stages.count { it.status == StageStatus.ABSENT } }
        return buildString {
            append(t.code)
            append("｜走").append(t.steps.size).append("拍")
            append("｜调").append(t.calledTotal()).append("件")
            append("｜冲突").append(t.conflicts.size)
            append("｜缺席").append(absents)
            append("｜未合").append(t.pendingTotal()).append("层")
        }
    }

    /** 明确缺输入：不冒充实跑，也不造默认档；本轮没有读数（不沿用上一轮）。 */
    private fun absent(reason: String): String {
        reading = null
        return "$LINE_HEAD absent｜$reason"
    }

    /** 一行既进内存回执，也送回执口；异常不外带。 */
    private fun emit(line: String): List<String> {
        val tagged = TRACE_TAG + " " + line
        receipts.addLast(tagged)
        while (receipts.size > TRACE_KEEP) receipts.pollFirst()
        runCatching { traceSink?.invoke(tagged) }
        return listOf(line)
    }

    fun receiptLines(): List<String> = receipts.toList()

    private val receipts = ConcurrentLinkedDeque<String>()
}

// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百五十八批 · 931 用户画像三条桥的**生产接线**（真源 → 三桥 → 排序／提示）。
//
// 由来（1401/1430 遗留）：三条桥入参都含 UserValues（八轴齐全＋观测时刻 > 0）。
// 1430 给了唯一生产真源 `UserValuesSource.readValues`，1450 把真实用户表达落进同一份文件；
// 本件只把这份真源接进三条桥，**不改 931 语义、不改 1430/1450 的采集与写入实现**。
//
// 三条边界（逐条由 1458 新增测试钉住）：
//   1. 真源唯一：只读 `UserValuesSource.readValues(root)`；缺文件／缺轴／解析坏／观测时刻非法／
//      读失败 ⇒ null（absent），不造默认八轴、不拿 280 黑箱或夹具凑，桥一次不调；
//   2. state 与 counters 也只取真读数：state 来自 1401 的 `ProfileAskBridge.availabilityState`，
//      counters 来自左相治理账与本轮过闸真账，两格有缺就不启用；
//   3. 只排序／提示：CardDecision.decide 只产一行日志提示（不改弹卡闸与卡面），
//      MediatorProfileBridge.optionsAfterReading 只换呈现先后（集合／答案键／必答／默认不动），
//      RightChancellorBridge.rankedHints 只给可忽略的提示顺序（不进右相三态）。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.baopu.agent.AskGovernance
import com.example.zhengdao.baopu.state.profile.CardDecision
import com.example.zhengdao.baopu.state.profile.CardDecisionInput
import com.example.zhengdao.baopu.state.profile.CardKind
import com.example.zhengdao.baopu.state.profile.MediatorProfileBridge
import com.example.zhengdao.baopu.state.profile.RightChancellorBridge
import com.example.zhengdao.baopu.state.profile.SceneCounters
import com.example.zhengdao.baopu.state.profile.UserState
import java.io.File

/** 画像三桥的生产装配口（每进程一次：`BaopuRuntime` 注入工作区根）。 */
internal object ProfileBridgeWiring {

    /** 真读数快照：只缓存有真实来源的 state 与计数，不含 UserValues（它每次现读真源）。 */
    private data class Reality(val state: UserState, val counters: SceneCounters)

    @Volatile
    private var rootProvider: (() -> File?)? = null

    @Volatile
    private var lastReality: Reality? = null

    /** 装配：只登记工作区根闭包，不持 Context。 */
    fun install(root: () -> File?) {
        rootProvider = root
    }

    /** JVM 单测清状态（生产不调）。 */
    fun resetForTest() {
        rootProvider = null
        lastReality = null
    }

    /**
     * 唯一真源读口：读 931 文件 → [UserValues] → [CardDecisionInput]。
     * 读失败、缺轴、观测时刻非法、state/counters 不可用 ⇒ null（fail-closed）。
     */
    private fun readInput(root: File?, state: UserState, counters: SceneCounters): CardDecisionInput? {
        if (root == null) return null
        val values = runCatching { UserValuesSource.readValues(root) }.getOrNull() ?: return null
        if (values.observedAtMs <= 0L) return null
        return CardDecisionInput(
            card = CardKind.NORMAL,
            values = values,
            state = state,
            counters = counters,
        )
    }

    /** 本场／本日已弹计数的真账读数（左相治理账 + 本轮过闸三数；不落默认 0）。 */
    private fun countersOf(nowMs: Long): SceneCounters? {
        val perDay = runCatching { AskGovernance.healthCounts(nowMs).cards }.getOrNull() ?: return null
        val perScene = runCatching { AskGovernance.turnTally().popped }.getOrNull() ?: return null
        return runCatching {
            SceneCounters(perScene.coerceAtLeast(0), perDay.coerceAtLeast(0))
        }.getOrNull()
    }

    /**
     * 桥一（生产调用点）：[CardDecision.decide]。
     *
     * 只产一行日志提示，不替代 `AskGovernance.askViaMediator` 与 `QuietCardGate` 的放行／压下，
     * 也不改卡面文案；真源 absent 或 state 无真读数 ⇒ null（桥一次不调）。
     */
    fun beforeAsk(state: UserState?, nowMs: Long): String? {
        if (state == null || nowMs <= 0L) return null
        val counters = countersOf(nowMs) ?: return null
        val input = readInput(rootProvider?.invoke(), state, counters) ?: return null
        lastReality = Reality(state, counters)
        val outcome = CardDecision.decide(input, nowMs)
        return "用户画像弹卡提示｜${outcome.why}"
    }

    /**
     * 桥二（生产调用点）：[MediatorProfileBridge.optionsAfterReading]。
     *
     * 只按画像给出的相对先后重排 [items]，同集合、同重复项、同一一配对；
     * 桥自带的两条兜底退路不是当前卡上的条目，一律不混进结果。
     */
    fun <T> reorderByTitles(
        items: List<T>,
        titleOf: (T) -> String,
        state: UserState?,
        nowMs: Long,
    ): List<T>? {
        if (state == null || nowMs <= 0L || items.size <= 1) return null
        val counters = countersOf(nowMs) ?: return null
        val input = readInput(rootProvider?.invoke(), state, counters) ?: return null
        lastReality = Reality(state, counters)
        val titles = items.map(titleOf)
        val advised = MediatorProfileBridge.optionsAfterReading(input.values, state, titles)
        val pool = LinkedHashMap<String, MutableList<T>>()
        items.forEach { pool.getOrPut(titleOf(it)) { mutableListOf() }.add(it) }
        val ordered = ArrayList<T>(items.size)
        advised.options.forEach { title -> pool[title]?.removeAt(0)?.let { ordered += it } }
        pool.values.forEach { ordered.addAll(it) }
        return if (ordered == items) null else ordered
    }

    /**
     * 桥三（生产调用点）：[RightChancellorBridge.rankedHints]。
     *
     * 右相三态结论由 `ChancellorGate` 独占，本处只把提示按画像先后排好追加到报告的 notes；
     * 从未读到真读数，或真源此刻已 absent ⇒ 空表（不调桥）。
     */
    fun rankedRightHints(nowMs: Long): List<String> {
        if (nowMs <= 0L) return emptyList()
        val reality = lastReality ?: return emptyList()
        val input = readInput(rootProvider?.invoke(), reality.state, reality.counters) ?: return emptyList()
        return RightChancellorBridge.rankedHints(input, nowMs).map { it.text }
    }
}

// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十八批 · 1444 共享 reservoir 的**生产装配层**（生命周期 / 默认关 / 可回滚）。
// 第一千四百七十七批 · 会话隔离/窗口/持久化返修：
//   · 按调用方 sessionId 真正过滤事件：每会话独立游标，只把本会话事件送入本会话 carry；
//   · 切换会话**不重置**任何会话 carry（旧行为会把切回的会话清空）；只有显式 [resetSession] 才清；
//   · 每轮取该会话游标之后最旧的一批（≤64 条，跨别会话行继续扫不丢）；游标逐批推进；
//   · 会话 carry/游标/最近访问经 [ReservoirStateStore] 独立版本化落盘（R11/R3），重启恢复、
//     坏档隔离、TTL 清理；默认关时一步不碰盘、不建网；
//   · 跨批首事件基准由事件源按会话从账本前缀回扫（不归零冒充），不在本层另存；
//   · 影子只读：不裁决、不改档、不进 ran 计数；1024 规模与冻结读出权重一字不动。
package com.example.zhengdao.baopu.inspect

import com.example.zhengdao.baopu.reservoir.ReservoirParams
import com.example.zhengdao.baopu.reservoir.ReservoirRoundReport
import com.example.zhengdao.baopu.reservoir.ReservoirShadow
import com.example.zhengdao.baopu.reservoir.TemporalEvent
import com.example.zhengdao.baopu.reservoirpersist.ReservoirLoadStatus
import com.example.zhengdao.baopu.reservoirpersist.ReservoirPersistedSession
import com.example.zhengdao.baopu.reservoirpersist.ReservoirStateStore
import java.io.File

internal object ReservoirWiring {

    /** 开关偏好名与键名；默认关（getBoolean(key, false)）。 */
    const val PREFS = "zhengdao-snn-reservoir"
    const val KEY = "snn_reservoir"

    /** 单次收工最多跨多少个 64 行窗口找本会话事件（防长账本一次扫爆；找不到下次继续）。 */
    private const val MAX_WINDOWS_PER_SETTLE = 16

    @Volatile
    private var enabledProvider: (() -> Boolean)? = null
    @Volatile
    private var eventProvider: ((String?) -> ReservoirFeed?)? = null
    @Volatile
    private var traceSink: ((String) -> Unit)? = null
    @Volatile
    private var stateDirProvider: (() -> File?)? = null

    private val lock = Any()
    private val cursors = HashMap<String, String>()
    private val lastAccess = HashMap<String, Long>()
    private var store: ReservoirStateStore? = null
    private var stateLoaded = false
    private var lastEventId: String? = null
    private var installs: Long = 0L
    private var loadStatus: ReservoirLoadStatus? = null
    private var droppedOnLoad: Int = 0

    /** 生产初始化路径唯一装配点：登记 provider；开关开则建一次 1024 网。stateDir 为水位持久化目录。 */
    fun install(
        enabled: () -> Boolean,
        events: (String?) -> ReservoirFeed?,
        trace: ((String) -> Unit)? = null,
        n: Int = ReservoirParams.N_DEFAULT,
        stateDir: (() -> File?)? = null,
    ) = synchronized(lock) {
        enabledProvider = enabled
        eventProvider = events
        traceSink = trace
        stateDirProvider = stateDir
        resetRuntime()
        installs = 0L
        if (enabled()) {
            ReservoirShadow.install(n = n)
            installs++
        } else {
            ReservoirShadow.detach()
        }
    }

    /**
     * 每轮收工：按 [sessionId] 只取该会话游标之后的事件，推进该会话 carry；默认关零取数零状态。
     * [nowMs] 用于持久化 TTL（-1＝不判过期，供旧调用/测试）；仍不参与任何判定。
     */
    fun onRunSettled(
        sessionId: Long? = null,
        nowMs: Long = ReservoirStateStore.NO_TIME,
    ): ReservoirRoundReport? = synchronized(lock) {
        val on = enabledProvider
        val ev = eventProvider
        if (on == null || ev == null || !on()) {
            if (ReservoirShadow.isInstalled()) ReservoirShadow.detach()
            resetRuntime()
            return@synchronized null
        }
        if (!ReservoirShadow.isInstalled()) {
            ReservoirShadow.install()
            installs++
        }
        ensureLoaded(nowMs)
        val key = sessionKey(sessionId)
        val batch = collect(ev, key)
        if (batch.consumedId != null) {
            cursors[key] = batch.consumedId
            if (nowMs >= 0L) lastAccess[key] = nowMs
            lastEventId = batch.consumedId
        }
        if (batch.events.isEmpty()) {
            absent()
            if (batch.consumedId != null) persist(nowMs)
            return@synchronized null
        }
        val report = ReservoirShadow.onSessionRoundEnd(key, batch.round, batch.events)
        if (report == null) absent() else runCatching { traceSink?.invoke(report.line) }
        persist(nowMs)
        report
    }

    private class Batch(val events: List<TemporalEvent>, val consumedId: String?, val round: Long)

    /** 从该会话游标起扫窗口，直到拿到本会话事件（≤64 条/窗）或到账尾/窗口上限。 */
    private fun collect(ev: (String?) -> ReservoirFeed?, key: String): Batch {
        var cursor = cursors[key]
        var consumed: String? = null
        var round = 1L
        var windows = 0
        val mine = ArrayList<TemporalEvent>()
        while (mine.isEmpty() && windows < MAX_WINDOWS_PER_SETTLE) {
            val feed = ev(cursor) ?: break
            windows++
            val tail = feed.lastEventId
            if (feed.events.isEmpty() || tail == null) break
            cursor = tail
            consumed = tail
            round = feed.round
            for (e in feed.events) if (e.session == key) mine += e
        }
        return Batch(mine, consumed, round)
    }

    /** 懒加载持久化状态：只在开关打开后的首次收工碰盘（默认关不读盘）。 */
    private fun ensureLoaded(nowMs: Long) {
        if (stateLoaded) return
        stateLoaded = true
        val dir = stateDirProvider?.invoke() ?: return
        val st = ReservoirStateStore(dir)
        store = st
        val result = st.load(nowMs)
        loadStatus = result.status
        droppedOnLoad = result.dropped
        for (s in result.sessions) restoreSession(s)
    }

    private fun restoreSession(s: ReservoirPersistedSession) {
        val carry = s.carry
        if (carry != null && !ReservoirShadow.restoreCarry(s.session, carry)) return
        s.cursor?.let { cursors[s.session] = it }
        lastAccess[s.session] = s.lastAccessMs
    }

    private fun persist(nowMs: Long) {
        val st = store ?: return
        val names = LinkedHashSet<String>()
        names += cursors.keys
        names += lastAccess.keys
        names += ReservoirShadow.carrySnapshot().keys
        val list = names.map { session ->
            ReservoirPersistedSession(
                session = session,
                cursor = cursors[session],
                carry = ReservoirShadow.carryOf(session),
                lastAccessMs = lastAccess[session] ?: 0L,
            )
        }
        runCatching { st.save(list, nowMs) }
    }

    /** 无新事件/全安静轮：只读行同步回 absent，carry 原样不动（与 1444 语义一致）。 */
    private fun absent(): Nothing? {
        ReservoirShadow.onRoundEnd(0L, emptyList())
        return null
    }

    /** 会话删除/结束时的显式重置口：清该会话 carry（保留游标防老事件重放），只动目标会话。 */
    fun resetSession(sessionId: Long?, nowMs: Long = ReservoirStateStore.NO_TIME) = synchronized(lock) {
        if (!stateLoaded && stateDirProvider != null) ensureLoaded(nowMs)
        val key = sessionKey(sessionId)
        ReservoirShadow.resetSession(key)
        persist(nowMs)
    }

    /** 回滚：摘掉 provider 与 1024 网，只读行回 absent（盘上状态保留，再开可恢复）。 */
    fun detach() = synchronized(lock) {
        enabledProvider = null
        eventProvider = null
        traceSink = null
        stateDirProvider = null
        resetRuntime()
        installs = 0L
        ReservoirShadow.detach()
    }

    private fun resetRuntime() {
        cursors.clear()
        lastAccess.clear()
        store = null
        stateLoaded = false
        lastEventId = null
        loadStatus = null
        droppedOnLoad = 0
    }

    fun resetForTest() = detach()

    fun lastConsumedEventId(): String? = synchronized(lock) { lastEventId }

    fun cursorOf(sessionId: Long?): String? = synchronized(lock) { cursors[sessionKey(sessionId)] }

    fun stateLoadStatus(): ReservoirLoadStatus? = synchronized(lock) { loadStatus }

    fun stateDroppedOnLoad(): Int = synchronized(lock) { droppedOnLoad }

    fun installCount(): Long = synchronized(lock) { installs }

    fun sessionKey(sessionId: Long?): String = sessionId?.toString() ?: ReservoirEventSource.UNKNOWN_SESSION
}

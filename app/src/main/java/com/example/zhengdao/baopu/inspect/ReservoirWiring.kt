// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十八批 · 1444 共享 reservoir 的**生产装配层**（生命周期 / 默认关 / 可回滚）。
//
// 生命周期三段：
//   ① 生产初始化路径（BaopuRuntime.build）调 install 一次，只登记三根 provider；
//      开关开则当场 ReservoirShadow.install(1024) 一次，关则不建网、不改任何状态；
//   ② 每轮收工（TriggerWiring.onRunSettled）调 onRunSettled：开关关直接 detach 回滚；
//      开且未装则补装一次（全程 guarded by isInstalled，绝不每轮重装清 carry）；
//   ③ 会话边界：feed.session 变化即重置目标会话 carry，多会话互不串用；
//      开关拨回 false ⇒ detach，回到与未接线逐字一致的 `[SNN时序] absent`。
//
// 影子只读：不裁决、不改档、不写盘、不进 ran 计数；1024 规模与冻结读出权重一字不动。
package com.example.zhengdao.baopu.inspect

import com.example.zhengdao.baopu.reservoir.ReservoirParams
import com.example.zhengdao.baopu.reservoir.ReservoirRoundReport
import com.example.zhengdao.baopu.reservoir.ReservoirShadow

internal object ReservoirWiring {

    /** 开关偏好名与键名；默认关（getBoolean(key, false)）。 */
    const val PREFS = "zhengdao-snn-reservoir"
    const val KEY = "snn_reservoir"

    @Volatile
    private var enabledProvider: (() -> Boolean)? = null
    @Volatile
    private var eventProvider: ((String?) -> ReservoirFeed?)? = null
    @Volatile
    private var traceSink: ((String) -> Unit)? = null

    private val lock = Any()
    private var lastEventId: String? = null
    private var lastSession: String? = null
    private var installs: Long = 0L

    /** 生产初始化路径唯一装配点：登记 provider；开关开则建一次 1024 网。 */
    fun install(
        enabled: () -> Boolean,
        events: (String?) -> ReservoirFeed?,
        trace: ((String) -> Unit)? = null,
        n: Int = ReservoirParams.N_DEFAULT,
    ) = synchronized(lock) {
        enabledProvider = enabled
        eventProvider = events
        traceSink = trace
        lastEventId = null
        lastSession = null
        installs = 0L
        if (enabled()) {
            ReservoirShadow.install(n = n)
            installs++
        } else {
            ReservoirShadow.detach()
        }
    }

    /** 每轮收工：从真实事件账取新事件，按会话边界推进 carry；默认关时零取数零状态。 */
    fun onRunSettled(sessionId: Long? = null): ReservoirRoundReport? = synchronized(lock) {
        val on = enabledProvider
        val ev = eventProvider
        if (on == null || ev == null || !on()) {
            // 开关拨回 false ⇒ 只摘掉 1024 网与只读行（可回滚）；provider 保留以便再次打开恢复
            if (ReservoirShadow.isInstalled()) ReservoirShadow.detach()
            return@synchronized null
        }
        if (!ReservoirShadow.isInstalled()) {
            ReservoirShadow.install()
            installs++
        }
        val feed = ev(lastEventId) ?: return@synchronized absent()
        if (feed.events.isEmpty()) return@synchronized absent()
        if (lastSession != null && lastSession != feed.session) {
            ReservoirShadow.resetSession(feed.session)
        }
        lastSession = feed.session
        lastEventId = feed.lastEventId
        val report = ReservoirShadow.onSessionRoundEnd(feed.session, feed.round, feed.events)
        if (report == null) absent()
        else {
            runCatching { traceSink?.invoke(report.line) }
            report
        }
    }

    /** 无新事件/全安静轮：只读行同步回 absent，carry 原样不动（与 1444 语义一致）。 */
    private fun absent(): Nothing? {
        ReservoirShadow.onRoundEnd(0L, emptyList())
        return null
    }

    /** 会话删除/新建时的显式重置口（不影响其他会话 carry）。 */
    fun resetSession(sessionId: Long?) = synchronized(lock) {
        val key = sessionKey(sessionId)
        ReservoirShadow.resetSession(key)
        if (lastSession == key) lastSession = null
    }

    /** 回滚：摘掉 provider 与 1024 网，只读行回 absent。 */
    fun detach() = synchronized(lock) {
        enabledProvider = null
        eventProvider = null
        traceSink = null
        lastEventId = null
        lastSession = null
        installs = 0L
        ReservoirShadow.detach()
    }

    fun resetForTest() = detach()

    fun lastConsumedEventId(): String? = synchronized(lock) { lastEventId }

    fun installCount(): Long = synchronized(lock) { installs }

    fun sessionKey(sessionId: Long?): String = sessionId?.toString() ?: "session:-"
}

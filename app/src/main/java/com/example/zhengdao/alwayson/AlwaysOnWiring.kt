// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · 常驻二原语的生产装配：本地库收件箱、启动恢复、既有调度器投递。
// 不新建调度器：唤醒预约的改约/取消只调既有 ScheduleScheduler.cancelSlot 与
// ScheduleRunner.rescheduleAll；收件箱只在启动/收尾时由既有启动路径唤醒处理。
package com.example.zhengdao.alwayson

import android.content.Context
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.safety.SafetyWiring
import com.example.zhengdao.baopu.science.time.RealClock
import com.example.zhengdao.core.RunLog
import com.example.zhengdao.schedule.ScheduleRunner
import com.example.zhengdao.schedule.ScheduleScheduler
import com.example.zhengdao.schedule.ScheduleStore
import com.example.zhengdao.schedule.ScheduleTask
import java.io.File

/** 唤醒预约的系统调度适配（生产唯一实现，落在既有 ScheduleScheduler 上）。 */
internal class ScheduleWakePort(context: Context) : WakeSchedulePort {

    private val app = context.applicationContext

    override fun onChanged(old: ScheduleTask?, new: ScheduleTask?) {
        if (old != null && (new == null || old.id != new.id || old.nextRunAtMs != new.nextRunAtMs)) {
            runCatching { ScheduleScheduler.cancelSlot(app, old) }
                .onFailure { log("撤旧唤醒槽失败 ${it.javaClass.simpleName}: ${it.message}") }
        }
        if (new != null) {
            runCatching { ScheduleRunner.rescheduleAll(app) }
                .onFailure { log("重排唤醒预约失败 ${it.javaClass.simpleName}: ${it.message}") }
        }
    }

    private fun log(line: String) = RunLog.log("常驻唤醒：$line")
}

internal object AlwaysOnWiring {

    fun store(context: Context): InboxStore = SqliteInboxStore(BaopuRuntime.db(context.applicationContext))

    fun ledger(context: Context): InboxLedger =
        InboxLedger.of(File(context.applicationContext.filesDir, "alwayson"))

    /** 入站 Handler 的生产入口：只落库，不启动执行。 */
    fun post(
        context: Context,
        eventId: String,
        kind: String,
        payload: String,
        nowMs: Long = RealClock.nowMillis(),
    ): InboxPostResult = InboxHandler.post(store(context), eventId, kind, payload, nowMs)

    /** Worker 的生产入口：停机闸拦住就不认领；起 Run 走 EngineInboxRunStarter（engine.send）。 */
    fun drainPending(
        context: Context,
        workerId: String = "always-on",
        maxEvents: Int = InboxRules.DEFAULT_DRAIN_LIMIT,
        nowProvider: () -> Long = { RealClock.nowMillis() },
    ): DrainSummary {
        val app = context.applicationContext
        val worker = InboxWorker(
            store = store(app),
            starter = EngineInboxRunStarter(app),
            ledger = ledger(app),
            workerId = workerId,
            clock = nowProvider,
            autoStartAllowed = { !SafetyWiring.blockAutoStartIfHalted("事件收件箱") },
        )
        return worker.drain(maxEvents)
    }

    /**
     * 进程启动时恢复：重排持久化的唤醒预约（照旧走 ScheduleRunner.rescheduleAll），
     * 再把库里残留的 pending/过期认领续跑（不丢事件）。都放后台线程，不占主线程。
     */
    fun install(context: Context) {
        val app = context.applicationContext
        Thread {
            runCatching { ScheduleRunner.rescheduleAll(app) }
                .onFailure { RunLog.log("常驻唤醒：启动重排失败 ${it.javaClass.simpleName}: ${it.message}") }
            runCatching { drainPending(app, workerId = "startup") }
                .onFailure { RunLog.log("常驻收件箱：启动续跑失败 ${it.javaClass.simpleName}: ${it.message}") }
        }.apply { isDaemon = true; name = "zhengdao-alwayson" }.start()
    }

    /** Run 结束时登记下一次唤醒（一次性预约，复用既有 ScheduleStore / 调度器）。 */
    fun registerWakeAfterRun(
        context: Context,
        wakeId: String,
        delayMs: Long,
        prompt: String,
        sessionId: Long,
        nowMs: Long = RealClock.nowMillis(),
    ): Boolean {
        val app = context.applicationContext
        return TimerWake.registerAfterRun(
            store = ScheduleStore.of(app),
            wakeId = wakeId,
            delayMs = delayMs,
            prompt = prompt,
            sessionId = sessionId,
            nowMs = nowMs,
            port = ScheduleWakePort(app),
        )
    }

    /** 改约（同一 wakeId）或取消：一次生效。 */
    fun rescheduleWake(
        context: Context,
        wakeId: String,
        delayMs: Long,
        prompt: String,
        sessionId: Long,
        nowMs: Long = RealClock.nowMillis(),
    ): Boolean = registerWakeAfterRun(context, wakeId, delayMs, prompt, sessionId, nowMs)

    fun cancelWake(context: Context, wakeId: String): Boolean {
        val app = context.applicationContext
        return TimerWake.cancel(ScheduleStore.of(app), wakeId, ScheduleWakePort(app))
    }

    /** 账的可见读数（界面/日志用：失败条数与最近失败原因）。 */
    fun inboxStatus(context: Context): InboxLedgerSummary = ledger(context).summary()
}
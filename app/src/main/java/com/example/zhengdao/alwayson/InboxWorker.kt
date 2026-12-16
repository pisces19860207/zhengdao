// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · 收件箱 Worker（干）：取 pending → 起一次 Run → 回写 done/failed＋原因。
//
// 权限红线：这里只调注入的 [InboxRunStarter]（生产实现只走 RunEngine.send，即用户输入框
// 同一个入口，确认制/授权档/工具闸全照旧）；本文件不碰任何工具执行器、不绕审批。
package com.example.zhengdao.alwayson

import com.example.zhengdao.baopu.science.time.RealClock
import com.example.zhengdao.core.RunLog

/** 起一次 Run 的出口（生产＝AlwaysOnRunStarter，测试＝计数/故障替身）。 */
internal fun interface InboxRunStarter {
    fun start(event: InboxEvent, nowMs: Long): InboxStart
}

internal class InboxWorker(
    private val store: InboxStore,
    private val starter: InboxRunStarter,
    private val ledger: InboxLedger,
    private val workerId: String,
    private val clock: () -> Long = { RealClock.nowMillis() },
    private val autoStartAllowed: () -> Boolean = { true },
) {

    /**
     * 取 pending 逐条处理，直到没有可认领的或到本轮上限。
     * 每条事件的认领是原子的：两 worker 同时取同一条 ⇒ 只有一个拿到、只有一条进 done。
     */
    fun drain(maxEvents: Int = InboxRules.DEFAULT_DRAIN_LIMIT): DrainSummary {
        val now = clock()
        if (!autoStartAllowed()) {
            RunLog.log("常驻收件箱：自动启动被停机闸拦下，pending 原样保留（worker=$workerId）")
            return DrainSummary(0, 0, 0, 0, blocked = true)
        }
        val requeued = runCatching { store.requeueStale(now - InboxRules.CLAIM_LEASE_MS, now) }
            .onFailure { RunLog.log("常驻收件箱：回收过期认领失败 ${it.javaClass.simpleName}: ${it.message}") }
            .getOrDefault(0)
        var claimed = 0
        var done = 0
        var failed = 0
        val attempted = HashSet<String>()
        while (claimed < maxEvents) {
            val event = claimOne() ?: break
            if (!attempted.add(event.eventId)) {
                // 刚重排回 pending 的事件本轮不再碰（避免一趟里把重试次数刷光）。
                runCatching { store.release(event.eventId, workerId, clock()) }
                break
            }
            claimed++
            val outcome = process(event)
            if (outcome == InboxOutcome.DONE) done++ else if (outcome == InboxOutcome.FAILED) failed++
        }
        return DrainSummary(claimed, done, failed, requeued)
    }

    private fun claimOne(): InboxEvent? = runCatching { store.claimNext(workerId, clock()) }
        .onFailure { RunLog.log("常驻收件箱：认领失败 ${it.javaClass.simpleName}: ${it.message}") }
        .getOrNull()

    private fun process(event: InboxEvent): InboxOutcome {
        val started = runCatching { starter.start(event, clock()) }
            .getOrElse { InboxStart.Failed("${it.javaClass.simpleName}: ${it.message ?: "start_failed"}") }
        return when (started) {
            is InboxStart.Accepted -> markDone(event, started.sessionId)
            is InboxStart.Failed -> markFailed(event, started.reason)
        }
    }

    private fun markDone(event: InboxEvent, sessionId: Long): InboxOutcome {
        val now = clock()
        val ok = runCatching { store.complete(event.eventId, workerId, sessionId, now) }.getOrDefault(false)
        if (ok) {
            recordLedger(InboxRules.afterDone(event, sessionId, now))
            RunLog.log("常驻收件箱：event=${event.eventId} done（session=$sessionId）")
            return InboxOutcome.DONE
        }
        val reason = "complete_rejected"
        RunLog.log("常驻收件箱：event=${event.eventId} 回写 done 失败（$reason）")
        return InboxOutcome.OTHER
    }

    private fun markFailed(event: InboxEvent, reason: String): InboxOutcome {
        val now = clock()
        val next = InboxRules.afterFailure(event, reason, now)
        val ok = runCatching {
            store.recordFailure(event.eventId, workerId, next.state, reason, now)
        }.getOrDefault(false)
        if (ok) {
            recordLedger(next)
            val tail = if (next.state == InboxState.FAILED) "failed" else "retry ${next.retryCount}/${next.maxAttempts}"
            RunLog.log("常驻收件箱：event=${event.eventId} $tail：$reason")
        } else {
            RunLog.log("常驻收件箱：event=${event.eventId} 失败回写也未命中：$reason")
        }
        return if (next.state == InboxState.FAILED) InboxOutcome.FAILED else InboxOutcome.RETRY
    }

    private fun recordLedger(event: InboxEvent) {
        val ok = ledger.append(
            InboxLedgerLine(
                eventId = event.eventId,
                state = event.state,
                reason = event.lastError,
                retryCount = event.retryCount,
                sessionId = event.sessionId,
                atMs = event.updatedAtMs,
            ),
        )
        if (!ok) RunLog.log("常驻收件箱：event=${event.eventId} 账没写成（状态已落库）")
    }

    private enum class InboxOutcome { DONE, FAILED, RETRY, OTHER }
}
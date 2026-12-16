// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · 收件箱纯判据：默认上限、失败重试与终态、租约时长。
package com.example.zhengdao.alwayson

internal object InboxRules {

    /** 同一条事件最多尝试几次（含第一次）；到上限写 failed 并留原因。 */
    const val DEFAULT_MAX_ATTEMPTS = 3

    /** 认领后多久算「worker 已死」可回收（防进程被杀卡在 claimed）。 */
    const val CLAIM_LEASE_MS = 10 * 60 * 1000L

    /** 一趟 drain 最多处理几条（一次只起少量 Run，不刷屏）。 */
    const val DEFAULT_DRAIN_LIMIT = 8

    /** 新事件：未尝试、未认领、未完成。 */
    fun newPending(
        eventId: String,
        kind: String,
        payload: String,
        nowMs: Long,
        maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
    ): InboxEvent = InboxEvent(
        eventId = eventId,
        kind = kind,
        payload = payload,
        state = InboxState.PENDING,
        maxAttempts = maxAttempts,
        createdAtMs = nowMs,
        updatedAtMs = nowMs,
    )

    /** 投递校验：event_id 与内容都不能为空，重试上限至少 1。 */
    fun isValidDelivery(eventId: String, payload: String, maxAttempts: Int): Boolean =
        eventId.isNotBlank() && payload.isNotBlank() && maxAttempts >= 1

    /**
     * 启动失败后回写：retry_count +1；未到上限 ⇒ 退回 pending 等下次，
     * 到上限 ⇒ failed 并保留原因（finishedAt 有值）。
     */
    fun afterFailure(event: InboxEvent, reason: String, nowMs: Long): InboxEvent {
        val retry = event.retryCount + 1
        val terminal = retry >= event.maxAttempts
        return event.copy(
            state = if (terminal) InboxState.FAILED else InboxState.PENDING,
            retryCount = retry,
            lastError = reason,
            claimedBy = "",
            claimedAtMs = 0L,
            updatedAtMs = nowMs,
            finishedAtMs = if (terminal) nowMs else 0L,
        )
    }

    /** Run 已受理：done 并记下落到哪个会话。 */
    fun afterDone(event: InboxEvent, sessionId: Long, nowMs: Long): InboxEvent = event.copy(
        state = InboxState.DONE,
        sessionId = sessionId,
        lastError = "",
        updatedAtMs = nowMs,
        finishedAtMs = nowMs,
    )
}
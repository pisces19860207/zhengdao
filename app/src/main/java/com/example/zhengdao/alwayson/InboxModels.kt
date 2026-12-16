// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · 常驻二原语之一：Event Inbox 的纯数据形状（零 Android 依赖）。
package com.example.zhengdao.alwayson

import org.json.JSONObject

/** 收件箱状态机：pending → claimed → done / failed（失败未到上限退回 pending 等重试）。 */
internal enum class InboxState(val wire: String) {
    PENDING("pending"),
    CLAIMED("claimed"),
    DONE("done"),
    FAILED("failed"),
    ;

    companion object {
        fun fromWire(raw: String?): InboxState =
            entries.firstOrNull { it.wire == raw } ?: PENDING
    }
}

/** 一条入站事件（落库行）。eventId 是唯一去重键。 */
internal data class InboxEvent(
    val eventId: String,
    val kind: String,
    val payload: String,
    val state: InboxState,
    val retryCount: Int = 0,
    val maxAttempts: Int = InboxRules.DEFAULT_MAX_ATTEMPTS,
    val sessionId: Long = -1L,
    val claimedBy: String = "",
    val claimedAtMs: Long = 0L,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val finishedAtMs: Long = 0L,
    val lastError: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("event_id", eventId)
        put("kind", kind)
        put("payload", payload)
        put("state", state.wire)
        put("retry_count", retryCount)
        put("max_attempts", maxAttempts)
        put("session_id", sessionId)
        put("claimed_by", claimedBy)
        put("claimed_at", claimedAtMs)
        put("created_at", createdAtMs)
        put("updated_at", updatedAtMs)
        put("finished_at", finishedAtMs)
        put("last_error", lastError)
    }

    companion object {
        fun fromJson(o: JSONObject): InboxEvent? {
            val id = o.optString("event_id")
            if (id.isBlank()) return null
            return InboxEvent(
                eventId = id,
                kind = o.optString("kind"),
                payload = o.optString("payload"),
                state = InboxState.fromWire(o.optString("state")),
                retryCount = o.optInt("retry_count", 0),
                maxAttempts = o.optInt("max_attempts", InboxRules.DEFAULT_MAX_ATTEMPTS),
                sessionId = o.optLong("session_id", -1L),
                claimedBy = o.optString("claimed_by"),
                claimedAtMs = o.optLong("claimed_at", 0L),
                createdAtMs = o.optLong("created_at", 0L),
                updatedAtMs = o.optLong("updated_at", 0L),
                finishedAtMs = o.optLong("finished_at", 0L),
                lastError = o.optString("last_error"),
            )
        }
    }
}

/** 一次投递的结论（Handler 只落库，不启动任何执行）。 */
internal enum class InboxPostResult {
    ENQUEUED,
    DUPLICATE,
    INVALID,
}

/** Worker 启动一次 Run 的出口结果。 */
internal sealed interface InboxStart {
    /** Run 已受理（STARTED / QUEUED）。 */
    data class Accepted(val sessionId: Long) : InboxStart

    /** 启动失败或拒绝，[reason] 必须可读、落库与落账。 */
    data class Failed(val reason: String) : InboxStart
}

/** 一趟 drain 的读数（失败/阻断都如实计数，不静默）。 */
internal data class DrainSummary(
    val claimed: Int,
    val done: Int,
    val failed: Int,
    val requeued: Int,
    val blocked: Boolean = false,
    val storeError: String = "",
) {
    val processed: Int get() = done + failed
}
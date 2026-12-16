// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · 收件箱 Handler（收）：只落库，不启动 agent / Worker / Run。
// 「接收与执行分离」的红线就在这一个文件：这里没有任何引擎或执行器引用。
package com.example.zhengdao.alwayson

internal object InboxHandler {

    /**
     * 外部事件入口（手机上就是一条入站 API / Intent / 工具调用落到这里）。
     * 同一 event_id 重复到达 ⇒ 只留第一条，后续返回 [InboxPostResult.DUPLICATE]。
     */
    fun post(
        store: InboxStore,
        eventId: String,
        kind: String,
        payload: String,
        nowMs: Long,
        maxAttempts: Int = InboxRules.DEFAULT_MAX_ATTEMPTS,
    ): InboxPostResult {
        if (!InboxRules.isValidDelivery(eventId, payload, maxAttempts)) return InboxPostResult.INVALID
        val event = InboxRules.newPending(eventId, kind, payload, nowMs, maxAttempts)
        return if (store.insertIfAbsent(event)) InboxPostResult.ENQUEUED else InboxPostResult.DUPLICATE
    }
}
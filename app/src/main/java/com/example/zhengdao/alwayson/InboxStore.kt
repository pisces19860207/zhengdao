// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · 收件箱存储端口（生产＝BaopuDb 的 SqliteInboxStore，测试＝真临时文件实现）。
package com.example.zhengdao.alwayson

/**
 * 持久化端口。实现必须保证：
 * - [insertIfAbsent] 原子去重（event_id 唯一键）；
 * - [claimNext] 原子认领（同一时刻同一条只有一个 worker 能拿到）；
 * - [complete] / [recordFailure] 只允许当前认领者回写自己那条。
 * 核心状态机只依赖这个端口，因此不强绑 Android SQLite，JVM 上也能跑真持久化测试。
 */
internal interface InboxStore {
    /** 插入一条新事件；已存在（同 event_id）⇒ 返回 false，不覆盖、不重置。 */
    fun insertIfAbsent(event: InboxEvent): Boolean

    /** 认领最早一条 pending；没有可认领的 ⇒ null。 */
    fun claimNext(workerId: String, nowMs: Long): InboxEvent?

    /** 回写 done（仅当仍由 workerId 认领）；返回是否命中。 */
    fun complete(eventId: String, workerId: String, sessionId: Long, nowMs: Long): Boolean

    /** 回写失败/重排（仅当仍由 workerId 认领）；nextState 由 [InboxRules.afterFailure] 算好。 */
    fun recordFailure(
        eventId: String,
        workerId: String,
        nextState: InboxState,
        reason: String,
        nowMs: Long,
    ): Boolean

    /** 本轮不能再处理（例如刚重排回 pending 又被本趟认领）：原样放回 pending，不计重试。 */
    fun release(eventId: String, workerId: String, nowMs: Long): Boolean

    /** 把租约过期仍停在 claimed 的事件退回 pending；返回条数。 */
    fun requeueStale(cutoffMs: Long, nowMs: Long): Int

    fun get(eventId: String): InboxEvent?

    fun list(): List<InboxEvent>
}
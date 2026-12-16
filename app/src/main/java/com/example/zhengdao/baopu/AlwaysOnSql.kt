// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · 常驻二原语：事件收件箱（event_inbox）的 SQL 字面量与纯语句构造。
// 与 BaopuDb 同库同源：迁移体只调 [DDL]，语句只经 [SqliteInboxStore] 进库。
package com.example.zhengdao.baopu

/**
 * v28 事件收件箱表：event_id 为唯一去重键，状态机 pending/claimed/done/failed，
 * 带重试计数、时间戳与失败原因（原因必须落库，界面/账里可见，不静默吞）。
 */
internal object AlwaysOnSql {

    const val TABLE = "event_inbox"

    const val COL_EVENT_ID = "event_id"
    const val COL_KIND = "kind"
    const val COL_PAYLOAD = "payload"
    const val COL_STATE = "state"
    const val COL_RETRY_COUNT = "retry_count"
    const val COL_MAX_ATTEMPTS = "max_attempts"
    const val COL_SESSION_ID = "session_id"
    const val COL_CLAIMED_BY = "claimed_by"
    const val COL_CLAIMED_AT = "claimed_at"
    const val COL_CREATED_AT = "created_at"
    const val COL_UPDATED_AT = "updated_at"
    const val COL_FINISHED_AT = "finished_at"
    const val COL_LAST_ERROR = "last_error"

    /** 建表与索引（IF NOT EXISTS ⇒ 新装与升级走同一条路、重复跑不炸）。 */
    val DDL: List<String> = listOf(
        """CREATE TABLE IF NOT EXISTS event_inbox(
            event_id TEXT PRIMARY KEY,
            kind TEXT NOT NULL,
            payload TEXT NOT NULL,
            state TEXT NOT NULL,
            retry_count INTEGER NOT NULL DEFAULT 0,
            max_attempts INTEGER NOT NULL DEFAULT 3,
            session_id INTEGER NOT NULL DEFAULT -1,
            claimed_by TEXT NOT NULL DEFAULT '',
            claimed_at INTEGER NOT NULL DEFAULT 0,
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL,
            finished_at INTEGER NOT NULL DEFAULT 0,
            last_error TEXT NOT NULL DEFAULT ''
        )""",
        "CREATE INDEX IF NOT EXISTS idx_event_inbox_state ON event_inbox(state, created_at, event_id)",
    )

    /** 幂等投递：同一 event_id 已在表里 ⇒ 0 行受影响（不覆盖、不重置状态）。 */
    fun insertEvent(
        eventId: String,
        kind: String,
        payload: String,
        state: String,
        maxAttempts: Int,
        sessionId: Long,
        createdAtMs: Long,
        updatedAtMs: Long,
    ): BaopuSql.Stmt = BaopuSql.Stmt(
        "INSERT OR IGNORE INTO event_inbox " +
            "(event_id, kind, payload, state, retry_count, max_attempts, session_id, " +
            "claimed_by, claimed_at, created_at, updated_at, finished_at, last_error) " +
            "VALUES (?, ?, ?, ?, 0, ?, ?, '', 0, ?, ?, 0, '')",
        arrayOf(
            eventId,
            kind,
            payload,
            state,
            maxAttempts.toString(),
            sessionId.toString(),
            createdAtMs.toString(),
            updatedAtMs.toString(),
        ),
    )

    /** 挑一条最早的 pending 候选（认领前先选，真正认领靠 [claimUpdate] 的条件更新）。 */
    fun claimCandidate(): BaopuSql.Stmt = BaopuSql.Stmt(
        "SELECT event_id FROM event_inbox WHERE state = 'pending' " +
            "ORDER BY created_at ASC, event_id ASC LIMIT 1",
        emptyArray(),
    )

    /**
     * 原子认领：只有 state 仍为 pending 时才改成 claimed（返回受影响行数 = 1 才算抢到）。
     * 两个 worker 同时抢同一条 ⇒ 只有一个 UPDATE 命中，另一个拿 0 行。
     */
    fun claimUpdate(eventId: String, workerId: String, nowMs: Long): BaopuSql.Stmt = BaopuSql.Stmt(
        "UPDATE event_inbox SET state = 'claimed', claimed_by = ?, claimed_at = ?, updated_at = ? " +
            "WHERE event_id = ? AND state = 'pending'",
        arrayOf(workerId, nowMs.toString(), nowMs.toString(), eventId),
    )

    /** 认领者回写 done：必须仍是自己认领的那条（别人的 / 已终态的不动）。 */
    fun markDone(eventId: String, workerId: String, sessionId: Long, nowMs: Long): BaopuSql.Stmt = BaopuSql.Stmt(
        "UPDATE event_inbox SET state = 'done', session_id = ?, updated_at = ?, finished_at = ?, last_error = '' " +
            "WHERE event_id = ? AND state = 'claimed' AND claimed_by = ?",
        arrayOf(sessionId.toString(), nowMs.toString(), nowMs.toString(), eventId, workerId),
    )

    /** 认领者回写失败或重排：retry_count +1，失败原因落 last_error（终态 failed 记 finished_at）。 */
    fun recordFailure(
        eventId: String,
        workerId: String,
        nextState: String,
        reason: String,
        nowMs: Long,
    ): BaopuSql.Stmt = BaopuSql.Stmt(
        "UPDATE event_inbox SET state = ?, retry_count = retry_count + 1, last_error = ?, " +
            "updated_at = ?, finished_at = ?, claimed_by = '', claimed_at = 0 " +
            "WHERE event_id = ? AND state = 'claimed' AND claimed_by = ?",
        arrayOf(
            nextState,
            reason,
            nowMs.toString(),
            if (nextState == "failed") nowMs.toString() else "0",
            eventId,
            workerId,
        ),
    )

    /** 同一趟 drain 里刚重排回 pending 的事件又被认领：退回 pending，不计重试。 */
    fun release(eventId: String, workerId: String, nowMs: Long): BaopuSql.Stmt = BaopuSql.Stmt(
        "UPDATE event_inbox SET state = 'pending', claimed_by = '', claimed_at = 0, updated_at = ? " +
            "WHERE event_id = ? AND state = 'claimed' AND claimed_by = ?",
        arrayOf(nowMs.toString(), eventId, workerId),
    )

    /** 进程被杀留下的过期认领：租约过期后退回 pending（下次启动接着干）。 */
    fun requeueStale(cutoffMs: Long, nowMs: Long): BaopuSql.Stmt = BaopuSql.Stmt(
        "UPDATE event_inbox SET state = 'pending', claimed_by = '', claimed_at = 0, updated_at = ? " +
            "WHERE state = 'claimed' AND claimed_at > 0 AND claimed_at < ?",
        arrayOf(nowMs.toString(), cutoffMs.toString()),
    )

    fun selectById(eventId: String): BaopuSql.Stmt = BaopuSql.Stmt(
        "SELECT $SELECT_COLS FROM event_inbox WHERE event_id = ?",
        arrayOf(eventId),
    )

    fun selectAll(): BaopuSql.Stmt = BaopuSql.Stmt(
        "SELECT $SELECT_COLS FROM event_inbox ORDER BY created_at ASC, event_id ASC",
        emptyArray(),
    )

    private const val SELECT_COLS =
        "event_id, kind, payload, state, retry_count, max_attempts, session_id, " +
            "claimed_by, claimed_at, created_at, updated_at, finished_at, last_error"
}
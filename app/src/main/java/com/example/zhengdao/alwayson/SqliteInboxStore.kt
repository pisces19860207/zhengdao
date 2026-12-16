// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · 收件箱的 BaopuDb 实现（与既有 DB 同源：baopu.db 的 event_inbox 表）。
// 全部写走 BaopuDb.write（单写者），读写都只经 AlwaysOnSql 的语句；认领在事务里做
// SELECT 候选 + UPDATE ... WHERE state='pending'，受影响行数 = 1 才拿到。
package com.example.zhengdao.alwayson

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement
import com.example.zhengdao.baopu.AlwaysOnSql
import com.example.zhengdao.baopu.BaopuDb
import com.example.zhengdao.baopu.BaopuSql
import com.example.zhengdao.core.RunLog

internal class SqliteInboxStore(private val db: BaopuDb) : InboxStore {

    override fun insertIfAbsent(event: InboxEvent): Boolean {
        val stmt = AlwaysOnSql.insertEvent(
            eventId = event.eventId,
            kind = event.kind,
            payload = event.payload,
            state = event.state.wire,
            maxAttempts = event.maxAttempts,
            sessionId = event.sessionId,
            createdAtMs = event.createdAtMs,
            updatedAtMs = event.updatedAtMs,
        )
        return runCatching { db.write { d -> execUpdate(d, stmt) > 0 }.get() }
            .onFailure { log("投递落库失败 ${it.javaClass.simpleName}: ${it.message}") }
            .getOrDefault(false)
    }

    override fun claimNext(workerId: String, nowMs: Long): InboxEvent? {
        val candidate = AlwaysOnSql.claimCandidate()
        return runCatching {
            db.write { d ->
                d.beginTransaction()
                try {
                    val id = d.rawQuery(candidate.sql, candidate.args).use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                    val out = if (id == null) {
                        null
                    } else {
                        val update = AlwaysOnSql.claimUpdate(id, workerId, nowMs)
                        if (execUpdate(d, update) == 1) queryOne(d, AlwaysOnSql.selectById(id)) else null
                    }
                    d.setTransactionSuccessful()
                    out
                } finally {
                    d.endTransaction()
                }
            }.get()
        }.onFailure { log("认领失败 ${it.javaClass.simpleName}: ${it.message}") }.getOrNull()
    }

    override fun complete(eventId: String, workerId: String, sessionId: Long, nowMs: Long): Boolean {
        val stmt = AlwaysOnSql.markDone(eventId, workerId, sessionId, nowMs)
        return runCatching { db.write { d -> execUpdate(d, stmt) == 1 }.get() }
            .onFailure { log("回写 done 失败 ${it.javaClass.simpleName}: ${it.message}") }
            .getOrDefault(false)
    }

    override fun recordFailure(
        eventId: String,
        workerId: String,
        nextState: InboxState,
        reason: String,
        nowMs: Long,
    ): Boolean {
        val stmt = AlwaysOnSql.recordFailure(eventId, workerId, nextState.wire, reason, nowMs)
        return runCatching { db.write { d -> execUpdate(d, stmt) == 1 }.get() }
            .onFailure { log("回写失败态失败 ${it.javaClass.simpleName}: ${it.message}") }
            .getOrDefault(false)
    }

    override fun release(eventId: String, workerId: String, nowMs: Long): Boolean {
        val stmt = AlwaysOnSql.release(eventId, workerId, nowMs)
        return runCatching { db.write { d -> execUpdate(d, stmt) == 1 }.get() }
            .onFailure { log("放回 pending 失败 ${it.javaClass.simpleName}: ${it.message}") }
            .getOrDefault(false)
    }

    override fun requeueStale(cutoffMs: Long, nowMs: Long): Int {
        val stmt = AlwaysOnSql.requeueStale(cutoffMs, nowMs)
        return runCatching { db.write { d -> execUpdate(d, stmt) }.get() }
            .onFailure { log("回收过期认领失败 ${it.javaClass.simpleName}: ${it.message}") }
            .getOrDefault(0)
    }

    override fun get(eventId: String): InboxEvent? = runCatching {
        val stmt = AlwaysOnSql.selectById(eventId)
        db.read { d -> queryOne(d, stmt) }
    }.onFailure { log("读事件失败 ${it.javaClass.simpleName}: ${it.message}") }.getOrNull()

    override fun list(): List<InboxEvent> = runCatching {
        val stmt = AlwaysOnSql.selectAll()
        db.read { d ->
            val out = ArrayList<InboxEvent>()
            d.rawQuery(stmt.sql, stmt.args).use { c -> while (c.moveToNext()) parseRow(c)?.let { out += it } }
            out
        }
    }.onFailure { log("列事件失败 ${it.javaClass.simpleName}: ${it.message}") }.getOrDefault(emptyList())

    private fun queryOne(d: SQLiteDatabase, stmt: BaopuSql.Stmt): InboxEvent? =
        d.rawQuery(stmt.sql, stmt.args).use { c -> if (c.moveToFirst()) parseRow(c) else null }

    private fun parseRow(c: Cursor): InboxEvent? {
        val id = c.getString(0)
        if (id.isNullOrBlank()) return null
        return InboxEvent(
            eventId = id,
            kind = c.getString(1).orEmpty(),
            payload = c.getString(2).orEmpty(),
            state = InboxState.fromWire(c.getString(3)),
            retryCount = c.getInt(4),
            maxAttempts = c.getInt(5),
            sessionId = c.getLong(6),
            claimedBy = c.getString(7).orEmpty(),
            claimedAtMs = c.getLong(8),
            createdAtMs = c.getLong(9),
            updatedAtMs = c.getLong(10),
            finishedAtMs = c.getLong(11),
            lastError = c.getString(12).orEmpty(),
        )
    }

    private fun execUpdate(d: SQLiteDatabase, stmt: BaopuSql.Stmt): Int =
        d.compileStatement(stmt.sql).use { s ->
            bind(s, stmt.args)
            s.executeUpdateDelete()
        }

    private fun bind(s: SQLiteStatement, args: Array<String?>) {
        s.clearBindings()
        args.forEachIndexed { i, arg ->
            if (arg == null) s.bindNull(i + 1) else s.bindString(i + 1, arg)
        }
    }

    private fun log(line: String) = RunLog.log("常驻收件箱：$line")
}
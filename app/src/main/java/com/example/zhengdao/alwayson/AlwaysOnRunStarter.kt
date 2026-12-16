// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · 收件箱 Worker 的生产出口：起 Run 只走 RunEngine.createSession / send。
// 与 ScheduleRunner 的 engineSender 同一条红线：不调任何工具执行器、不替用户点确认、
// 不碰授权档（AskGovernance / AskTier）——确认制、三档授权、工具闸全在既有引擎里照旧过。
package com.example.zhengdao.alwayson

import android.content.Context
import com.example.zhengdao.R
import com.example.zhengdao.baopu.BaopuDb
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.BaopuSql
import com.example.zhengdao.baopu.BaopuWorkspace
import com.example.zhengdao.baopu.agent.SendAcceptance
import com.example.zhengdao.core.RunLog

internal class EngineInboxRunStarter(context: Context) : InboxRunStarter {

    private val app = context.applicationContext

    override fun start(event: InboxEvent, nowMs: Long): InboxStart = runCatching {
        val db = BaopuRuntime.db(app)
        val engine = BaopuRuntime.engine(app)
        val sid = if (event.sessionId > 0L && sessionAlive(db, event.sessionId)) {
            event.sessionId
        } else {
            createSession(db, engine, event, nowMs)
        }
        when (val verdict = engine.send(sid, event.payload)) {
            SendAcceptance.STARTED, SendAcceptance.QUEUED -> InboxStart.Accepted(sid)
            SendAcceptance.REFUSED_EMPTY -> InboxStart.Failed("empty_payload")
            SendAcceptance.REFUSED_BUSY_OTHER_SESSION -> InboxStart.Failed("other_session_busy")
            SendAcceptance.REFUSED_QUEUE_FULL -> InboxStart.Failed("queue_full")
            else -> InboxStart.Failed("send_refused:${verdict.name}")
        }
    }.getOrElse {
        RunLog.log("常驻收件箱：启动 Run 抛异常 ${it.javaClass.simpleName}: ${it.message}")
        InboxStart.Failed("${it.javaClass.simpleName}: ${it.message ?: "start_failed"}")
    }

    private fun createSession(
        db: BaopuDb,
        engine: com.example.zhengdao.baopu.agent.RunEngine,
        event: InboxEvent,
        nowMs: Long,
    ): Long {
        val title = app.getString(R.string.sched_session_title, event.kind.ifBlank { "event" }).take(40)
        val created = engine.createSession(title = title, now = nowMs)
        val path = BaopuWorkspace.hostDir(app).absolutePath
        runCatching {
            val stmt = BaopuSql.setSessionWorkspace(created, path)
            db.write { d -> d.execSQL(stmt.sql, stmt.args) }.get()
        }.onFailure {
            RunLog.log("常驻收件箱：新建会话后记工作区失败 ${it.javaClass.simpleName}: ${it.message}")
        }
        return created
    }

    private fun sessionAlive(db: BaopuDb, sessionId: Long): Boolean = runCatching {
        db.read { d ->
            d.rawQuery(
                "SELECT 1 FROM session WHERE id = ? AND deleted_at IS NULL",
                arrayOf(sessionId.toString()),
            ).use { c -> c.moveToFirst() }
        }
    }.getOrDefault(false)
}
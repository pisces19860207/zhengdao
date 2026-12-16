// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百二十一批 · 收件箱账：每次终态/失败追加一行 JSONL，失败原因可查（不静默吞）。
package com.example.zhengdao.alwayson

import com.example.zhengdao.core.RunLog
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/** 账里的一行（只存必要字段：事件 id / 状态 / 原因 / 重试次数 / 会话 / 时刻）。 */
internal data class InboxLedgerLine(
    val eventId: String,
    val state: InboxState,
    val reason: String,
    val retryCount: Int,
    val sessionId: Long,
    val atMs: Long,
)

/** 账的汇总（界面/状态口直接读它：失败条数与最后一条失败原因可见）。 */
internal data class InboxLedgerSummary(
    val entries: Int,
    val done: Int,
    val retried: Int,
    val failed: Int,
    val lastFailureId: String,
    val lastFailureReason: String,
) {
    /** 一行可读摘要（给界面/日志/报告用，全空也给「无失败」而不是空串）。 */
    fun line(): String =
        "收件箱账：共 $entries 条｜完成 $done｜重试 $retried｜失败 $failed" +
            if (lastFailureId.isBlank()) "" else "｜最近失败 $lastFailureId：$lastFailureReason"
}

internal class InboxLedger(val file: File) {

    /** 追加一行；写失败不静默（记 RunLog 并返回 false）。 */
    fun append(line: InboxLedgerLine): Boolean = synchronized(LOCK) {
        val text = JSONObject().apply {
            put("event_id", line.eventId)
            put("state", line.state.wire)
            put("reason", line.reason)
            put("retry_count", line.retryCount)
            put("session_id", line.sessionId)
            put("at_ms", line.atMs)
        }.toString() + "\n"
        runCatching {
            file.parentFile?.mkdirs()
            FileOutputStream(file, true).use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
                runCatching { out.fd.sync() }
            }
            true
        }.onFailure {
            RunLog.log("常驻收件箱：账写失败 ${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(false)
    }

    /** 读回全部账行（坏行跳过并留日志，不因一行坏账把整本账吞掉）。 */
    fun read(): List<InboxLedgerLine> = synchronized(LOCK) {
        if (!file.isFile) return@synchronized emptyList()
        val rows = ArrayList<InboxLedgerLine>()
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
        for (raw in text.lineSequence()) {
            if (raw.isBlank()) continue
            val parsed = runCatching {
                val o = JSONObject(raw)
                InboxLedgerLine(
                    eventId = o.optString("event_id"),
                    state = InboxState.fromWire(o.optString("state")),
                    reason = o.optString("reason"),
                    retryCount = o.optInt("retry_count", 0),
                    sessionId = o.optLong("session_id", -1L),
                    atMs = o.optLong("at_ms", 0L),
                )
            }.getOrNull()
            if (parsed == null) {
                RunLog.log("常驻收件箱：账里有一行读不出，已跳过（${file.name}）")
            } else {
                rows += parsed
            }
        }
        rows
    }

    /** 汇总：失败条数与最近一条失败原因（界面/账里可见的读数口）。 */
    fun summary(): InboxLedgerSummary {
        val rows = read()
        val failed = rows.filter { it.state == InboxState.FAILED }
        val last = failed.lastOrNull()
        return InboxLedgerSummary(
            entries = rows.size,
            done = rows.count { it.state == InboxState.DONE },
            retried = rows.count { it.state == InboxState.PENDING },
            failed = failed.size,
            lastFailureId = last?.eventId.orEmpty(),
            lastFailureReason = last?.reason.orEmpty(),
        )
    }

    companion object {
        const val DIR_NAME = "alwayson"
        const val FILE_NAME = "inbox_ledger.jsonl"

        private val LOCK = InboxLedger::class.java

        fun of(rootDir: File): InboxLedger = InboxLedger(File(File(rootDir, DIR_NAME), FILE_NAME))
    }
}
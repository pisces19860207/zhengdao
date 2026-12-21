// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十八批 · 1444 reservoir 的**真实事件流给源**（生产链 ②）。
//
// 由来：1444 只做离线 880 账本 replay，生产态 ReservoirShadow.install/onRoundEnd 零调用者，
// WorldModel.snnReservoir() 只会回显 `[SNN时序] absent`。本件不造模拟事件，只读 776 每轮
// 收工由 LoopService.settle 写入的 `<工作区>/记忆/智能闭环/事件账.jsonl`，把真实事件的
// 既有字段逐通道翻译成 8 通道 TemporalEvent：
//   · worldEventTier ← WORLD_STATE 的 simCalled / simBeats 分桶（真实调用部件数/走拍数）
//   · tierChange     ← 相邻 WORLD_STATE 的 worldEventTier 差
//   · rpe            ← 相邻 WORLD_STATE 的 simAbsent 差（缺席数变化＝真实预测误差信号）
//   · latencyBucket  ← BItemp 的 transactionTimeMs − validTimeMs（真实入账延迟）
//   · anomaly        ← simConflicts ＋ CONFLICT 事件
//   · surprise       ← simPending ＋ ESCALATION 事件
//   · session / zone ← ROUND_SETTLED 的 sessionId 字段与事件 kind
// 事件账里没有工具成败字段 ⇒ toolOutcome 恒 0，不编造。事件既不是裁决也不写档。
package com.example.zhengdao.baopu.inspect

import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.LoopEvent
import com.example.zhengdao.baopu.loop.LoopEventKind
import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.reservoir.TemporalEvent
import java.io.File

/** 一轮从真实事件账取出的 reservoir 输入（带游标与轮号，游标之后才推进 carry）。 */
internal data class ReservoirFeed(
    val session: String,
    val round: Long,
    val events: List<TemporalEvent>,
    val lastEventId: String?,
    val rawCount: Int,
)

internal object ReservoirEventSource {

    /** 单轮最多 fed 入的事件条数（有界，避免旧账积累拖慢收工）。 */
    const val MAX_EVENTS_PER_ROUND = 64

    /** 生产入口：直接读 776 事件账（每轮收工由 LoopService.settle 落账）。 */
    fun feed(wsRoot: File, afterId: String? = null): ReservoirFeed? =
        fromEvents(LoopLedger(wsRoot).events(), afterId = afterId)

    /** 纯翻译：从既有 [LoopEvent] 列表生产者输入；[afterId] 之后有新事件才返回 feed。 */
    fun fromEvents(rows: List<LoopEvent>, afterId: String? = null): ReservoirFeed? {
        val start = if (afterId == null) {
            0
        } else {
            val idx = rows.indexOfFirst { it.id == afterId }
            if (idx < 0) 0 else idx + 1
        }
        val fresh = rows.drop(start).takeLast(MAX_EVENTS_PER_ROUND)
        if (fresh.isEmpty()) return null
        val round = rows.take(start + fresh.size)
            .count { it.kind == LoopEventKind.ROUND_SETTLED }
            .toLong()
            .coerceAtLeast(1L)
        var session = ""
        var prevWorldTier = 0
        var prevAbsent = 0
        val events = ArrayList<TemporalEvent>(fresh.size)
        for (row in fresh) {
            if (row.kind == LoopEventKind.ROUND_SETTLED) {
                session = row.fields["sessionId"].orEmpty().ifBlank { sessionOf(row.id) }
            }
            val worldTier = worldTierOf(row)
            val absent = intOf(row.fields["simAbsent"])
            val isWorld = row.kind == LoopEventKind.WORLD_STATE
            val tierChange = if (isWorld) (worldTier - prevWorldTier).coerceIn(-3, 3) else 0
            val rpe = if (isWorld) (absent - prevAbsent).coerceIn(-3, 3) else 0
            if (isWorld) {
                prevWorldTier = worldTier
                prevAbsent = absent
            }
            events += TemporalEvent(
                session = session,
                zone = row.kind.wire,
                timeMs = row.time.validTimeMs,
                worldEventTier = worldTier,
                tierChange = tierChange,
                toolOutcome = 0,
                rpe = rpe,
                latencyBucket = latencyBucketOf(row.time),
                anomaly = anomalyOf(row),
                surprise = surpriseOf(row),
            )
        }
        return ReservoirFeed(
            session = session.ifBlank { "session:-" },
            round = round,
            events = events,
            lastEventId = fresh.last().id,
            rawCount = rows.size,
        )
    }

    /** simCalled / simBeats 分桶到 0..3（真读数 0→0，1-2→1，3-5→2，≥6→3）。 */
    internal fun worldTierOf(row: LoopEvent): Int =
        maxOf(tierOf(intOf(row.fields["simCalled"])), tierOf(intOf(row.fields["simBeats"])))

    private fun tierOf(v: Int): Int = when {
        v <= 0 -> 0
        v <= 2 -> 1
        v <= 5 -> 2
        else -> 3
    }

    private fun anomalyOf(row: LoopEvent): Int =
        minOf(3, intOf(row.fields["simConflicts"]) + if (row.kind == LoopEventKind.CONFLICT) 1 else 0)

    private fun surpriseOf(row: LoopEvent): Int =
        minOf(3, intOf(row.fields["simPending"]) + if (row.kind == LoopEventKind.ESCALATION) 1 else 0)

    private fun latencyBucketOf(time: BItemp): Int {
        val delta = (time.transactionTimeMs - time.validTimeMs).coerceAtLeast(0L)
        return when {
            delta == 0L -> 0
            delta < 10L -> 1
            delta < 100L -> 2
            else -> 3
        }
    }

    private fun intOf(raw: String?): Int = raw?.toIntOrNull()?.coerceIn(0, 64) ?: 0

    private fun sessionOf(eventId: String): String =
        eventId.split(":").getOrNull(2).orEmpty().ifBlank { "session:-" }
}

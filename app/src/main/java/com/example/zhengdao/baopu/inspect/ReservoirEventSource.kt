// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十八批 · 1444 reservoir 的**真实事件流给源**（生产链 ②）。
// 第一千四百七十七批 · 窗口/游标/基准/命名返修：
//   · 窗口：按账本时间序（append-only 行序）每批消费**最旧** 64 条，游标逐批推进到窗口尾；
//     超 64 条积压由后续轮次接着跑完，不 takeLast 跳过旧事件；afterId 找不到 ⇒ 返回 null（不回落 0 重复处理）。
//   · 轮次：round＝账本行 0..窗口尾 的 ROUND_SETTLED 计数，与窗口尾 lastEventId 同一窗口边界。
//   · 会话语义：ROUND_SETTLED 起该 sessionId 的段；同批/跨批行都按所属段归属，前缀回扫可还原首批会话。
//   · 通道命名如实：simAbsentDelta＝相邻 WORLD_STATE 的 simAbsent 差（代理，**不是**真实 RPE）；
//     pendingEscalationProxy＝simPending＋ESCALATION 计数（代理，**不是**真实惊异）；
//     worldEventTier ← WORLD_STATE 的 simCalled/simBeats 分桶；tierChange ← 同会话相邻 WORLD_STATE 档差；
//     latencyBucket ← BItemp 的 transactionTimeMs−validTimeMs；anomaly ← simConflicts＋CONFLICT；
//     toolOutcome 恒 0（事件账无字段，不编造）。
//   · 跨批基准：从同一账本前缀按会话回扫上一拍 WORLD_STATE（有据、随账本持久）；
//     无上一拍 ⇒ hasWorldBaseline=false，档差/缺席差 absent，不把 0 当真实上一拍。
// 本件只读事件账，不造事件、不裁决、不写盘。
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

/** 某会话上一拍 WORLD_STATE 基准（档位、缺席数）。 */
internal data class WorldBaseline(val worldTier: Int, val absent: Int)

internal object ReservoirEventSource {

    /** 单轮最多 fed 入的事件条数（有界，避免旧账积累拖慢收工）。 */
    const val MAX_EVENTS_PER_ROUND = 64

    /** 与 ReservoirWiring.sessionKey(null) 同口径的未知会话键。 */
    const val UNKNOWN_SESSION = "session:-"

    /** 生产入口：直接读 776 事件账（每轮收工由 LoopService.settle 落账）。 */
    fun feed(wsRoot: File, afterId: String? = null): ReservoirFeed? =
        fromEvents(LoopLedger(wsRoot).events(), afterId = afterId)

    /**
     * 纯翻译：从既有 [LoopEvent] 列表取 afterId 之后最旧的一批（≤64 条）事件。
     * [afterId] 为 null ⇒ 从头取；给了但账本里没有 ⇒ 返回 null（不回落 0，避免重复处理）。
     */
    fun fromEvents(rows: List<LoopEvent>, afterId: String? = null): ReservoirFeed? {
        val start = startAfter(rows, afterId) ?: return null
        if (start >= rows.size) return null
        val end = minOf(start + MAX_EVENTS_PER_ROUND, rows.size)
        val fresh = rows.subList(start, end)
        val prefix = prefixState(rows, start)
        val baseline = prefix.baseline
        var session = prefix.session
        val events = ArrayList<TemporalEvent>(fresh.size)
        for (row in fresh) {
            if (row.kind == LoopEventKind.ROUND_SETTLED) session = sessionKeyOf(row)
            events += translate(row, session, baseline)
        }
        val round = rows.subList(0, end)
            .count { it.kind == LoopEventKind.ROUND_SETTLED }
            .toLong()
            .coerceAtLeast(1L)
        return ReservoirFeed(
            session = session.ifBlank { UNKNOWN_SESSION },
            round = round,
            events = events,
            lastEventId = fresh.last().id,
            rawCount = rows.size,
        )
    }

    private fun startAfter(rows: List<LoopEvent>, afterId: String?): Int? {
        if (afterId == null) return 0
        val idx = rows.indexOfFirst { it.id == afterId }
        return if (idx < 0) null else idx + 1
    }

    private class PrefixState {
        var session: String = UNKNOWN_SESSION
        val baseline = HashMap<String, WorldBaseline>()
    }

    /** 前缀回扫：还原窗口起点所属会话，并按会话记下窗口前最后一拍 WORLD_STATE 基准。 */
    private fun prefixState(rows: List<LoopEvent>, end: Int): PrefixState {
        val state = PrefixState()
        for (i in 0 until end) {
            val row = rows[i]
            if (row.kind == LoopEventKind.ROUND_SETTLED) {
                state.session = sessionKeyOf(row)
            } else if (row.kind == LoopEventKind.WORLD_STATE) {
                state.baseline[state.session] = WorldBaseline(worldTierOf(row), intOf(row.fields["simAbsent"]))
            }
        }
        return state
    }

    private fun translate(
        row: LoopEvent,
        session: String,
        baseline: MutableMap<String, WorldBaseline>,
    ): TemporalEvent {
        val worldTier = worldTierOf(row)
        val absent = intOf(row.fields["simAbsent"])
        val isWorld = row.kind == LoopEventKind.WORLD_STATE
        var tierChange = 0
        var absentDelta = 0
        var hasBaseline = true
        if (isWorld) {
            val prev = baseline[session]
            if (prev == null) {
                hasBaseline = false
            } else {
                tierChange = (worldTier - prev.worldTier).coerceIn(-3, 3)
                absentDelta = (absent - prev.absent).coerceIn(-3, 3)
            }
            baseline[session] = WorldBaseline(worldTier, absent)
        }
        return TemporalEvent(
            session = session,
            zone = row.kind.wire,
            timeMs = row.time.validTimeMs,
            worldEventTier = worldTier,
            tierChange = tierChange,
            toolOutcome = 0,
            simAbsentDelta = absentDelta,
            latencyBucket = latencyBucketOf(row.time),
            anomaly = anomalyOf(row),
            pendingEscalationProxy = pendingEscalationProxyOf(row),
            hasWorldBaseline = hasBaseline,
        )
    }

    /** simCalled / simBeats 分桶到 0..3（真读数 0→0，1-2→1，3-5→2，≥6→3）。 */
    internal fun worldTierOf(row: LoopEvent): Int =
        maxOf(bucketOf(intOf(row.fields["simCalled"])), bucketOf(intOf(row.fields["simBeats"])))

    /** ROUND_SETTLED 的 sessionId 字段优先；缺省时从 id（ev:round:<session>:<ms>）回退，"-"/空归一为未知键。 */
    private fun sessionKeyOf(row: LoopEvent): String {
        val raw = row.fields["sessionId"].orEmpty().trim()
        if (raw.isNotEmpty()) return raw
        val seg = row.id.split(":").getOrNull(2).orEmpty().trim()
        return if (seg.isEmpty() || seg == "-") UNKNOWN_SESSION else seg
    }

    /** 1486：分桶口径原为私有 `tierOf`，公开给 64 维真实事件编码复用同一分桶（不改行为）。 */
    internal fun bucketOf(v: Int): Int = when {
        v <= 0 -> 0
        v <= 2 -> 1
        v <= 5 -> 2
        else -> 3
    }

    private fun anomalyOf(row: LoopEvent): Int =
        minOf(3, intOf(row.fields["simConflicts"]) + if (row.kind == LoopEventKind.CONFLICT) 1 else 0)

    private fun pendingEscalationProxyOf(row: LoopEvent): Int =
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

    internal fun intOf(raw: String?): Int = raw?.toIntOrNull()?.coerceIn(0, 64) ?: 0
}

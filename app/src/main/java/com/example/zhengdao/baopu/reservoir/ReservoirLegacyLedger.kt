// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 历史影子账本（脑影.jsonl 同格式）→ replay 事件流。
//
// 只做无损字段解析与最小工程映射，不从账本里发明不存在的事实：
//   脑影行字段：round / zone / proxyTier / snnTier / agree / spikeRate / seed。
//   映射：世界模型事件=snnTier；档位变化=proxyTier 同 zone 相邻差；工具成败=agree；
//        simAbsentDelta=spikeRate 相邻差量化（代理，不是真实 RPE）；异常=|snnTier−proxyTier|；
//        pendingEscalationProxy=!agree（代理，不是真实惊异）；延迟=账本无此字段 ⇒ 恒 0（不编造）；
//        上下文=zone；session=每 100 轮一段。
// 标签取自「同一 zone 下一轮」：下一升级代理/异常/建议门控/排序偏好（全部是离线标签）。
package com.example.zhengdao.baopu.reservoir

internal data class LegacyShadowRow(
    val round: Long,
    val zone: String,
    val proxyTier: Int,
    val snnTier: Int,
    val agree: Boolean,
    val spikeRate: Double,
    val seed: Long,
) {
    fun line(): String =
        "{\"round\":$round,\"zone\":\"$zone\",\"proxyTier\":$proxyTier,\"snnTier\":$snnTier," +
            "\"agree\":$agree,\"spikeRate\":$spikeRate,\"seed\":$seed}"
}

internal object ReservoirLegacyLedger {

    const val SESSION_ROUNDS = 100L

    private val roundRe = Regex("\"round\"\\s*:\\s*(\\d+)")
    private val zoneRe = Regex("\"zone\"\\s*:\\s*\"([^\"]*)\"")
    private val proxyRe = Regex("\"proxyTier\"\\s*:\\s*(-?\\d+)")
    private val snnRe = Regex("\"snnTier\"\\s*:\\s*(-?\\d+)")
    private val agreeRe = Regex("\"agree\"\\s*:\\s*(true|false)")
    private val rateRe = Regex("\"spikeRate\"\\s*:\\s*(-?[0-9.]+)")
    private val seedRe = Regex("\"seed\"\\s*:\\s*(\\d+)")

    /** 解析一行脑影账；缺关键字段 ⇒ null（不猜）。 */
    fun parseLine(line: String): LegacyShadowRow? {
        val round = roundRe.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        val zone = zoneRe.find(line)?.groupValues?.get(1) ?: return null
        val proxy = proxyRe.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val snn = snnRe.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val agree = agreeRe.find(line)?.groupValues?.get(1)?.toBooleanStrictOrNull() ?: return null
        val rate = rateRe.find(line)?.groupValues?.get(1)?.toDoubleOrNull() ?: return null
        val seed = seedRe.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        return LegacyShadowRow(round, zone, proxy, snn, agree, rate, seed)
    }

    fun parse(lines: List<String>): List<LegacyShadowRow> = lines.mapNotNull { parseLine(it) }

    /**
     * 账本行 → replay 行（时间=round×5ms；每 100 轮一个 session）。
     * 每个 zone 最后一次出现没有「下一状态」可作标签，丢弃（不拿现在冒充未来）。
     */
    fun toReplayRows(rows: List<LegacyShadowRow>, sessionRounds: Long = SESSION_ROUNDS): List<ReservoirReplayRow> {
        val nextByIndex = HashMap<Int, LegacyShadowRow>()
        val byZone = rows.withIndex().groupBy { it.value.zone }
        for (entries in byZone.values) {
            for (k in 0 until entries.size - 1) nextByIndex[entries[k].index] = entries[k + 1].value
        }
        val prevTier = HashMap<String, Int>()
        val prevRate = HashMap<String, Double>()
        val out = ArrayList<ReservoirReplayRow>(rows.size)
        for ((index, row) in rows.withIndex()) {
            val next = nextByIndex[index]
            val oldTier = prevTier.getOrDefault(row.zone, row.proxyTier)
            val oldRate = prevRate.getOrDefault(row.zone, row.spikeRate)
            prevTier[row.zone] = row.proxyTier
            prevRate[row.zone] = row.spikeRate
            if (next == null) continue
            val session = String.format(java.util.Locale.ROOT, "legacy-S%02d", (row.round - 1) / sessionRounds)
            val diff = kotlin.math.abs(row.snnTier - row.proxyTier).coerceIn(0, 3)
            val event = TemporalEvent(
                session = session,
                zone = row.zone,
                timeMs = row.round * 5L,
                worldEventTier = row.snnTier.coerceIn(0, 3),
                tierChange = (row.proxyTier - oldTier).coerceIn(-3, 3),
                toolOutcome = if (row.agree) 1 else 2,
                simAbsentDelta = ReservoirEvaluator.bucketDelta(row.spikeRate - oldRate),
                latencyBucket = 0,
                anomaly = diff,
                pendingEscalationProxy = if (row.agree) 0 else minOf(3, 1 + diff),
            )
            val nextDiff = kotlin.math.abs(next.snnTier - next.proxyTier)
            out.add(
                ReservoirReplayRow(
                    session = session,
                    timeMs = event.timeMs,
                    event = event,
                    nextSurprise = if (next.agree) 0 else 1,
                    anomaly = if (nextDiff >= 2) 1 else 0,
                    gate = next.snnTier.coerceIn(0, 3),
                    rank = if (next.snnTier >= next.proxyTier) 1 else 0,
                    proxyTier = row.proxyTier.coerceIn(0, 3),
                    stimulusTier = row.proxyTier.coerceIn(0, 3),
                ),
            )
        }
        return out
    }
}
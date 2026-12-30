// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 确定性合成历史事件账本（测试夹具；12 session × 48 轮）。
// 8 通道全用；标签由事件流的时序模式决定，供 1024 vs 64 同一批账本对照 replay。
package com.example.zhengdao.baopu.reservoir

internal object ReservoirReplayFixture {

    private val zones = listOf("glans", "shaft", "scrotum", "mons", "corona", "frenulum")

    const val SESSIONS = 12
    const val ROWS_PER_SESSION = 48

    fun syntheticRows(): List<ReservoirReplayRow> {
        val out = ArrayList<ReservoirReplayRow>(SESSIONS * ROWS_PER_SESSION)
        for (s in 0 until SESSIONS) {
            for (t in 0 until ROWS_PER_SESSION) {
                val session = String.format(java.util.Locale.ROOT, "syn-S%02d", s)
                val event = eventOf(s, t, session)
                val phase = t % 8
                val latency = event.latencyBucket
                val surpriseNext = if ((latency >= 2 && event.simAbsentDelta < 0) || event.pendingEscalationProxy >= 2) 1 else 0
                val anomalyLabel = if (event.toolOutcome == 2 || event.anomaly >= 2) 1 else 0
                val gate = (latency + (if (event.simAbsentDelta > 0) 1 else 0)).coerceIn(0, 3)
                val rank = if (event.simAbsentDelta > 0 || event.toolOutcome == 1) 1 else 0
                val proxy = (event.worldEventTier + event.tierChange).coerceIn(0, 3)
                val stimulus = if (phase % 2 == 0) proxy else (proxy + 1).coerceIn(0, 3)
                out.add(
                    ReservoirReplayRow(
                        session = session,
                        timeMs = event.timeMs,
                        event = event,
                        nextSurprise = surpriseNext,
                        anomaly = anomalyLabel,
                        gate = gate,
                        rank = rank,
                        proxyTier = proxy,
                        stimulusTier = stimulus,
                    ),
                )
            }
        }
        return out
    }

    private fun eventOf(s: Int, t: Int, session: String): TemporalEvent {
        val zone = zones[(t / 8 + s) % zones.size]
        val phase = t % 8
        val world = when {
            phase >= 5 -> 3
            phase >= 2 -> 1
            else -> 0
        }
        val tierChange = if (phase == 3) ((s + t) % 3) - 1 else 0
        val tool = when {
            phase == 6 && (s + t) % 2 == 0 -> 2
            phase % 4 == 0 -> 1
            else -> 0
        }
        val rpe = if (phase >= 4) ((t + s) % 5) - 2 else 0
        val latency = if (phase >= 5) (t + s) % 4 else 0
        val anomaly = if ((t + s) % 11 == 0) 2 else if (phase == 7) 1 else 0
        val surprise = if (phase == 6) 2 else if ((t + 2 * s) % 9 == 0) 1 else 0
        return TemporalEvent(
            session = session,
            zone = zone,
            timeMs = s * 100_000L + t * 5L,
            worldEventTier = world,
            tierChange = tierChange,
            toolOutcome = tool,
            simAbsentDelta = rpe,
            latencyBucket = latency,
            anomaly = anomaly,
            pendingEscalationProxy = surprise,
        )
    }
}
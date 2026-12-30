// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十八批 · 1444 reservoir 生产装配判据（R1–R4 ＋ 12-17 接入）：
//   · R1 生产初始化 install 一次（BaopuRuntime.kt）＋ 收工喂入点（TriggerWiring.kt）file:行
//   · R2 真实事件账（776 LoopLedger 真文件）→ 非 absent 读数且门面可读
//   · R3 carry 跨轮保留＋会话边界重置
//   · R4 默认关零取数、可回滚、不动 1024 与冻结权重
package com.example.zhengdao.baopu.inspect

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.LoopEvent
import com.example.zhengdao.baopu.loop.LoopEventKind
import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.loop.SchemaTerm
import com.example.zhengdao.baopu.reservoir.ReservoirParams
import com.example.zhengdao.baopu.reservoir.ReservoirPretrained
import com.example.zhengdao.baopu.reservoir.ReservoirShadow
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReservoirProdWiringTest {

    @JvmField
    @Rule
    val tmp = TemporaryFolder()

    private fun stripComments(src: String): String =
        src.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("//[^\\n]*"), "")

    /** 造真实 776 事件账行（经 LoopLedger.appendEvent 落 JSONL，再由 feed 读回）。 */
    private fun appendRound(wsRoot: File, session: Long, atMs: Long, extra: Map<String, String> = emptyMap()) {
        val ledger = LoopLedger(wsRoot)
        val time = BItemp(atMs, atMs)
        val fields = LinkedHashMap<String, String>()
        fields["sessionId"] = session.toString()
        assertTrue(
            "ROUND_SETTLED 须落账",
            ledger.appendEvent(
                LoopEvent(
                    id = "ev:round:$session:$atMs",
                    kind = LoopEventKind.ROUND_SETTLED,
                    subject = "session",
                    summary = "收工落账（session=$session）",
                    time = time,
                    fields = fields,
                ),
            ),
        )
        val wf = LinkedHashMap<String, String>()
        wf["simCalled"] = "8"
        wf["simBeats"] = "3"
        wf["simConflicts"] = "1"
        wf["simAbsent"] = "2"
        wf["simPending"] = "1"
        wf.putAll(extra)
        assertTrue(
            "WORLD_STATE 须落账",
            ledger.appendEvent(
                LoopEvent(
                    id = "ev:world:$atMs",
                    kind = LoopEventKind.WORLD_STATE,
                    term = SchemaTerm.STATE,
                    subject = "world-state",
                    summary = "世界状态只读：最近推演=SIM-DONE",
                    time = time,
                    fields = wf,
                ),
            ),
        )
    }

    private fun wiringFor(wsRoot: File, enabled: () -> Boolean, calls: (() -> Unit)? = null): () -> Unit = {
        ReservoirWiring.install(
            enabled = enabled,
            events = { after ->
                calls?.invoke()
                ReservoirEventSource.feed(wsRoot, afterId = after)
            },
        )
    }

    @Test
    fun R1_生产装配点唯一_带file行() {
        val runtime = "app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt"
        val trigger = "app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt"
        val rLines = SrcRoots.find(runtime).readLines()
        val tLines = SrcRoots.find(trigger).readLines()
        val rCode = stripComments(rLines.joinToString("\n"))
        val tCode = stripComments(tLines.joinToString("\n"))
        val installCount = Regex("""ReservoirWiring\.install\s*\(""").findAll(rCode).count()
        val settleCount = Regex("""ReservoirWiring\.onRunSettled\s*\(""").findAll(tCode).count()
        assertEquals("生产初始化路径 install 必须恰好一处", 1, installCount)
        assertEquals("收工喂入点必须恰好一处", 1, settleCount)
        assertTrue("必须默认关（getBoolean(..., false)）", Regex("""getBoolean\([^)]*,\s*false\s*\)""").containsMatchIn(rCode))
        assertTrue("收工守卫须带 safe 壳", tCode.contains("safe(\"时序 reservoir\")"))
        val rLine = rLines.indexOfFirst { "ReservoirWiring.install(" in it } + 1
        val tLine = tLines.indexOfFirst { "ReservoirWiring.onRunSettled(" in it } + 1
        assertTrue("BaopuRuntime 装配行须存在", rLine > 0)
        assertTrue("TriggerWiring 喂入行须存在", tLine > 0)
        println("[1448-wiring] BaopuRuntime.kt:$rLine install() → TriggerWiring.kt:$tLine onRunSettled()")
        // 读回路径：WorldModel → SimStep → ReservoirShadow 只读行
        val sim = "app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"
        val wm = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"
        val simLine = SrcRoots.find(sim).readLines()
            .indexOfFirst { it.trim() == "fun snnReservoir(): String = ReservoirShadow.snapshotLine()" } + 1
        val wmLine = SrcRoots.find(wm).readLines()
            .indexOfFirst { it.trim() == "fun snnReservoir(): String = SimStep.snnReservoir()" } + 1
        assertTrue("SimStep 只读出口须在", simLine > 0)
        assertTrue("WorldModel 门面须在", wmLine > 0)
        println("[1448-facade] WorldModel.kt:$wmLine → SimStep.kt:$simLine → ReservoirShadow.snapshotLine()")
    }

    @Test
    fun R2_真实事件账生产喂入_非absent读数且门面可读() {
        val wsRoot = tmp.newFolder("ws-r2")
        appendRound(wsRoot, 101L, 1_770_000_000_000L)
        val on = wiringFor(wsRoot, { true })
        on()
        ReservoirShadow.resetForTest()
        try {
            val report = ReservoirWiring.onRunSettled(101L)
            assertNotNull("真实事件账须产出非 absent 读数", report)
            val line = WorldModel.snnReservoir()
            println("[1448-read] $line")
            assertFalse("门面不得再是 absent", line == ReservoirShadow.ABSENT_LINE)
            assertEquals(line, SimStep.snnReservoir())
            assertTrue(
                "四出口须齐：$line",
                line.contains("[SNN时序] 轮=1") && line.contains("排序=") &&
                    line.contains("下一升级代理=") && line.contains("异常=") && line.contains("门控建议="),
            )
            assertEquals(report!!.line, line)
            assertEquals(2, report.activeEvents + report.quietEvents)
            assertEquals(1L, ReservoirShadow.activeRounds())
            // 无新事件：回 absent 且 carry 不变
            val carry = ReservoirShadow.currentCarry()
            assertNotNull(carry)
            assertNull(ReservoirWiring.onRunSettled(101L))
            assertEquals(ReservoirShadow.ABSENT_LINE, WorldModel.snnReservoir())
            assertTrue(carry!!.sameState(ReservoirShadow.currentCarry()))
        } finally {
            ReservoirWiring.resetForTest()
        }
    }

    @Test
    fun R3_carry跨轮保留_会话边界重置() {
        val wsRoot = tmp.newFolder("ws-r3")
        appendRound(wsRoot, 101L, 1_770_000_000_000L)
        wiringFor(wsRoot, { true })()
        ReservoirShadow.resetForTest()
        try {
            val r1 = ReservoirWiring.onRunSettled(101L)
            assertNotNull(r1)
            val c1 = ReservoirShadow.carryOf("101")
            assertNotNull(c1)
            assertEquals(4L, c1!!.totalSteps)

            appendRound(wsRoot, 101L, 1_770_000_060_000L)
            val r2 = ReservoirWiring.onRunSettled(101L)
            assertNotNull(r2)
            assertEquals("同会话跨轮 carry 累加", 8L, ReservoirShadow.carryOf("101")!!.totalSteps)

            appendRound(wsRoot, 202L, 1_770_000_120_000L)
            val r3 = ReservoirWiring.onRunSettled(202L)
            assertNotNull(r3)
            val c2 = ReservoirShadow.carryOf("202")
            assertNotNull(c2)
            assertEquals("新会话从空 carry 起跑", 4L, c2!!.totalSteps)
            assertEquals("S1 carry 未被 S2 改动", 8L, ReservoirShadow.carryOf("101")!!.totalSteps)
            assertFalse("新会话 carry 独立于旧会话", c2.sameState(ReservoirShadow.carryOf("101")))
            assertEquals(1L, ReservoirShadow.boundarySwitches())

            // 切回 101：1477 起切换会话不得清目标会话 carry，旧 101 的 carry 续用（8+4＝12）
            appendRound(wsRoot, 101L, 1_770_000_180_000L)
            assertNotNull(ReservoirWiring.onRunSettled(101L))
            assertEquals("切回保留旧 carry", 12L, ReservoirShadow.carryOf("101")!!.totalSteps)
            assertEquals(2L, ReservoirShadow.boundarySwitches())
            // 只有明确结束/删除（resetSession）才清；只清目标会话，202 不受影响
            ReservoirWiring.resetSession(101L)
            assertNull("显式 reset 才清 101", ReservoirShadow.carryOf("101"))
            assertEquals("清 101 不碰 202", 4L, ReservoirShadow.carryOf("202")!!.totalSteps)
        } finally {
            ReservoirWiring.resetForTest()
        }
    }

    @Test
    fun R4_默认关零取数_可回滚_不扩规模不改冻结权重() {
        val wsRoot = tmp.newFolder("ws-r4")
        appendRound(wsRoot, 101L, 1_770_000_000_000L)
        var on = false
        var calls = 0
        wiringFor(wsRoot, { on }) { calls++ }()
        try {
            assertNull("默认关：收工不喂入", ReservoirWiring.onRunSettled(101L))
            assertEquals(0, calls)
            assertEquals(ReservoirShadow.ABSENT_LINE, WorldModel.snnReservoir())
            assertFalse("默认关不建 1024 网", ReservoirShadow.isInstalled())

            on = true
            assertNotNull("开开关后收工真跑", ReservoirWiring.onRunSettled(101L))
            assertEquals(1, calls)
            assertEquals(1L, ReservoirWiring.installCount())
            assertEquals(ReservoirParams.N_DEFAULT, 1024)
            val w = ReservoirShadow.activeWeights()
            assertTrue("冻结读出权重一字不动",
                w.rank.contentEquals(ReservoirPretrained.weights.rank) &&
                    w.nextSurprise.contentEquals(ReservoirPretrained.weights.nextSurprise) &&
                    w.anomaly.contentEquals(ReservoirPretrained.weights.anomaly) &&
                    w.gate.contentEquals(ReservoirPretrained.weights.gate))

            on = false
            assertNull("关回开关即回滚", ReservoirWiring.onRunSettled(101L))
            assertEquals(1, calls)
            assertFalse(ReservoirShadow.isInstalled())
            assertEquals(ReservoirShadow.ABSENT_LINE, WorldModel.snnReservoir())
            assertNull(ReservoirShadow.currentCarry())
        } finally {
            ReservoirWiring.resetForTest()
        }
    }

    @Test
    fun R2_真实事件字段逐通道翻译_工具结果不编造() {
        val rows = listOf(
            LoopEvent(
                id = "ev:round:7:1000",
                kind = LoopEventKind.ROUND_SETTLED,
                subject = "session",
                summary = "收工落账（session=7）",
                time = BItemp(1000L, 1002L),
                fields = mapOf("sessionId" to "7"),
            ),
            LoopEvent(
                id = "ev:world:2000",
                kind = LoopEventKind.WORLD_STATE,
                term = SchemaTerm.STATE,
                subject = "world-state",
                summary = "世界状态只读",
                time = BItemp(2000L, 2050L),
                fields = mapOf(
                    "simCalled" to "8", "simBeats" to "3", "simConflicts" to "2",
                    "simAbsent" to "2", "simPending" to "1",
                ),
            ),
            LoopEvent(
                id = "ev:conflict:3000",
                kind = LoopEventKind.CONFLICT,
                subject = "conflict",
                summary = "冲突",
                time = BItemp(3000L, 3000L),
            ),
            LoopEvent(
                id = "ev:esc:4000",
                kind = LoopEventKind.ESCALATION,
                subject = "escalation",
                summary = "上浮",
                time = BItemp(4000L, 4000L),
            ),
        )
        val feed = ReservoirEventSource.fromEvents(rows)
        assertNotNull(feed)
        assertEquals("session", "7", feed!!.session)
        assertEquals(1L, feed.round)
        assertEquals("ev:esc:4000", feed.lastEventId)
        assertEquals(4, feed.events.size)
        val world = feed.events[1]
        assertEquals(3, world.worldEventTier) // simCalled=8 → tier 3
        assertEquals(2, world.anomaly)        // simConflicts=2
        assertEquals(1, world.pendingEscalationProxy)  // simPending=1（代理，不是真实惊异）
        assertEquals(2, world.latencyBucket)  // tx-valid=50ms → bucket 2
        assertEquals(0, world.tierChange)     // 1477：首拍无上一拍基准，不以 0 当真实基准
        assertEquals(0, world.simAbsentDelta) // 同理：跨批首事件无基准 ⇒ 缺席差 absent
        assertFalse("首拍无世界基准须明确标 absent", world.hasWorldBaseline)
        assertEquals(0, world.toolOutcome)    // 事件账没有工具成败字段，不编造
        assertEquals("world_state", world.zone)
        assertEquals(1000L, feed.events[0].timeMs)
        assertEquals(1, feed.events[2].anomaly)   // CONFLICT +1
        assertEquals(1, feed.events[3].pendingEscalationProxy)  // ESCALATION +1
    }
}

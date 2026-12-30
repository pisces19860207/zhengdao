// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百七十七批 · 1448 返修（R1/R2/R3/R4/R9/R10）行为与源码判据：
//   R1 最旧 64 条窗口/游标逐批推进/轮次与窗口尾一致/>64 积压分轮跑完不丢不重；
//   R2/R3 调用方 sessionId 真过滤、多会话不串、切回 carry 保留、只有显式 reset 才清；
//   R4 通道命名如实（simAbsentDelta/pendingEscalationProxy），运行输出不冒名 RPE/惊异；
//   R9 跨批首事件基准按会话从账本接上、缺基准明确 hasWorldBaseline=false；
//   R10 跨会话混批事件归属与各自基准正确。
package com.example.zhengdao.baopu.inspect

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.LoopEvent
import com.example.zhengdao.baopu.loop.LoopEventKind
import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.loop.SchemaTerm
import com.example.zhengdao.baopu.reservoir.ReservoirShadow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReservoirWindowSessionTest {

    @JvmField
    @Rule
    val tmp = TemporaryFolder()

    private fun roundEvent(session: String, atMs: Long): LoopEvent = LoopEvent(
        id = "ev:round:$session:$atMs",
        kind = LoopEventKind.ROUND_SETTLED,
        subject = "session",
        summary = "收工落账（session=$session）",
        time = BItemp(atMs, atMs),
        fields = mapOf("sessionId" to session),
    )

    private fun worldEvent(
        atMs: Long,
        called: Int = 8,
        beats: Int = 3,
        conflicts: Int = 1,
        absent: Int = 2,
        pending: Int = 1,
    ): LoopEvent = LoopEvent(
        id = "ev:world:$atMs",
        kind = LoopEventKind.WORLD_STATE,
        term = SchemaTerm.STATE,
        subject = "world-state",
        summary = "世界状态只读",
        time = BItemp(atMs, atMs),
        fields = mapOf(
            "simCalled" to called.toString(),
            "simBeats" to beats.toString(),
            "simConflicts" to conflicts.toString(),
            "simAbsent" to absent.toString(),
            "simPending" to pending.toString(),
        ),
    )

    private fun append(ws: File, event: LoopEvent) {
        assertTrue("事件须落账：${event.id}", LoopLedger(ws).appendEvent(event))
    }

    private fun appendRound(ws: File, session: Long, atMs: Long) {
        append(ws, roundEvent(session.toString(), atMs))
        append(ws, worldEvent(atMs))
    }

    private fun install(enabled: () -> Boolean, ws: File, stateDir: File? = null) {
        val sd: (() -> File?)? = if (stateDir == null) null else ({ stateDir })
        ReservoirWiring.install(
            enabled = enabled,
            events = { after -> ReservoirEventSource.feed(ws, afterId = after) },
            stateDir = sd,
        )
    }

    @Test
    fun R1_最旧64条窗口与游标逐批推进_轮次和窗口尾一致() {
        val rows = ArrayList<LoopEvent>()
        for (r in 0 until 65) {
            rows += roundEvent("S", 1_000L + r)
            rows += worldEvent(1_000L + r)
        }
        assertEquals(130, rows.size)

        val w1 = ReservoirEventSource.fromEvents(rows)
        assertNotNull(w1)
        assertEquals("首窗只消费最旧 64 条", 64, w1!!.events.size)
        assertEquals("游标停在窗口尾", rows[63].id, w1.lastEventId)
        assertEquals("轮次＝窗口尾前的 ROUND_SETTLED 数（32）", 32L, w1.round)
        assertEquals(rows.first().time.validTimeMs, w1.events.first().timeMs)
        assertEquals(rows[63].time.validTimeMs, w1.events.last().timeMs)

        val w2 = ReservoirEventSource.fromEvents(rows, w1.lastEventId)
        assertNotNull(w2)
        assertEquals(64, w2!!.events.size)
        assertEquals(rows[127].id, w2.lastEventId)
        assertEquals(64L, w2.round)
        assertEquals(rows[64].time.validTimeMs, w2.events.first().timeMs)
        assertEquals(rows[127].time.validTimeMs, w2.events.last().timeMs)

        val w3 = ReservoirEventSource.fromEvents(rows, w2.lastEventId)
        assertNotNull(w3)
        assertEquals(2, w3!!.events.size)
        assertEquals(rows[129].id, w3.lastEventId)
        assertEquals(65L, w3.round)
        assertNull("账本消费完不得再出新窗", ReservoirEventSource.fromEvents(rows, w3.lastEventId))

        val times = (w1.events + w2.events + w3.events).map { it.timeMs }
        assertEquals("三批首尾拼接逐条等于账本原序（不丢不重）", rows.map { it.time.validTimeMs }, times)
        assertNull("afterId 不存在不得回落 0 重放", ReservoirEventSource.fromEvents(rows, "ev:missing"))
    }

    @Test
    fun R1_超过64条积压分轮跑完_不静默丢事件() {
        val ws = tmp.newFolder("ws-backlog")
        val rounds = 40
        for (r in 0 until rounds) appendRound(ws, 101L, 1_000L + r * 1_000L)
        ReservoirWiring.resetForTest()
        ReservoirShadow.resetForTest()
        install({ true }, ws)
        try {
            val r1 = ReservoirWiring.onRunSettled(101L, 10_000L)
            assertNotNull("首窗 64 行＝32 轮须有读数", r1)
            assertEquals(32, r1!!.activeEvents)
            assertEquals(32, r1.quietEvents)
            assertEquals("首窗 32 活跃事件×4 步", 128L, ReservoirShadow.carryOf("101")!!.totalSteps)

            val r2 = ReservoirWiring.onRunSettled(101L, 20_000L)
            assertNotNull("次窗剩余 16 行＝8 轮须有读数", r2)
            assertEquals(8, r2!!.activeEvents)
            assertEquals(8, r2.quietEvents)
            assertEquals("次窗接上 128+32=160 步", 160L, ReservoirShadow.carryOf("101")!!.totalSteps)

            assertNull("无新事件收尾 absent", ReservoirWiring.onRunSettled(101L, 30_000L))
            assertEquals(160L, ReservoirShadow.carryOf("101")!!.totalSteps)
        } finally {
            ReservoirWiring.resetForTest()
        }
    }

    @Test
    fun R2R3_按调用方sessionId过滤_切回carry保留_只有显式reset才清() {
        val ws = tmp.newFolder("ws-sessions")
        appendRound(ws, 101L, 1_000L)
        appendRound(ws, 202L, 2_000L)
        ReservoirWiring.resetForTest()
        ReservoirShadow.resetForTest()
        install({ true }, ws)
        try {
            val a1 = ReservoirWiring.onRunSettled(101L, 10_000L)
            assertNotNull(a1)
            assertEquals("101 只吃自己的 1 轮", 4L, ReservoirShadow.carryOf("101")!!.totalSteps)
            assertNull("未调 202 不得生成/串用 202 carry", ReservoirShadow.carryOf("202"))

            val b1 = ReservoirWiring.onRunSettled(202L, 10_000L)
            assertNotNull(b1)
            assertEquals(4L, ReservoirShadow.carryOf("202")!!.totalSteps)
            assertEquals("202 不碰 101", 4L, ReservoirShadow.carryOf("101")!!.totalSteps)

            appendRound(ws, 101L, 3_000L)
            assertNotNull(ReservoirWiring.onRunSettled(101L, 20_000L))
            assertEquals(8L, ReservoirShadow.carryOf("101")!!.totalSteps)

            appendRound(ws, 202L, 4_000L)
            assertNotNull(ReservoirWiring.onRunSettled(202L, 20_000L))
            assertEquals(8L, ReservoirShadow.carryOf("202")!!.totalSteps)
            assertEquals(8L, ReservoirShadow.carryOf("101")!!.totalSteps)

            appendRound(ws, 101L, 5_000L)
            assertNotNull(ReservoirWiring.onRunSettled(101L, 30_000L))
            assertEquals("切回 101 保留旧 carry（8+4）", 12L, ReservoirShadow.carryOf("101")!!.totalSteps)
            assertEquals(8L, ReservoirShadow.carryOf("202")!!.totalSteps)

            // 账本批量里只有 202 新事件时调 101：必须过滤掉，不得改 202
            appendRound(ws, 202L, 6_000L)
            assertNull("101 调用不得吃 202 的事件", ReservoirWiring.onRunSettled(101L, 40_000L))
            assertEquals("202 carry 不被 101 调用改动", 8L, ReservoirShadow.carryOf("202")!!.totalSteps)
            assertEquals(12L, ReservoirShadow.carryOf("101")!!.totalSteps)
            assertNotNull("202 自己调用仍能吃到自己的新事件", ReservoirWiring.onRunSettled(202L, 40_000L))
            assertEquals(12L, ReservoirShadow.carryOf("202")!!.totalSteps)

            ReservoirWiring.resetSession(101L)
            assertNull("显式 reset 才清 101", ReservoirShadow.carryOf("101"))
            assertEquals("清 101 不碰 202", 12L, ReservoirShadow.carryOf("202")!!.totalSteps)
        } finally {
            ReservoirWiring.resetForTest()
        }
    }

    @Test
    fun R4_通道语义如实_不再冒名RPE与惊异() {
        val evSrc = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/reservoir/TemporalEvent.kt").readText()
        assertTrue("须有 simAbsentDelta 字段", evSrc.contains("val simAbsentDelta: Int = 0"))
        assertTrue("须有 pendingEscalationProxy 字段", evSrc.contains("val pendingEscalationProxy: Int = 0"))
        assertFalse("旧 rpe 字段名须移除", Regex("""val\s+rpe\b""").containsMatchIn(evSrc))
        assertFalse("旧 surprise 字段名须移除", Regex("""val\s+surprise\b""").containsMatchIn(evSrc))

        val src = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/inspect/ReservoirEventSource.kt").readText()
        assertTrue(src.contains("simAbsentDelta = absentDelta"))
        assertTrue(src.contains("pendingEscalationProxy = pendingEscalationProxyOf(row)"))
        assertFalse("不得再称真实预测误差信号", src.contains("真实预测误差信号"))

        val rows = listOf(roundEvent("7", 100L), worldEvent(100L, pending = 1))
        val feed = ReservoirEventSource.fromEvents(rows)
        assertNotNull(feed)
        val world = feed!!.events[1]
        assertEquals(1, world.pendingEscalationProxy)
        assertEquals(0, world.simAbsentDelta)

        ReservoirShadow.resetForTest()
        ReservoirShadow.install()
        try {
            val report = ReservoirShadow.onRoundEnd(1, listOf(world))
            assertNotNull(report)
            val line = ReservoirShadow.snapshotLine()
            assertTrue("运行输出须如实标升级代理：$line", line.contains("下一升级代理="))
            assertFalse("运行输出不得再冒名惊异：$line", line.contains("下一惊异"))
        } finally {
            ReservoirShadow.resetForTest()
        }
    }

    @Test
    fun R9_跨批首事件基准按会话从账本接上_缺基准明确absent() {
        val rows = listOf(
            roundEvent("A", 100L),
            worldEvent(100L, called = 8, beats = 3, absent = 2), // tier3 absent2
            roundEvent("A", 200L),
            worldEvent(200L, called = 4, beats = 2, absent = 1), // tier2 absent1 → -1,-1
            roundEvent("A", 300L),
            worldEvent(300L, called = 8, beats = 3, absent = 3), // tier3 absent3 → +1,+2
        )
        val all = ReservoirEventSource.fromEvents(rows)
        assertNotNull(all)
        val worlds = all!!.events.filter { it.zone == "world_state" }
        assertEquals(3, worlds.size)
        assertFalse("首拍无上一拍基准须明确 absent", worlds[0].hasWorldBaseline)
        assertEquals("缺基准不得拿 0 当基准算档差", 0, worlds[0].tierChange)
        assertEquals(0, worlds[0].simAbsentDelta)
        assertTrue("同批第二拍有基准", worlds[1].hasWorldBaseline)
        assertEquals(-1, worlds[1].tierChange)
        assertEquals(-1, worlds[1].simAbsentDelta)
        assertEquals(1, worlds[2].tierChange)
        assertEquals(2, worlds[2].simAbsentDelta)

        // 跨批：游标停在第 1 拍 WORLD_STATE 后，下一批首拍必须接上账本里该会话上一拍基准
        val batch2 = ReservoirEventSource.fromEvents(rows, afterId = rows[1].id)
        assertNotNull(batch2)
        val w2 = batch2!!.events.filter { it.zone == "world_state" }
        assertEquals(2, w2.size)
        assertTrue("跨批首事件基准有据", w2[0].hasWorldBaseline)
        assertEquals(-1, w2[0].tierChange)
        assertEquals(-1, w2[0].simAbsentDelta)

        val rowsB = listOf(roundEvent("B", 500L), worldEvent(500L, called = 1, beats = 1, absent = 4))
        val fb = ReservoirEventSource.fromEvents(rowsB)
        val wb = fb!!.events.first { it.zone == "world_state" }
        assertFalse("新会话无基准须 absent", wb.hasWorldBaseline)
    }

    @Test
    fun R10_跨会话混批归属与各自基准正确() {
        val rows = listOf(
            roundEvent("A", 100L),
            worldEvent(100L, called = 8, beats = 3, absent = 1), // A tier3 absent1
            roundEvent("B", 200L),
            worldEvent(200L, called = 1, beats = 1, absent = 2), // B tier1 absent2
            roundEvent("A", 300L),
            worldEvent(300L, called = 4, beats = 2, absent = 1), // A tier2 absent1 → -1,0
            roundEvent("B", 400L),
            worldEvent(400L, called = 0, beats = 0, absent = 3), // B tier0 absent3 → -1,+1
        )
        val all = ReservoirEventSource.fromEvents(rows)
        assertNotNull(all)
        assertEquals(8, all!!.events.size)
        assertEquals(listOf("A", "A", "B", "B", "A", "A", "B", "B"), all.events.map { it.session })
        assertTrue(all.events[5].hasWorldBaseline)
        assertEquals(-1, all.events[5].tierChange)
        assertEquals(0, all.events[5].simAbsentDelta)
        assertTrue(all.events[7].hasWorldBaseline)
        assertEquals(-1, all.events[7].tierChange)
        assertEquals(1, all.events[7].simAbsentDelta)

        // 跨批混批：只取后半，A/B 各自接自己的上一拍（不拿别的会话基准）
        val later = ReservoirEventSource.fromEvents(rows, afterId = rows[3].id)
        assertNotNull(later)
        assertEquals(listOf("A", "A", "B", "B"), later!!.events.map { it.session })
        val a2 = later.events[1]
        val b2 = later.events[3]
        assertTrue(a2.hasWorldBaseline)
        assertEquals(-1, a2.tierChange)
        assertEquals(0, a2.simAbsentDelta)
        assertTrue(b2.hasWorldBaseline)
        assertEquals(-1, b2.tierChange)
        assertEquals(1, b2.simAbsentDelta)
    }
}

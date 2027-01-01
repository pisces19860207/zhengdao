// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百八十六批 · 真实事件编码器行为判据（R2/R3/R4）：
//   · 逐条真实点 ⇒ 条数/顺序/强度/落点全部来自点列，不是刺激档表换名（负例：档3表 4 条 240 步）；
//   · 缺源/坏窗口/越界/乱序/越档/超容量 ⇒ ABSENT（不夹取不截断不编造）；
//   · 合法空事件 ⇒ EMPTY（空表安全返回，安静轮零步进），与 ABSENT 明确区分；
//   · 同输入重放逐位一致；经 ShadowFeed.realEvents 与直喂 ShadowNet.runEvents 同帧；
//   · 跨轮沿用 ShadowCarry 同账根网状态延续（不改 runEvents/跨轮语义）；旧表 realEvents=null 保留。
package com.example.zhengdao.baopu.brain

import com.example.zhengdao.testkit.TempSandbox
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RealEventEncodeTest {

    private fun enc(
        points: List<RealEventPoint>,
        start: Long = 1000L,
        end: Long = 2000L,
        nominal: Int = 1200,
    ): RealEventTrain = RealEventEncode.encode(points, start, end, nominal)

    @Test
    fun `R2_逐条真实事件编码_条数顺序强度落点可证`() {
        val points = listOf(
            RealEventPoint("a", 2000, 2),
            RealEventPoint("b", 2000, 0),
            RealEventPoint("c", 2000, 3),
        )
        val train = enc(points)
        assertEquals(RealTrainStatus.ENCODED, train.status)
        assertEquals(listOf("a", "b", "c"), train.eventIds)
        assertEquals(3, train.events.size)
        assertEquals(listOf(0, 570, 1140), train.events.map { it.atStep })
        assertTrue(train.events.all { it.steps == EventEncode.BURST_STEPS })
        assertEquals(1.70, train.events[0].current, 0.0)
        assertEquals(0.0, train.events[1].current, 0.0)
        assertEquals(2.40, train.events[2].current, 0.0)
        assertEquals(1000L, train.windowStartMs)
        assertEquals(2000L, train.windowEndMs)
        assertEquals(1200, train.nominalSteps)
        // 条数/活跃步来自真实点列，不是刺激档表（档 3 表会给 4 条 × 60 ＝ 240 步）
        assertNotEquals(EventEncode.eventCountOf(3), train.events.size)
        assertNotEquals(EventEncode.activeStepsOf(3), train.events.sumOf { it.steps })
        // 单条落点 0，窗口内真实时间也按闭区间收
        val one = enc(listOf(RealEventPoint("only", 1000, 1)))
        assertEquals(RealTrainStatus.ENCODED, one.status)
        assertEquals(listOf(0), one.events.map { it.atStep })
    }

    @Test
    fun `R2_越界坏档乱序超容量均ABSENT_不夹取不截断`() {
        val ok = listOf(RealEventPoint("a", 1500, 1), RealEventPoint("b", 2000, 2))
        assertEquals("nominal_steps_out_of_range", enc(ok, nominal = 19).absentReason)
        assertEquals("nominal_steps_out_of_range", enc(ok, nominal = 1201).absentReason)
        assertEquals("window_insufficient", enc(ok, start = 2000, end = 2000).absentReason)
        assertEquals("window_insufficient", enc(ok, start = 2001, end = 2000).absentReason)
        assertEquals("event_out_of_window", enc(listOf(RealEventPoint("a", 999, 1))).absentReason)
        assertEquals("event_out_of_window", enc(listOf(RealEventPoint("a", 2001, 1))).absentReason)
        assertEquals(
            "event_order_not_monotonic",
            enc(listOf(RealEventPoint("a", 2000, 1), RealEventPoint("b", 1500, 1))).absentReason,
        )
        assertEquals("tier_out_of_range", enc(listOf(RealEventPoint("a", 1500, 4))).absentReason)
        assertEquals("tier_out_of_range", enc(listOf(RealEventPoint("a", 1500, -1))).absentReason)
        val tooMany = List(21) { RealEventPoint("e$it", 1500, 1) }
        assertEquals("window_capacity_exceeded", enc(tooMany).absentReason)
        assertEquals("2 条 × 60 步 > 名义 100 步也拒", "window_capacity_exceeded", enc(ok, nominal = 100).absentReason)

        val exact = List(20) { RealEventPoint("e$it", 1500, 1) }
        val ok20 = enc(exact)
        assertEquals(RealTrainStatus.ENCODED, ok20.status)
        assertEquals(20, ok20.events.size)
        assertEquals(1200, ok20.events.sumOf { it.steps })

        for (bad in listOf(enc(ok, nominal = 10), enc(ok, start = 9, end = 1), enc(listOf(RealEventPoint("x", 1, 9))))) {
            assertEquals(RealTrainStatus.ABSENT, bad.status)
            assertTrue("ABSENT 不给事件", bad.events.isEmpty())
            assertTrue("ABSENT 不给 id", bad.eventIds.isEmpty())
            assertTrue("ABSENT 必带原因", bad.absentReason.isNotBlank())
        }
    }

    @Test
    fun `R4_合法空事件返回EMPTY_不是ABSENT也不补档`() {
        val train = enc(emptyList())
        assertEquals(RealTrainStatus.EMPTY, train.status)
        assertTrue(train.events.isEmpty())
        assertTrue(train.absentReason.isEmpty())
        // 真实模式空表：安静轮（0 事件 0 步进 0 放电），不补 1 档、不回落刺激档表
        val quiet = BrainShadow.runZone(ShadowFeed("glans", proxyTier = 2, stimulusTier = 3, realEvents = emptyList()))
        assertEquals(0, quiet.eventCount)
        assertEquals(0, quiet.activeSteps)
        assertEquals(0.0, quiet.spikeRate, 0.0)
        assertEquals(0, quiet.turgorTier)
        // 同刺激档 3 走旧表（realEvents=null）仍是 4 事件 240 步——新旧策略切换真实生效
        val table = BrainShadow.runZone(ShadowFeed("glans", proxyTier = 2, stimulusTier = 3))
        assertEquals(4, table.eventCount)
        assertEquals(240, table.activeSteps)
    }

    @Test
    fun `R4_同输入重放逐位一致_与直喂runEvents同帧`() {
        val points = listOf(
            RealEventPoint("a", 2000, 1),
            RealEventPoint("b", 2000, 3),
            RealEventPoint("c", 2000, 2),
        )
        val t1 = enc(points)
        val t2 = enc(points)
        assertEquals("同输入两跑列车逐位一致", t1, t2)
        val feed = ShadowFeed("glans", proxyTier = 1, stimulusTier = 0, elapsedMs = 6000, realEvents = t1.events)
        val z1 = BrainShadow.runZone(feed)
        val z2 = BrainShadow.runZone(feed)
        assertEquals("同输入两跑影子帧逐字一致", z1.frame, z2.frame)
        assertEquals(z1.turgorTier, z2.turgorTier)
        val direct = ShadowNet("glans").runEvents(t1.events)
        assertEquals("真实列车直喂 runEvents 与经 ShadowFeed 同帧", direct.frame(), z1.frame)
        assertEquals(3, z1.eventCount)
        assertEquals(180, z1.activeSteps)
        assertTrue("真实事件真驱动出放电", z1.spikeRate > 0.0)
        // 同账本两目录各写一轮：账本逐字节一致
        ShadowCarry.resetForTest()
        TempSandbox.use("zd1486-det-a") { a ->
            TempSandbox.use("zd1486-det-b") { b ->
                BrainShadow.onRoundEnd(a, round = 5, feeds = listOf(feed))
                BrainShadow.onRoundEnd(b, round = 5, feeds = listOf(feed))
                assertEquals(
                    ShadowRecorder.under(a).file().readBytes().toList(),
                    ShadowRecorder.under(b).file().readBytes().toList(),
                )
            }
        }
        BrainShadow.resetForTest()
    }

    @Test
    fun `R3_真实事件跨轮沿用ShadowCarry语义_不改runEvents`() {
        ShadowCarry.resetForTest()
        TempSandbox.use("zd1486-carry") { dir ->
            val events = enc(listOf(RealEventPoint("a", 2000, 2), RealEventPoint("b", 2000, 1))).events
            val feed = ShadowFeed("glans", proxyTier = 1, stimulusTier = 0, elapsedMs = 6000, realEvents = events)
            assertEquals(1, BrainShadow.onRoundEnd(dir, round = 1, feeds = listOf(feed)))
            val net = ShadowCarry.netFor(dir, "glans")
            val after1 = net.neurons.map { it.potential }
            assertTrue("第一轮真实事件必须推进状态", after1.any { it > 0.0 } || net.neurons.any { it.spikes > 0 })
            assertEquals(1, BrainShadow.onRoundEnd(dir, round = 2, feeds = listOf(feed)))
            val after2 = net.neurons.map { it.potential }
            assertNotEquals("第二轮必须接着上一轮网状态", after1, after2)
            val lines = File(dir, "脑影.jsonl").readLines()
            assertEquals(2, lines.size)
            assertTrue("账行仍是既有七键格式", lines.all { it.startsWith("{\"round\":") && it.endsWith("\"seed\":24301}") })
            BrainShadow.resetForTest()
        }
    }
}

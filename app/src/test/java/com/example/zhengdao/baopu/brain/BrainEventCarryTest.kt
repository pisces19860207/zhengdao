// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十批 · 事件编码 ＋ 跨轮状态的行为断言：
//   · 事件编码稀疏（0/2/3/4 个事件 × 60 步）；安静轮零事件零步进、状态原样；
//   · 活跃事件才步进，四档末窗率仍落既有 1/2/3 档（64 与切点不动）；
//   · 同一账根跨轮复用 ShadowCarry 的网：第二轮不是从零开始（与纯 runZone 新网读数不同）；
//   · 跨轮只保动力学状态（V/θ/不应期/lastSpikes/spikes），拓扑权重由 seed 确定性重建。
package com.example.zhengdao.baopu.brain

import com.example.zhengdao.testkit.TempSandbox
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BrainEventCarryTest {

    private val zones = listOf("glans", "shaft", "scrotum", "mons", "corona", "frenulum")

    private fun potentialsOf(net: ShadowNet) = net.neurons.map { it.potential }
    private fun thresholdsOf(net: ShadowNet) = net.neurons.map { it.threshold }
    private fun spikesOf(net: ShadowNet) = net.neurons.map { it.spikes }

    private fun spikeRateOf(line: String): String =
        Regex("\"spikeRate\":([0-9.]+)").find(line)?.groupValues?.get(1) ?: error("账行缺 spikeRate：$line")

    @Test
    fun `R2_事件编码写死表_稀疏且只有活跃事件`() {
        assertEquals(4, EventEncode.tableSize())
        assertEquals(listOf(0, 2, 3, 4), (0..3).map { EventEncode.eventCountOf(it) })
        assertEquals(listOf(0, 120, 180, 240), (0..3).map { EventEncode.activeStepsOf(it) })
        assertEquals(listOf(true, false, false, false), (0..3).map { EventEncode.isQuiet(it) })
        assertTrue("安静轮零事件", EventEncode.encode(0, 1200).isEmpty())
        val events = EventEncode.encode(2, 1200)
        assertEquals(3, events.size)
        assertEquals(listOf(0, 400, 800), events.map { it.atStep })
        assertTrue(events.all { it.steps == EventEncode.BURST_STEPS })
        assertTrue(events.all { it.current == Encode.currentOf(2) })
        // 名义轮很短时事件落点也不重叠（span 至少容得下全部事件）
        val narrow = EventEncode.encode(3, 20)
        assertEquals(listOf(0, 60, 120, 180), narrow.map { it.atStep })
        assertTrue("越界档当场红", runCatching { EventEncode.encode(4, 1200) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun `R2_安静轮跳过_零步进状态原样且读数全零`() {
        val net = ShadowNet("glans")
        // 先跑一轮活跃事件把状态带离静息
        net.runEvents(EventEncode.encode(3, 1200))
        val beforeP = potentialsOf(net)
        val beforeT = thresholdsOf(net)
        val beforeS = spikesOf(net)
        val quiet = net.runEvents(emptyList())
        assertEquals("安静轮零步进 ⇒ 膜电位不变", beforeP, potentialsOf(net))
        assertEquals("安静轮零步进 ⇒ 阈值不变", beforeT, thresholdsOf(net))
        assertEquals("安静轮零步进 ⇒ 累计放电不变", beforeS, spikesOf(net))
        assertEquals(0.0, quiet.spikeRate, 0.0)
        assertEquals(0.0, quiet.adaptSlope, 0.0)
        assertEquals(listOf(0.0), quiet.windowRates.toList())

        val shadow = BrainShadow.runZone(ShadowFeed("glans", proxyTier = 2, stimulusTier = 0))
        assertEquals(0, shadow.activeSteps)
        assertEquals(0, shadow.eventCount)
        assertEquals(0.0, shadow.spikeRate, 0.0)
        assertEquals(0, shadow.turgorTier)
        assertEquals("名义步数仍按时长算（既有 788 口径）", 1200, shadow.steps)
    }

    @Test
    fun `R2_活跃事件才步进_四档仍逐档落一二三`() {
        for (zone in zones) {
            for (tier in 1..3) {
                val shadow = BrainShadow.runZone(ShadowFeed(zone, proxyTier = tier, stimulusTier = tier))
                assertEquals("$zone 档$tier 活跃步数", EventEncode.activeStepsOf(tier), shadow.activeSteps)
                assertEquals("$zone 档$tier 事件数", EventEncode.eventCountOf(tier), shadow.eventCount)
                assertTrue("$zone 档$tier 必须有放电", shadow.spikeRate > 0.0)
                assertEquals("$zone 档$tier 末窗率仍落 $tier 档", tier, shadow.turgorTier)
                assertTrue("$zone 档$tier 活跃步必须远少于名义 1200", shadow.activeSteps < shadow.steps)
            }
            val quiet = BrainShadow.runZone(ShadowFeed(zone, proxyTier = 0, stimulusTier = 0))
            assertTrue("$zone 档0 零步进", quiet.activeSteps == 0 && quiet.spikeRate == 0.0)
        }
    }

    @Test
    fun `R2_跨轮状态不每轮从零_同账根第二轮与纯runZone新网不同`() {
        ShadowCarry.resetForTest()
        TempSandbox.use("zd1440-carry") { dir ->
            val feed = ShadowFeed("glans", proxyTier = 2, stimulusTier = 2, elapsedMs = 6000)
            val wrote1 = BrainShadow.onRoundEnd(dir, round = 1, feeds = listOf(feed))
            assertEquals(1, wrote1)
            val net = ShadowCarry.netFor(dir, "glans")
            val stateAfter1 = potentialsOf(net).sum() + thresholdsOf(net).sum() + spikesOf(net).sum()
            assertTrue("第一轮必须真推进状态（$stateAfter1）", potentialsOf(net).any { it > 0.0 } || spikesOf(net).sum() > 0)
            assertSame("同账根同物类必须复用同一张网", net, ShadowCarry.netFor(dir, "glans"))
            assertEquals(1, ShadowCarry.heldZones(dir))

            val wrote2 = BrainShadow.onRoundEnd(dir, round = 2, feeds = listOf(feed))
            assertEquals(1, wrote2)
            val lines = File(dir, "脑影.jsonl").readLines()
            assertEquals(2, lines.size)
            val fresh = BrainShadow.runZone(feed)
            assertNotEquals(
                "跨轮状态必须接着上一轮（第二轮 ≠ 新网从零）",
                String.format(java.util.Locale.ROOT, "%.4f", fresh.spikeRate),
                spikeRateOf(lines[1]),
            )
            assertTrue("读数行带轮次与跨轮物类数", BrainShadow.snapshotLine().contains("轮=2") &&
                BrainShadow.snapshotLine().contains("跨轮=1") && BrainShadow.snapshotLine().startsWith(BrainShadow.SNAPSHOT_HEAD))

            // 安静轮跳过：状态原样不改
            val quiet = ShadowFeed("glans", proxyTier = 2, stimulusTier = 0, elapsedMs = 6000)
            assertEquals(1, BrainShadow.onRoundEnd(dir, round = 3, feeds = listOf(quiet)))
            val beforeP = potentialsOf(net)
            val beforeT = thresholdsOf(net)
            val beforeS = spikesOf(net)
            assertEquals(1, BrainShadow.onRoundEnd(dir, round = 4, feeds = listOf(quiet)))
            assertEquals(beforeP, potentialsOf(net))
            assertEquals(beforeT, thresholdsOf(net))
            assertEquals(beforeS, spikesOf(net))
            val line4 = File(dir, "脑影.jsonl").readLines()[3]
            assertEquals("安静轮落零读数", "0.0000", spikeRateOf(line4))
            assertTrue("安静轮计数进读数行", BrainShadow.snapshotLine().contains("安静跳过=1"))
            BrainShadow.resetForTest()
        }
    }

    @Test
    fun `R2_不同账根互不串状态_拓扑权重确定重建`() {
        ShadowCarry.resetForTest()
        val feed = ShadowFeed("glans", proxyTier = 2, stimulusTier = 2, elapsedMs = 6000)
        val freshRate = String.format(java.util.Locale.ROOT, "%.4f", BrainShadow.runZone(feed).spikeRate)
        TempSandbox.use("zd1440-carry-a") { a ->
            TempSandbox.use("zd1440-carry-b") { b ->
                BrainShadow.onRoundEnd(a, 1, listOf(feed))
                BrainShadow.onRoundEnd(b, 1, listOf(feed))
                val a1 = spikeRateOf(File(a, "脑影.jsonl").readLines()[0])
                val b1 = spikeRateOf(File(b, "脑影.jsonl").readLines()[0])
                assertEquals("新账根第一轮必须与纯新网一致（拓扑确定性重建）", freshRate, a1)
                assertEquals("两个新账根第一轮读数一致", a1, b1)
                BrainShadow.onRoundEnd(a, 2, listOf(feed))
                assertNotEquals(
                    "a 走了两轮、b 只走一轮：b 不许吃到 a 的跨轮状态",
                    spikesOf(ShadowCarry.netFor(a, "glans")).sum(),
                    spikesOf(ShadowCarry.netFor(b, "glans")).sum(),
                )
            }
        }
        BrainShadow.resetForTest()
    }
}

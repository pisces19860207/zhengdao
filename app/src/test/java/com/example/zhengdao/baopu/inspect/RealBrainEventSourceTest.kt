// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百八十六批 · 真实事件级驱动 生产链判据（R1/R2/R4）：
//   · R1 真实事件编码器在 EventEncode 外侧，生产链 BrainFeedSource.feedsOf（显式开关）→
//     realEventsFrom → RealEventEncode.encode → ShadowFeed.realEvents → BrainShadow.runOn；
//   · R2 输入来自真实 776 事件账（LoopLedger 真文件）逐条事件：事件数/顺序/字段映射可证；
//     缺账/坏档/窗口边界不足 ⇒ ABSENT；窗口有效零活动行 ⇒ EMPTY（与缺源区分）；
//   · R4 同输入重放逐字节一致；旧刺激档表保留为默认路；开关默认关。
package com.example.zhengdao.baopu.inspect

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.brain.BrainShadow
import com.example.zhengdao.baopu.brain.EventEncode
import com.example.zhengdao.baopu.brain.RealEventEncode
import com.example.zhengdao.baopu.brain.RealTrainStatus
import com.example.zhengdao.baopu.brain.ShadowCarry
import com.example.zhengdao.baopu.brain.ShadowFeed
import com.example.zhengdao.baopu.brain.ShadowRecorder
import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.LedgerFiles
import com.example.zhengdao.baopu.loop.LoopEvent
import com.example.zhengdao.baopu.loop.LoopEventKind
import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.loop.SchemaTerm
import com.example.zhengdao.testkit.TempSandbox
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RealBrainEventSourceTest {

    private fun roundEv(session: Long, atMs: Long, at: Long = atMs): LoopEvent = LoopEvent(
        id = "ev:round:$session:$atMs",
        kind = LoopEventKind.ROUND_SETTLED,
        subject = "session",
        summary = "收工落账（session=$session）",
        time = BItemp(at, atMs),
        fields = mapOf("sessionId" to session.toString()),
    )

    private fun worldEv(id: String, atMs: Long, called: Int, beats: Int): LoopEvent = LoopEvent(
        id = id,
        kind = LoopEventKind.WORLD_STATE,
        term = SchemaTerm.STATE,
        subject = "world-state",
        summary = "世界状态只读：最近推演=SIM-DONE",
        time = BItemp(atMs, atMs),
        fields = mapOf(
            "simCalled" to called.toString(),
            "simBeats" to beats.toString(),
            "simConflicts" to "0",
            "simAbsent" to "0",
            "simPending" to "0",
        ),
    )

    private fun conflictEv(id: String, atMs: Long): LoopEvent = LoopEvent(
        id = id,
        kind = LoopEventKind.CONFLICT,
        subject = "world-sim",
        summary = "一致｜ok",
        time = BItemp(atMs, atMs),
    )

    private fun escEv(id: String, atMs: Long, unresolved: Int): LoopEvent = LoopEvent(
        id = id,
        kind = LoopEventKind.ESCALATION,
        subject = "escalation",
        summary = "上浮：未决冲突",
        time = BItemp(atMs, atMs),
        fields = mapOf("thresholds" to "CONFLICT_UNRESOLVED", "unresolved" to unresolved.toString()),
    )

    private fun append(ws: File, vararg rows: LoopEvent) {
        val ledger = LoopLedger(ws)
        for (row in rows) assertTrue("须落账：${row.id}", ledger.appendEvent(row))
    }

    private fun ledgerFile(ws: File): File = File(LedgerFiles.dirOf(ws), LedgerFiles.EVENTS)

    @Test
    fun `R2_真实账逐条编码_事件数顺序字段映射可证`() {
        TempSandbox.use("zd1486-real") { ws ->
            append(
                ws,
                roundEv(1, 1000),
                worldEv("ev:world:1000", 1000, called = 4, beats = 1), // 上轮事件，不进本轮
                roundEv(2, 2000),
                worldEv("ev:world:2000", 2000, called = 8, beats = 1), // tier=max(3,1)=3
                conflictEv("ev:verdict:2000", 2000), // 无强度字段 ⇒ 0 档
                escEv("ev:esc:2000", 2000, unresolved = 5), // 5 ⇒ 2 档
            )
            val train = BrainFeedSource.realEventsFrom(ws, RealEventEncode.nominalStepsOf(6000))
            assertEquals(RealTrainStatus.ENCODED, train.status)
            assertEquals(
                "本轮事件列表＝账本行序（上一轮不进本轮）",
                listOf("ev:world:2000", "ev:verdict:2000", "ev:esc:2000"),
                train.eventIds,
            )
            assertEquals(3, train.events.size)
            assertEquals(listOf(0, 570, 1140), train.events.map { it.atStep })
            assertTrue(train.events.all { it.steps == EventEncode.BURST_STEPS })
            assertEquals(2.40, train.events[0].current, 0.0)
            assertEquals(0.0, train.events[1].current, 0.0)
            assertEquals(1.70, train.events[2].current, 0.0)
            assertEquals(1000L, train.windowStartMs)
            assertEquals(2000L, train.windowEndMs)
            assertEquals(1200, train.nominalSteps)
            // 字段映射逐项：WORLD_STATE←simCalled/simBeats，ESCALATION←unresolved，CONFLICT 无字段⇒0
            val rows = LoopLedger(ws).events()
            assertEquals(3, BrainFeedSource.intensityTierOf(rows.first { it.id == "ev:world:2000" }))
            assertEquals(0, BrainFeedSource.intensityTierOf(rows.first { it.id == "ev:verdict:2000" }))
            assertEquals(2, BrainFeedSource.intensityTierOf(rows.first { it.id == "ev:esc:2000" }))
            // 条数不是刺激档表换名：同账实有 3 条，档 3 写死表是 4 条
            assertNotEquals(EventEncode.eventCountOf(3), train.events.size)
        }
    }

    @Test
    fun `R2_缺源坏档边界不足ABSENT_合法空事件EMPTY_两者可分`() {
        TempSandbox.use("zd1486-abs") { ws ->
            // 缺账本
            val noLedger = BrainFeedSource.realEventsFrom(ws, 1200)
            assertEquals(RealTrainStatus.ABSENT, noLedger.status)
            assertEquals("no_ledger", noLedger.absentReason)
            assertTrue(noLedger.events.isEmpty())

            // 只有一轮锚：没有上一轮边界
            append(ws, roundEv(1, 1000), worldEv("ev:world:1000", 1000, 4, 1))
            val oneRound = BrainFeedSource.realEventsFrom(ws, 1200)
            assertEquals(RealTrainStatus.ABSENT, oneRound.status)
            assertEquals("window_insufficient", oneRound.absentReason)
        }

        TempSandbox.use("zd1486-zero") { ws ->
            // 两轮同时间：窗口跨度 0，仍 ABSENT
            append(ws, roundEv(1, 1000), roundEv(2, 1000))
            val sameTime = BrainFeedSource.realEventsFrom(ws, 1200)
            assertEquals(RealTrainStatus.ABSENT, sameTime.status)
            assertEquals("window_insufficient", sameTime.absentReason)
        }

        TempSandbox.use("zd1486-outwin") { ws ->
            // 本轮活动行时间越出窗口 ⇒ ABSENT（不夹取）
            append(ws, roundEv(1, 1000), roundEv(2, 2000), worldEv("ev:world:9999", 9999, 4, 1))
            val outWin = BrainFeedSource.realEventsFrom(ws, 1200)
            assertEquals(RealTrainStatus.ABSENT, outWin.status)
            assertEquals("event_out_of_window", outWin.absentReason)
        }

        TempSandbox.use("zd1486-empty") { ws ->
            // 两轮边界有效、本轮零活动行 ⇒ EMPTY（合法安静），不是缺源
            append(ws, roundEv(1, 1000), roundEv(2, 2000))
            val empty = BrainFeedSource.realEventsFrom(ws, 1200)
            assertEquals(RealTrainStatus.EMPTY, empty.status)
            assertTrue(empty.events.isEmpty())
            assertTrue(empty.absentReason.isEmpty())
            assertEquals(1000L, empty.windowStartMs)
            assertEquals(2000L, empty.windowEndMs)
            val feeds = BrainFeedSource.feedsFrom(
                BrainRoundReading(2, 6000, 3, listOf(ZoneTierReading("glans", 1))),
                empty.events,
            )
            assertEquals(1, feeds.size)
            assertEquals(emptyList<Any>(), feeds[0].realEvents)
            assertTrue("真实模式空事件不是 null（与旧表默认路可区分）", feeds[0].realEvents != null)
            val quiet = BrainShadow.runZone(feeds[0])
            assertEquals(0, quiet.eventCount)
            assertEquals(0, quiet.activeSteps)
            assertEquals(0.0, quiet.spikeRate, 0.0)
        }

        TempSandbox.use("zd1486-corrupt") { ws ->
            append(ws, roundEv(1, 1000), roundEv(2, 2000), worldEv("ev:world:2000", 2000, 8, 1))
            ledgerFile(ws).appendText("{broken-json\n", Charsets.UTF_8)
            val bad = BrainFeedSource.realEventsFrom(ws, 1200)
            assertEquals(RealTrainStatus.ABSENT, bad.status)
            assertEquals("corrupt_ledger", bad.absentReason)
        }
    }

    @Test
    fun `R1_生产给源把真实列车带进影子_旧表默认保留`() {
        TempSandbox.use("zd1486-wire") { ws ->
            append(
                ws,
                roundEv(1, 1000),
                roundEv(2, 2000),
                worldEv("ev:world:2000", 2000, 8, 1),
                conflictEv("ev:verdict:2000", 2000),
            )
            val train = BrainFeedSource.realEventsFrom(ws, RealEventEncode.nominalStepsOf(6000))
            assertEquals(RealTrainStatus.ENCODED, train.status)
            val reading = BrainRoundReading(
                round = 2,
                elapsedMs = 6000,
                driveTier = 3,
                zones = listOf(ZoneTierReading("glans", 1), ZoneTierReading("shaft", 2)),
            )
            val oldFeeds = BrainFeedSource.feedsFrom(reading)
            assertTrue("默认路（realEvents=null）保留旧刺激档表", oldFeeds.all { it.realEvents == null })
            val oldZone = BrainShadow.runZone(oldFeeds[1])
            assertEquals("旧表 driveTier=3：4 事件", 4, oldZone.eventCount)
            assertEquals("旧表 driveTier=3：240 步", 240, oldZone.activeSteps)

            val realFeeds = BrainFeedSource.feedsFrom(reading, train.events)
            assertEquals(2, realFeeds.size)
            assertTrue("真实路每物类带同一列真实事件", realFeeds.all { it.realEvents == train.events })
            val realZone = BrainShadow.runZone(realFeeds[0])
            assertEquals("真实账本轮 2 条活动事件（world+conflict）", 2, realZone.eventCount)
            assertEquals(120, realZone.activeSteps)
            assertNotEquals("真实路不能再按刺激档表出 4 条", oldZone.eventCount, realZone.eventCount)
        }
    }

    @Test
    fun `R4_真实给源同输入两跑账本逐字节一致_跨轮复用同网`() {
        ShadowCarry.resetForTest()
        TempSandbox.use("zd1486-run-a") { ws ->
            append(ws, roundEv(1, 1000), roundEv(2, 2000), worldEv("ev:world:2000", 2000, 8, 1))
            val train = BrainFeedSource.realEventsFrom(ws, 1200)
            assertEquals(RealTrainStatus.ENCODED, train.status)
            val reading = BrainRoundReading(2, 6000, 3, listOf(ZoneTierReading("glans", 1)))
            val feed = BrainFeedSource.feedsFrom(reading, train.events).single()
            assertEquals(train.events, feed.realEvents)
            val z = BrainShadow.runZone(feed)
            assertEquals(1, z.eventCount)
            assertEquals(60, z.activeSteps)
            assertEquals(
                "经 ShadowFeed 与直喂 ShadowNet.runEvents 同帧",
                com.example.zhengdao.baopu.brain.ShadowNet("glans").runEvents(train.events).frame(),
                z.frame,
            )
            // 同输入两跑：列车逐位一致
            assertEquals(train, BrainFeedSource.realEventsFrom(ws, 1200))
            // 两目录各写一轮：账本逐字节一致
            TempSandbox.use("zd1486-run-b") { a ->
                TempSandbox.use("zd1486-run-c") { b ->
                    BrainShadow.onRoundEnd(a, 5, listOf(feed))
                    BrainShadow.onRoundEnd(b, 5, listOf(feed))
                    assertEquals(
                        ShadowRecorder.under(a).file().readBytes().toList(),
                        ShadowRecorder.under(b).file().readBytes().toList(),
                    )
                }
            }
            // 同账根跨轮：第二轮延续同一张网
            TempSandbox.use("zd1486-run-carry") { dir ->
                val one = BrainShadow.onRoundEnd(dir, 1, listOf(feed))
                val net = ShadowCarry.netFor(dir, "glans")
                val p1 = net.neurons.map { it.potential }
                val two = BrainShadow.onRoundEnd(dir, 2, listOf(feed))
                assertEquals(1, one)
                assertEquals(1, two)
                assertNotEquals("第二轮状态必须接续第一轮", p1, net.neurons.map { it.potential })
            }
        }
        BrainShadow.resetForTest()
        ShadowCarry.resetForTest()
    }

    @Test
    fun `R1_R3_源码锚点_真实编码器在表外_开关默认关_旧表保留`() {
        val feedSrc = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/inspect/BrainFeedSource.kt").readText()
        val brainSrc = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/brain/BrainShadow.kt").readText()
        val encodeSrc = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/brain/EventEncode.kt").readText()
        val realSrc = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/brain/RealEventEncode.kt").readText()
        val triggerSrc = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt").readText()

        assertTrue("真实编码器必须是 EventEncode 外侧独立文件", realSrc.contains("object RealEventEncode"))
        assertTrue("真实编码器须有真实编码入口", realSrc.contains("fun encode("))
        assertFalse("真实编码器不得调用刺激档表编码", realSrc.contains("EventEncode.encode("))
        assertFalse("brain 包真实编码器不得直接读账本", realSrc.contains("LoopLedger"))
        assertTrue("旧表编码器原样保留", encodeSrc.contains("fun encode(tier: Int, nominalSteps: Int)"))

        assertTrue("影子消费真实列车（非空优先）", brainSrc.contains("feed.realEvents ?: EventEncode.encode(feed.stimulusTier, steps)"))
        assertTrue("开关默认关", feedSrc.contains("getBoolean(REAL_KEY, false)"))
        assertTrue("开关键名", feedSrc.contains("REAL_KEY = \"brain_shadow_real_events\""))
        assertTrue("关着走旧表路", feedSrc.contains("if (!realEventsEnabled(ctx)) return feedsFrom(reading)"))
        assertTrue("真实给源在生产给源里被调", feedSrc.contains("realEventsFrom(BaopuRuntime.workspaceRoot(ctx), RealEventEncode.nominalStepsOf(basics.elapsedMs))"))
        assertTrue("ABSENT 走 null ⇒ ShadowWiring degraded", feedSrc.contains("if (train.status == RealTrainStatus.ABSENT) return null"))
        assertTrue("ENCODED/EMPTY 走真实列车", feedSrc.contains("return feedsFrom(reading, train.events)"))
        assertTrue("给源只读不写盘", !feedSrc.contains("writeText") && !feedSrc.contains("appendText"))
        assertTrue("脑影总闸仍默认关", triggerSrc.contains("getBoolean(\"brain_shadow\", false)"))
        assertTrue("脑影总闸守卫仍在原处", triggerSrc.contains("safe(\"脑影\")"))
        // 默认路（未开真实开关）不碰真实事件源
        val feedsOf = feedSrc.substringAfter("fun feedsOf(").substringBefore("fun feedsFrom(")
        assertTrue("feedsOf 必须先判开关", feedsOf.indexOf("realEventsEnabled") in 0 until feedsOf.indexOf("realEventsFrom"))
    }
}

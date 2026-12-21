// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十批 · 生产给源与影子真跑：
//   · R1：BrainFeedSource 是全生产唯一的 ShadowFeed 构造点（从 731 十三区读数 + 本轮生理读数造 feed）；
//   · R2：影子轮真跑（ShadowWiring 非 degraded）落账、出读数、门面可读；
//   · R4：默认关不调任何给源、零落盘；关着调 onRoundEnd 可回滚到 absent；
//   · R6：BrainFeedSource 顶层声明全 internal/private（硬规七）。
package com.example.zhengdao.baopu.inspect

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.brain.BrainReadoutRuntime
import com.example.zhengdao.baopu.brain.BrainShadow
import com.example.zhengdao.baopu.brain.ShadowCarry
import com.example.zhengdao.baopu.brain.ShadowFeed
import com.example.zhengdao.baopu.brain.latestSamples
import com.example.zhengdao.baopu.calibration.PhysioScene
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.physiology.ActivityBand
import com.example.zhengdao.baopu.state.physiology.AmbientTempBand
import com.example.zhengdao.baopu.state.physiology.DurationBand
import com.example.zhengdao.baopu.state.physiology.EmotionBand
import com.example.zhengdao.baopu.state.physiology.HumidityBand
import com.example.zhengdao.baopu.state.physiology.IndividualBand
import com.example.zhengdao.baopu.state.physiology.PhysioInputs
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.testkit.TempSandbox
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrainFeedSourceTest {

    @After
    fun tearDown() {
        BrainShadow.resetForTest()
        ShadowCarry.resetForTest()
    }

    private fun sceneOf(activity: ActivityBand, emotion: EmotionBand): PhysioScene = PhysioScene(
        inputs = PhysioInputs(
            ambientTemp = AmbientTempBand.MILD,
            humidity = HumidityBand.COMFORT,
            activity = activity,
            duration = DurationBand.SHORT,
            emotion = emotion,
            individual = IndividualBand.TYPICAL,
        ),
        source = "作者本轮设定",
        asOf = "2026-12-17",
    )

    /** 真实夹具：660 BodyState ＋ 669 词表 ＋ 660 分区表（FormFixtures 读仓内 docs/facts）。 */
    private fun realZones(): List<ZoneTierReading> =
        BrainFeedSource.zoneTiersFrom(FormFixtures.state(), FormFixtures.anatomy, FormFixtures.zones)

    private fun realFeeds(drive: Int = 2): List<ShadowFeed> {
        val zones = realZones()
        return BrainFeedSource.feedsFrom(BrainRoundReading(round = 7, elapsedMs = 4200, driveTier = drive, zones = zones))
    }

    @Test
    fun `R1_生产构造点从731十三区读数造feed_字段逐项搬运`() {
        val zones = realZones()
        assertEquals("731 十三区必须齐全", 13, zones.size)
        assertEquals(FormFixtures.anatomy.map { it.zoneId }.toSet(), zones.map { it.zoneId }.toSet())
        assertTrue("既有档必须落在 0..3：${zones.map { it.proxyTier }}", zones.all { it.proxyTier in 0..3 })
        assertTrue("不同区半径档不全相同（真实读数不是常量）", zones.map { it.proxyTier }.toSet().size >= 2)
        // 既有档必须逐值等于 969 唯一生产者（经门面 WorldModel.shadowProxyTier → 731 shape.radius）
        val query = com.example.zhengdao.baopu.state.zone.ZoneStateQuery.of(
            body = FormFixtures.state(),
            anatomy = FormFixtures.anatomy,
            zones = FormFixtures.zones,
            environment = com.example.zhengdao.baopu.state.geometry.Environment(0.0, 0.0),
            thermo = null,
            impact = null,
            prepuce = null,
        )
        assertEquals(
            "物类代理档必须逐区等于 969 生产者（WorldModel.shadowProxyTier）",
            FormFixtures.anatomy.map { WorldModel.shadowProxyTier(query.getZoneState(it.zoneId)) },
            zones.map { it.proxyTier },
        )

        val feeds = BrainFeedSource.feedsFrom(
            BrainRoundReading(round = 7, elapsedMs = 4200, driveTier = 2, zones = zones),
        )
        assertEquals(13, feeds.size)
        assertEquals(zones.map { it.zoneId }, feeds.map { it.zoneId })
        assertEquals(zones.map { it.proxyTier }, feeds.map { it.proxyTier })
        assertTrue("刺激档取本轮读数 2", feeds.all { it.stimulusTier == 2 })
        assertTrue("时长取本轮真实耗时 4200", feeds.all { it.elapsedMs == 4200L })
        assertEquals("空物类读数 ⇒ 空 feed 表，不造行", emptyList<ShadowFeed>(), BrainFeedSource.feedsFrom(
            BrainRoundReading(round = 1, elapsedMs = 0, driveTier = 0, zones = emptyList()),
        ))
    }

    @Test
    fun `R1_驱动档取本轮生理读数活动与情绪高档_安静为0`() {
        assertEquals(2, BrainFeedSource.driveTierOf(sceneOf(ActivityBand.MODERATE, EmotionBand.MILD)))
        assertEquals(3, BrainFeedSource.driveTierOf(sceneOf(ActivityBand.LIGHT, EmotionBand.INTENSE)))
        assertEquals(1, BrainFeedSource.driveTierOf(sceneOf(ActivityBand.REST, EmotionBand.MILD)))
        assertEquals(0, BrainFeedSource.driveTierOf(sceneOf(ActivityBand.REST, EmotionBand.CALM)))
        assertEquals("本轮耗时负值按 0", 0L, BrainFeedSource.elapsedOf(1000L, 1500L))
        assertEquals("本轮耗时 = 结算 − 最后一条用户消息", 4000L, BrainFeedSource.elapsedOf(5000L, 1000L))
    }

    @Test
    fun `R1_TriggerWiring生产装配引用BrainFeedSource且构造点唯一`() {
        val trigger = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt").readLines()
        val feedFile = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/inspect/BrainFeedSource.kt")
        val feedLines = feedFile.readLines()
        val rootIdx = trigger.indexOfFirst { "root = { BrainFeedSource.memoryRoot() }" in it }
        val roundIdx = trigger.indexOfFirst { "round = { BrainFeedSource.roundOf(ctx, sessionId) }" in it }
        val feedsIdx = trigger.indexOfFirst { "feeds = { BrainFeedSource.feedsOf(ctx, sessionId, nowMs) }" in it }
        assertTrue("root 给源必须接在 TriggerWiring 脑影守卫", rootIdx >= 0)
        assertTrue("round 给源必须接在 TriggerWiring 脑影守卫", roundIdx >= 0)
        assertTrue("feeds 给源必须接在 TriggerWiring 脑影守卫", feedsIdx >= 0)
        val ctorLine = feedLines.indexOfFirst { it.trim().startsWith("ShadowFeed(") }
        assertTrue("BrainFeedSource 必须有 ShadowFeed 生产构造点", ctorLine >= 0)
        assertEquals("ShadowFeed( 生产构造语句在给源文件只许一处", 1, feedLines.count { it.trim().startsWith("ShadowFeed(") })
        val prodRoot = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt").parentFile.parentFile
        val otherCtor = prodRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "BrainFeedSource.kt" && it.name != "BrainShadow.kt" }
            .filter { it.readText().contains("ShadowFeed(") }
            .map { it.name }.toList()
        assertEquals("ShadowFeed( 生产构造点只许 BrainFeedSource：$otherCtor", emptyList<String>(), otherCtor)
        println(
            "[1440-wire] TriggerWiring.kt:${rootIdx + 1}/${roundIdx + 1}/${feedsIdx + 1} → " +
                "BrainFeedSource.kt:${ctorLine + 1} ShadowFeed(...)",
        )
    }

    @Test
    fun `R2_影子轮真跑不是degraded_落账出读数且门面可读`() {
        TempSandbox.use("zd1440-run") { dir ->
            ShadowCarry.resetForTest()
            val feeds = realFeeds(drive = 2)
            val logs = mutableListOf<String>()
            val wrote = ShadowWiring.onRunSettled(
                enabledProvider = { true },
                root = { dir },
                round = { 7L },
                feeds = { feeds },
                run = { root, round, rows -> BrainShadow.onRoundEnd(root, round, rows, enabled = true) },
                log = logs::add,
            )
            assertEquals(13, wrote)
            assertEquals(listOf("[shadow] ran wrote=13"), logs)
            assertFalse("不许 degraded", logs.any { "degraded" in it })
            val lines = File(dir, "脑影.jsonl").readLines()
            assertEquals(13, lines.size)
            assertTrue("每行都是第 7 轮且七键完整", lines.all {
                it.startsWith("{\"round\":7,") && it.endsWith("\"seed\":24301}") && "\"zone\":\"" in it
            })
            assertTrue("至少部分物类有真实放电读数", lines.any { !it.contains("\"spikeRate\":0.0000") })
            // 1185 读数层取到本轮样本，不再 absent
            assertEquals(13, latestSamples.size)
            val readout = com.example.zhengdao.baopu.brain.NeuralReadout.line(latestSamples)
            assertTrue("神经读数行必须出真档：$readout", readout.startsWith("[神经读数] ") && "turgor=" in readout && "absent" !in readout)
            // 画面：门面只读口能读到真跑读数（不是 absent）
            val line = WorldModel.snnShadow()
            assertEquals("WorldModel 门面转发 SimStep", SimStep.snnShadow(), line)
            assertTrue("读数行带轮次与写入物类数：$line", line.startsWith("[SNN影子] 轮=7｜写=13") && line.contains("活跃步="))
            assertNotEquals(BrainShadow.ABSENT, line)
            assertTrue("本轮有活跃步（非全安静）", line.contains("活跃步=0｜") == false)
            // 1185 读源经 BrainReadoutRuntime 默认取 latestSamples
            BrainReadoutRuntime.install()
            val runtimeLine = BrainReadoutRuntime.lines().single()
            assertTrue("BrainReadoutRuntime 默认读源拿到本轮读数：$runtimeLine", "turgor=" in runtimeLine && "absent" !in runtimeLine)
            BrainReadoutRuntime.resetForTest()
        }
    }

    @Test
    fun `R4_默认关_零给源调用零日志零落盘且可回滚`() {
        TempSandbox.use("zd1440-off") { dir ->
            val logs = mutableListOf<String>()
            var called = 0
            val wrote = ShadowWiring.onRunSettled<ShadowFeed>(
                enabledProvider = { false },
                root = { called++; error("关着不许取账根") },
                round = { called++; error("关着不许取轮次") },
                feeds = { called++; error("关着不许取物类") },
                run = { _, _, _ -> error("关着不许落账") },
                log = logs::add,
            )
            assertEquals(0, wrote)
            assertEquals(0, called)
            assertEquals(emptyList<String>(), logs)
            assertTrue("关着目录必须为空", dir.listFiles().isNullOrEmpty())

            // 直接关着调 onRoundEnd：不写账、读数回 absent
            assertEquals(0, BrainShadow.onRoundEnd(dir, 1, realFeeds(), enabled = false))
            assertTrue(dir.listFiles().isNullOrEmpty())
            assertEquals(BrainShadow.ABSENT, BrainShadow.snapshotLine())
            assertEquals(BrainShadow.ABSENT, WorldModel.snnShadow())
            // 默认关的字面证据：偏好键 brain_shadow 默认 false
            val trigger = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt").readText()
            assertTrue(trigger.contains("getBoolean(\"brain_shadow\", false)"))
        }
    }

    @Test
    fun `R6_硬规七_生产给源文件顶层全internal且无判定字样`() {
        val file = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/inspect/BrainFeedSource.kt")
        val code = file.readText()
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("//[^\\n]*"), "")
        val exported = Regex("^(?:class|data class|enum class|interface|object|fun|val|const val|var)\\s")
        val public = code.lines().withIndex().filter { (_, line) ->
            !line.startsWith(" ") && !line.startsWith("}") && !line.startsWith("package") &&
                !line.startsWith("import") && exported.containsMatchIn(line)
        }.map { it.value }
        assertEquals("BrainFeedSource.kt 顶层声明必须全 internal/private：$public", emptyList<String>(), public)
        for (banned in listOf("verdict", "veto", "PASS", "FAIL", "SimLevel")) {
            assertFalse("给源文件不许出现 $banned（旁路只搬运）", banned in code)
        }
    }
}

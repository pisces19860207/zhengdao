// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百八十七批 · 动态物类代理档给源（1440 后续）判据：
//   · R1 动态档来源＝730 真读数（世界推演终态 ThermoReading，经 731 区适配落到区级档），
//        生产读口 BrainFeedSource.worldThermo / zoneTiersFrom(thermo)，经既有
//        WorldModel.shadowProxyTier 唯一读口送达 ShadowFeed.proxyTier；
//   · R2 动态优先 / 缺源回退 969 静态 shape.radius / 仍缺 absent；唯一读口、无第二套代理档；
//   · R3 默认关不变、影子只读不裁决；730 P2 默认关（无动态源）时逐值等于旧行为；
//        1440 的 round/stimulusTier/elapsedMs 语义不动；
//   · R4 不改 730/727/969 既有口径：静态 SOURCE 不变、动态越界/读失败回退静态、不抛不缺行。
package com.example.zhengdao.baopu.shadow

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.brain.ShadowFeed
import com.example.zhengdao.baopu.calibration.CalibrationAssembly
import com.example.zhengdao.baopu.calibration.PhysioCardSource
import com.example.zhengdao.baopu.calibration.SceneInputCardSource
import com.example.zhengdao.baopu.calibration.SceneInputFreshness
import com.example.zhengdao.baopu.inspect.BrainFeedSource
import com.example.zhengdao.baopu.inspect.BrainRoundReading
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.form.GenitalInput
import com.example.zhengdao.baopu.state.geometry.Environment
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.state.thermo.LegacySwitch
import com.example.zhengdao.baopu.state.thermo.ThermoReading
import com.example.zhengdao.baopu.state.zone.ZoneState
import com.example.zhengdao.baopu.state.zone.ZoneStateQuery
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.worldmodel.DefaultSceneInputs
import com.example.zhengdao.baopu.worldmodel.ThermoP2SceneWiring
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime
import com.example.zhengdao.baopu.worldmodel.WorldSimSceneSource
import java.io.File
import java.time.LocalDate
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class DynamicProxyTierTest {

    private val work = "测试作品"
    private val role = "男主甲"
    private lateinit var ws: File

    private val shadowSrc = "app/src/main/java/com/example/zhengdao/baopu/shadow/ProxyTierProducer.kt"
    private val feedSrc = "app/src/main/java/com/example/zhengdao/baopu/inspect/BrainFeedSource.kt"
    private val facadeSrc = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"

    @Before
    fun setUp() {
        // 与 1518 同口径：夹具 asOf 钉在 2026-12-29（有效期基准日，防墙钟漂移）。
        SceneInputFreshness.installClock { LocalDate.of(2026, 12, 29) }
        CalibrationAssembly.resetForTest()
        BaopuRuntime.currentRoleId = null
        DefaultSceneInputs.detach()
        ThermoP2SceneWiring.detach()
        LegacySwitch.resetRealSevenEnabled()
        WorldSimRuntime.resetForTest()
        ws = File(System.getProperty("java.io.tmpdir"), "zd1487-${UUID.randomUUID()}")
        ws.mkdirs()
        val ledger = File(ws, "ledger.jsonl")
        CalibrationAssembly.wire({ ws }, { ledger }, { work }, { role })
        roleDir().mkdirs()
        File(roleDir(), CardSheetTemplate.CARD_NAME).writeText(
            CardSheetTemplate.emptyCardJson(work, role), Charsets.UTF_8,
        )
        val facts = File(ws, "docs/facts")
        facts.mkdirs()
        val zonesFile = listOf(File("docs/facts/anatomy-zones.json"), File("../docs/facts/anatomy-zones.json"))
            .firstOrNull { it.isFile } ?: error("找不到 669 词表 docs/facts/anatomy-zones.json")
        zonesFile.copyTo(File(facts, "anatomy-zones.json"))
        // 真实 1369 读数卡：炎热＋偏湿，让 730 温湿档明显偏离静态体格档。
        File(roleDir(), PhysioCardSource.READING_NAME).writeText(
            """
            {"work":"$work","roleId":"$role",
             "ambientTemp":3,"humidity":2,"activity":2,
             "duration":1,"emotion":0,"individual":1,
             "source":"1487夹具·作者设定","asOf":"2026-12-29"}
            """.trimIndent(), Charsets.UTF_8,
        )
        File(roleDir(), SceneInputCardSource.READING_NAME).writeText(
            """
            {"work":"$work","roleId":"$role",
             "penile":{"state":"ERECT","zone":{"zoneId":"shaft","radius":3}},
             "prostate":{"sensation":"DEEP_PRESS","trigger":"EXTERNAL"},
             "source":"1487夹具·作者设定","asOf":"2026-12-29"}
            """.trimIndent(), Charsets.UTF_8,
        )
    }

    @After
    fun tearDown() {
        SceneInputFreshness.resetClock()
        CalibrationAssembly.resetForTest()
        BaopuRuntime.currentRoleId = null
        DefaultSceneInputs.detach()
        ThermoP2SceneWiring.detach()
        LegacySwitch.resetRealSevenEnabled()
        WorldSimRuntime.resetForTest()
        ws.deleteRecursively()
    }

    private fun roleDir(): File = File(ws, WorkScopePaths.roleDir(work, role))

    /** 真实 730 P2 读数：真实卡 → WorldSimSceneSource.scene() → WorldModel.simulate → 终态 ThermoReading。 */
    private fun real730(): ThermoReading {
        LegacySwitch.setRealSevenEnabled(true)
        val input = requireNotNull(WorldSimSceneSource.scene()) { "真源齐须产默认场景" }
        val run = WorldModel.simulate(input.initial, input.beats)
        require(run is SimRun.Done) { "期望推演走完，得：$run" }
        return requireNotNull(run.state.thermo) { "730 P2 真跑必须产出 ThermoReading" }
    }

    private fun queryOf(
        thermo: ThermoReading?,
        body: com.example.zhengdao.baopu.state.form.BodyState = FormFixtures.state(),
    ): ZoneStateQuery = ZoneStateQuery.of(
        body = body,
        anatomy = FormFixtures.anatomy,
        zones = FormFixtures.zones,
        environment = Environment(0.0, 0.0),
        thermo = thermo,
        impact = null,
        prepuce = null,
    )

    /** 730 五维区级档的最高档（独立期望，不调生产实现）。 */
    private fun expectedDynamic(zone: ZoneState): Int = listOfNotNull(
        zone.shape.rugosity,
        zone.surface.wetFilm,
        zone.surface.colorShift,
        zone.surface.vesselVisible,
        zone.pose.hang,
    ).max()

    // ── R1：真实 730 读数 → 动态档 → 唯一读口 ─────────────────────────────

    @Test
    fun `R1_真实730读数驱动动态代理档_逐区等于730区级最高档_且与静态可区分`() {
        val thermo = real730()
        val zones = BrainFeedSource.zoneTiersFrom(FormFixtures.state(), FormFixtures.anatomy, FormFixtures.zones, thermo)
        assertEquals("十三区齐全", 13, zones.size)
        val query = queryOf(thermo)
        for (zone in FormFixtures.anatomy) {
            val st = query.getZoneState(zone.zoneId)
            val expected = expectedDynamic(st)
            val actual = zones.first { it.zoneId == zone.zoneId }.proxyTier
            assertEquals("区 ${zone.zoneId} 动态档＝730 区级最高档", expected, actual)
            assertEquals("经唯一读口 WorldModel.shadowProxyTier", WorldModel.shadowProxyTier(st), actual)
            assertEquals("SimStep 出口同值", SimStep.shadowProxyTier(st), actual)
            assertTrue("动态档域必须 0–3，收到 $actual", actual in 0..3)
            assertNotNull("730 真读数在场 ⇒ wetFilm 必须非空", st.surface.wetFilm)
        }
        val static = BrainFeedSource.zoneTiersFrom(FormFixtures.state(), FormFixtures.anatomy, FormFixtures.zones)
        assertNotEquals(
            "真实温湿读数下动态档必须与静态体格档可区分（证明不是照抄静态）",
            static.map { it.proxyTier },
            zones.map { it.proxyTier },
        )
    }

    @Test
    fun `R1_生产读口_worldThermo来自世界推演终态_ThermoReading经真实卡真跑`() {
        LegacySwitch.setRealSevenEnabled(true)
        WorldSimRuntime.install(scene = { WorldSimSceneSource.scene() })
        val lines = WorldSimRuntime.lines()
        assertTrue("世界推演必须出一行：$lines", lines.isNotEmpty())
        val terminal = requireNotNull(WorldSimRuntime.lastTerminalState()) { "真走完须有终态" }
        val thermo = requireNotNull(terminal.thermo) { "730 真跑终态须带 ThermoReading" }
        assertEquals("生产读口取的就是终态 thermo", thermo, BrainFeedSource.worldThermo())
        val zones = BrainFeedSource.zoneTiersFrom(
            FormFixtures.state(), FormFixtures.anatomy, FormFixtures.zones, BrainFeedSource.worldThermo(),
        )
        assertTrue("动态档必须生效且域 0..3", zones.all { it.proxyTier in 0..3 })
        assertEquals("十三区", 13, zones.size)
    }

    @Test
    fun `R1_生产调用链_TriggerWiring到WorldModel门面到ShadowFeed代理档`() {
        val anchors = listOf(
            feedSrc to "runCatching { WorldSimRuntime.lastTerminalState()?.thermo }.getOrNull()",
            feedSrc to "zoneTiersFrom(body, anatomy, zones, worldThermo())",
            feedSrc to "WorldModel.shadowProxyTier(query.getZoneState(zone.zoneId))",
            shadowSrc to "fun fromZone(zone: ZoneState): Int? = dynamicOf(zone) ?: staticOf(zone)",
            shadowSrc to "const val SOURCE = \"731.ZoneState.shape.radius\"",
            facadeSrc to "fun shadowProxyTier(zone: ZoneState): Int? = SimStep.shadowProxyTier(zone)",
        )
        anchors.forEach { (rel, anchor) ->
            assertEquals("锚 $rel｜$anchor", emptyList<String>(), ContentAnchor.violationsOf(rel, anchor))
        }
        val feedCode = SrcRoots.find(feedSrc).readText()
        assertTrue("给源必须有生产构造点 ShadowFeed(", "ShadowFeed(" in feedCode)
    }

    // ── R2：动态优先 / 静态回退 / 缺源 absent ─────────────────────────────

    @Test
    fun `R2_动态优先_静态档更高时仍取动态档`() {
        val highTurgor = FormFixtures.state(FormFixtures.spec(genital = GenitalInput(turgorGrade = 4)))
        val thermo = real730()
        val dynamic = BrainFeedSource.zoneTiersFrom(highTurgor, FormFixtures.anatomy, FormFixtures.zones, thermo)
        val static = BrainFeedSource.zoneTiersFrom(highTurgor, FormFixtures.anatomy, FormFixtures.zones)
        val query = queryOf(thermo, highTurgor)
        var overridden = 0
        for (zone in FormFixtures.anatomy) {
            val st = query.getZoneState(zone.zoneId)
            val dyn = dynamic.first { it.zoneId == zone.zoneId }.proxyTier
            val sta = static.first { it.zoneId == zone.zoneId }.proxyTier
            assertEquals("动态有效时读口返回动态档（不取静态）", expectedDynamic(st), dyn)
            if (sta > dyn) overridden++
        }
        assertTrue("至少一区静态档高于动态档且仍返回动态档（动态真优先）", overridden > 0)
    }

    @Test
    fun `R2_无动态源回退静态_静态也缺则absent不补零`() {
        val missing = queryOf(null).getZoneState("glans").let { base ->
            base.copy(
                shape = base.shape.copy(radius = null),
                evidence = base.evidence.map {
                    if (it.dim == "shape.radius") {
                        com.example.zhengdao.baopu.state.zone.ZoneEvidence(
                            "shape.radius", "单测夹具", "缺档",
                            com.example.zhengdao.baopu.state.zone.Absent(reason = "单测缺档"),
                        )
                    } else {
                        it
                    }
                },
            )
        }
        assertNull("无动态源且静态缺档 ⇒ 代理档必须 null（不补 0/2 档）", ProxyTierProducer.fromZone(missing))
        assertNull(WorldModel.shadowProxyTier(missing))
        assertNull(SimStep.shadowProxyTier(missing))
        // 无动态源（thermo=null）但静态在 ⇒ 逐值等于 969 静态 shape.radius
        val q = queryOf(null)
        for (zone in FormFixtures.anatomy) {
            val st = q.getZoneState(zone.zoneId)
            assertEquals("无源回退静态 ${zone.zoneId}", st.shape.radius, ProxyTierProducer.fromZone(st))
        }
    }

    @Test
    fun `R2_无730读数时十三区不读动态_旧静态逐值不变`() {
        val before = queryOf(null)
        val expected = FormFixtures.anatomy.map { before.getZoneState(it.zoneId).shape.radius }
        val actual = BrainFeedSource.zoneTiersFrom(FormFixtures.state(), FormFixtures.anatomy, FormFixtures.zones)
            .map { it.proxyTier }
        assertEquals("缺省 thermo=null 与 969 静态 shape.radius 逐值一致", expected, actual)
    }

    @Test
    fun `R2_纯函数_动态档范围0到3_全缺与越界返回null`() {
        assertNull(ProxyTierProducer.dynamicTierOf(null, null, null, null, null))
        assertEquals(2, ProxyTierProducer.dynamicTierOf(1, 2, null, null, null))
        assertEquals(3, ProxyTierProducer.dynamicTierOf(null, null, null, null, 3))
        assertEquals(0, ProxyTierProducer.dynamicTierOf(0, null, null, null, null))
        assertNull("任一在场档越界（9）⇒ 无效 null", ProxyTierProducer.dynamicTierOf(9, 1, null, null, null))
        assertNull("负档 ⇒ 无效 null", ProxyTierProducer.dynamicTierOf(null, null, -1, null, null))
    }

    @Test
    fun `R2_动态读数无效或读失败_回退静态档_不抛不缺行`() {
        val bad = real730().copy(rugosity = 9)
        val zones = BrainFeedSource.zoneTiersFrom(FormFixtures.state(), FormFixtures.anatomy, FormFixtures.zones, bad)
        val static = BrainFeedSource.zoneTiersFrom(FormFixtures.state(), FormFixtures.anatomy, FormFixtures.zones)
        assertEquals("越界读数被 731 拒收 ⇒ 整批回退静态、不缺行", static, zones)
        assertEquals(13, zones.size)
    }

    @Test
    fun `R2_重复调用确定性_同输入同输出`() {
        val thermo = real730()
        val once = BrainFeedSource.zoneTiersFrom(FormFixtures.state(), FormFixtures.anatomy, FormFixtures.zones, thermo)
        val twice = BrainFeedSource.zoneTiersFrom(FormFixtures.state(), FormFixtures.anatomy, FormFixtures.zones, thermo)
        assertEquals("同输入两次调用逐值一致", once, twice)
    }

    // ── R3：默认关零副作用 / 1440 feed 语义不动 ─────────────────────────────

    @Test
    fun `R3_P2默认关_无动态源_动态不生效且静态逐值不变`() {
        LegacySwitch.resetRealSevenEnabled()
        WorldSimRuntime.install(scene = { WorldSimSceneSource.scene() })
        WorldSimRuntime.lines()
        val terminal = WorldSimRuntime.lastTerminalState()
        assertTrue("P2 默认关时世界推演照旧走完（终态在）", terminal != null)
        assertNull("P2 默认关 ⇒ 730 段 SKIPPED ⇒ 终态 thermo 为 null", terminal!!.thermo)
        assertNull("生产读口 = null（缺源）", BrainFeedSource.worldThermo())
        val zones = BrainFeedSource.zoneTiersFrom(FormFixtures.state(), FormFixtures.anatomy, FormFixtures.zones)
        val static = queryOf(null).let { q ->
            FormFixtures.anatomy.map { q.getZoneState(it.zoneId).shape.radius }
        }
        assertEquals("无动态源时逐值等于 969 静态档", static, zones.map { it.proxyTier })
    }

    @Test
    fun `R3_1440 feed 字段语义不动_仅代理档一维随动态源变化`() {
        val thermo = real730()
        val zones = BrainFeedSource.zoneTiersFrom(FormFixtures.state(), FormFixtures.anatomy, FormFixtures.zones, thermo)
        val feeds = BrainFeedSource.feedsFrom(BrainRoundReading(round = 9, elapsedMs = 3300, driveTier = 2, zones = zones))
        assertEquals(13, feeds.size)
        assertTrue("轮次/刺激档/时长逐字搬运", feeds.all {
            it.proxyTier in 0..3 && it.stimulusTier == 2 && it.elapsedMs == 3300L
        })
        assertEquals("ShadowFeed.proxyTier 就是动态代理档", zones.map { it.proxyTier }, feeds.map { it.proxyTier })
        // 空的物类读数 ⇒ 空表（旧语义）
        assertEquals(
            emptyList<ShadowFeed>(),
            BrainFeedSource.feedsFrom(BrainRoundReading(1, 0, 0, emptyList())),
        )
    }

    @Test
    fun `R3_默认关_开关不开时不取任何给源`() {
        var called = 0
        val wrote = com.example.zhengdao.baopu.inspect.ShadowWiring.onRunSettled<ShadowFeed>(
            enabledProvider = { false },
            root = { called++; error("关着不许取账根") },
            round = { called++; error("关着不许取轮次") },
            feeds = { called++; error("关着不许取物类") },
            run = { _, _, _ -> error("关着不许落账") },
        )
        assertEquals(0, wrote)
        assertEquals(0, called)
    }
}

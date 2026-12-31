// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十八批 P2 · 834 快照／场景输入 → 真实七机制 → ThermoContract → 世界推演消费方
// 端到端生产接线测试（真实 CalibrationAssembly 缝 + WorldModel.simulate + SimStep.stageThermo）。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.calibration.CalibrationAssembly
import com.example.zhengdao.baopu.calibration.PhysioCardSource
import com.example.zhengdao.baopu.calibration.PhysioScene
import com.example.zhengdao.baopu.calibration.SceneInputCardSource
import com.example.zhengdao.baopu.calibration.SceneInputFreshness
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.environment.EnvironmentSolver
import com.example.zhengdao.baopu.state.impact.ForceKind
import com.example.zhengdao.baopu.state.impact.ImpactSite
import com.example.zhengdao.baopu.state.physiology.ActivityBand
import com.example.zhengdao.baopu.state.physiology.AmbientTempBand
import com.example.zhengdao.baopu.state.physiology.DurationBand
import com.example.zhengdao.baopu.state.physiology.EmotionBand
import com.example.zhengdao.baopu.state.physiology.HumidityBand
import com.example.zhengdao.baopu.state.physiology.IndividualBand
import com.example.zhengdao.baopu.state.physiology.PhysioInputs
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.ForceHit
import com.example.zhengdao.baopu.state.simulate.SimDim
import com.example.zhengdao.baopu.state.simulate.SimRenderer
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.simulate.StageStatus
import com.example.zhengdao.baopu.state.snapshot.SnapshotSlot
import com.example.zhengdao.baopu.state.snapshot.SnapshotSpec
import com.example.zhengdao.baopu.state.thermo.LegacySwitch
import com.example.zhengdao.baopu.state.thermo.MechanismIds
import com.example.zhengdao.baopu.state.thermo.RealThermoInputs
import com.example.zhengdao.baopu.state.thermo.ThermoContract
import com.example.zhengdao.baopu.state.thermo.ThermoModelConfig
import com.example.zhengdao.baopu.state.thermo.ThermoPath
import com.example.zhengdao.baopu.state.thermo.WindBand
import com.example.zhengdao.baopu.state.thermo.runRealSeven
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.worldmodel.DefaultSceneInputs
import com.example.zhengdao.baopu.worldmodel.ThermoP2SceneWiring
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.baopu.worldmodel.WorldSimSceneSource
import java.io.File
import java.time.LocalDate
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class ThermoP2Wiring1518Test {

    private val work = "测试作品"
    private val role = "男主甲"
    private lateinit var ws: File
    private val physio = PhysioScene(
        PhysioInputs(
            ambientTemp = AmbientTempBand.HOT,
            humidity = HumidityBand.COMFORT,
            activity = ActivityBand.MODERATE,
            duration = DurationBand.SHORT,
            emotion = EmotionBand.CALM,
            individual = IndividualBand.TYPICAL,
        ),
        source = "1518夹具·作者设定",
        asOf = "2026-12-29",
    )

    @Before
    fun setUp() {
        // 1480：夹具 asOf=2026-12-29 的有效期基准日（pin 时钟，避免墙钟漂移）。
        SceneInputFreshness.installClock { LocalDate.of(2026, 12, 29) }
        CalibrationAssembly.resetForTest()
        BaopuRuntime.currentRoleId = null
        DefaultSceneInputs.detach()
        ThermoP2SceneWiring.detach()
        LegacySwitch.resetRealSevenEnabled()
        ws = File(System.getProperty("java.io.tmpdir"), "zd1518-${UUID.randomUUID()}")
        ws.mkdirs()
        val ledger = File(ws, "ledger.jsonl")
        CalibrationAssembly.wire({ ws }, { ledger }, { work }, { role })
        roleDir().mkdirs()
        File(roleDir(), CardSheetTemplate.CARD_NAME).writeText(
            CardSheetTemplate.emptyCardJson(work, role), Charsets.UTF_8,
        )
        val facts = File(ws, "docs/facts")
        facts.mkdirs()
        val zones = listOf(File("docs/facts/anatomy-zones.json"), File("../docs/facts/anatomy-zones.json"))
            .firstOrNull { it.isFile } ?: error("找不到 669 词表")
        zones.copyTo(File(facts, "anatomy-zones.json"))
        File(roleDir(), PhysioCardSource.READING_NAME).writeText(
            """
            {"work":"$work","roleId":"$role",
             "ambientTemp":3,"humidity":1,"activity":2,
             "duration":1,"emotion":0,"individual":1,
             "source":"1518夹具·作者设定","asOf":"2026-12-29"}
            """.trimIndent(), Charsets.UTF_8,
        )
        File(roleDir(), SceneInputCardSource.READING_NAME).writeText(
            """
            {"work":"$work","roleId":"$role",
             "penile":{"state":"ERECT","zone":{"zoneId":"shaft","radius":3}},
             "prostate":{"sensation":"DEEP_PRESS","trigger":"EXTERNAL"},
             "source":"1518夹具·作者设定","asOf":"2026-12-29"}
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
        ws.deleteRecursively()
    }

    private fun roleDir(): File = File(ws, WorkScopePaths.roleDir(work, role))

    private fun doneOf(run: SimRun): SimRun.Done {
        require(run is SimRun.Done) { "期望走完，得：$run" }
        return run
    }

    private fun bytesOf(done: SimRun.Done): ByteArray =
        (SimRenderer.renderState(done.state) +
            done.trace.steps.joinToString("\n") { s -> s.stages.joinToString("\n") { it.line() } })
            .toByteArray()

    private fun windEnvironment() = EnvironmentSolver.solve(
        latitudeDeg = 30.0,
        dayOfYear = 100,
        trueSolarTimeH = 12.0,
        beaufort = 6,
        windDirDeg = 0.0,
        tempC = 26.0,
        rhPct = 40.0,
        activity = 2,
        sandMoistureGrade = 0,
    )

    private fun p2Of(temp: AmbientTempBand, hum: HumidityBand): RealThermoInputs =
        ThermoP2SceneWiring.realInputsOf(
            snapshot = null,
            physio = PhysioScene(
                PhysioInputs(
                    ambientTemp = temp,
                    humidity = hum,
                    activity = ActivityBand.MODERATE,
                    duration = DurationBand.SHORT,
                    emotion = EmotionBand.CALM,
                    individual = IndividualBand.TYPICAL,
                ),
                source = "1518夹具·批次跨拍来源",
                asOf = "2026-12-29",
            ),
            hits = emptyList(),
            reading = null,
            priorTurgor = null,
        )

    // ── W1：834 快照 → M5 真实风 → ThermoContract P2 → SimStep 真落档 ──────

    @Test
    fun `W1_834快照输入到M5真实风到P2契约到SimStep真落档`() {
        val env = windEnvironment()
        assertEquals("657 蒲福 6 级⇒有风", "有风", env.wind.feels)
        ThermoP2SceneWiring.install { env }
        val input = requireNotNull(WorldSimSceneSource.scene()) { "真源齐须产默认场景" }
        val snapshot = requireNotNull(input.initial.snapshot) { "834 快照须作为起点真实带入" }
        val windCell = snapshot.sections.first { it.id == SnapshotSpec.SEC_ENVIRONMENT }
            .fields.first { it.id == "environment.wind.feels" }
        assertEquals("834 环境段风格 Given", "有风", (windCell.slot as SnapshotSlot.Given).text)

        val beat = input.beats.single()
        val real = requireNotNull(beat.thermoP2) { "默认场景一拍须带真实七机制输入" }
        assertEquals("风档来自 834/657", WindBand.WINDY, (real.wind as com.example.zhengdao.baopu.state.thermo.Present<WindBand>).value)
        assertEquals("温度来自 1369 ambientTemp", com.example.zhengdao.baopu.state.thermo.ThermalBand.HOT,
            (real.thermal as com.example.zhengdao.baopu.state.thermo.Present<com.example.zhengdao.baopu.state.thermo.ThermalBand>).value)

        LegacySwitch.setRealSevenEnabled(true)
        val run = ThermoContract.runRealSeven(real)
        assertEquals(ThermoPath.REAL_SEVEN, run.path)
        assertTrue("M5 干风真实贡献在场",
            requireNotNull(run.snapshot).contributions.any { it.mechanismId == MechanismIds.M5_DRY_WIND })
        assertEquals(ThermoModelConfig.P2_MODEL_VERSION, requireNotNull(run.snapshot).modelVersion)

        val done = doneOf(WorldModel.simulate(input.initial, input.beats))
        val stage = done.trace.steps.single().stages.first { it.part == "730 温湿提睾" }
        assertEquals("生产消费方真跑", StageStatus.RAN, stage.status)
        assertTrue("trace 钉住 P2 真实七机制", stage.note.contains("P2真实七机制"))
        assertTrue("真落湿膜/皱缩维", stage.wrote.any { it.dim == SimDim.SURFACE_WET_FILM })
        assertNotNull("世界状态真写入", done.state.level(SimDim.SURFACE_WET_FILM))
    }

    // ── W2：开关关闭逐字节相同 vs 打开有差异 ──────────────────────────────

    @Test
    fun `W2_默认关闭逐字节旧路径_打开才切真实七机制`() {
        ThermoP2SceneWiring.install { windEnvironment() }
        val input = requireNotNull(WorldSimSceneSource.scene())
        val off = doneOf(WorldModel.simulate(input.initial, input.beats))
        val offNoP2 = doneOf(WorldModel.simulate(input.initial, listOf(input.beats.single().copy(thermoP2 = null))))
        assertArrayEquals("P2 关时与旧路径逐字节同一", bytesOf(off), bytesOf(offNoP2))
        assertEquals("P2 关时 730 段仍 SKIPPED",
            StageStatus.SKIPPED, off.trace.steps.single().stages.first { it.part == "730 温湿提睾" }.status)

        LegacySwitch.setRealSevenEnabled(true)
        val on = doneOf(WorldModel.simulate(input.initial, input.beats))
        assertEquals("P2 开时 730 段 RAN",
            StageStatus.RAN, on.trace.steps.single().stages.first { it.part == "730 温湿提睾" }.status)
        assertFalse("P2 开时输出与旧路径可分辨", bytesOf(on).contentEquals(bytesOf(off)))
    }

    // ── W3：727 触碰到 M1、1468 半径＋上拍基线到 M7 ────────────────────────

    @Test
    fun `W3_727真实受力触发M1_1468半径与上一拍基线触发M7`() {
        val reading = DefaultSceneInputs.readingProvider?.invoke()?.takeIf { it.usable }
        val hit = ForceHit(ForceKind.FRICTION, ImpactSite.SCROTUM)
        val real = ThermoP2SceneWiring.realInputsOf(
            snapshot = ThermoP2SceneWiring.snapshotOf(physio),
            physio = physio,
            hits = listOf(hit),
            reading = reading,
            priorTurgor = 1,
        )
        val with = ThermoContract.runRealSeven(real)
        val ids = requireNotNull(with.snapshot).contributions.map { it.mechanismId }.toSet()
        assertTrue("M1 触碰触发真实贡献", ids.contains(MechanismIds.M1_REFLEX))
        assertTrue("M7 半径 3 > 上拍 1 ⇒ UP 真实贡献", ids.contains(MechanismIds.M7_TURGOR))

        val without = ThermoP2SceneWiring.realInputsOf(
            snapshot = ThermoP2SceneWiring.snapshotOf(physio),
            physio = physio,
            hits = emptyList(),
            reading = reading,
            priorTurgor = null,
        )
        val none = ThermoContract.runRealSeven(without)
        val noneIds = requireNotNull(none.snapshot).contributions.map { it.mechanismId }.toSet()
        assertFalse("无 727 触碰不得伪造 M1", noneIds.contains(MechanismIds.M1_REFLEX))
        assertFalse("无上拍基线不得伪造 M7", noneIds.contains(MechanismIds.M7_TURGOR))
        assertTrue("M7 缺基线进 missingInputs", requireNotNull(none.snapshot).missingInputs.isNotEmpty())
        assertTrue("缺源不回 fixture", requireNotNull(none.snapshot).contributions.none { it.mechanismId.startsWith("fixture-") })
    }

    // ── W4：生产默认缺源诚实 Unknown，不回 fixture ────────────────────────

    @Test
    fun `W4_生产缺源如实Unknown_不把沙含水当介质_不回fixture`() {
        ThermoP2SceneWiring.detach()
        val input = requireNotNull(WorldSimSceneSource.scene())
        val real = requireNotNull(input.beats.single().thermoP2)
        assertEquals("无 657 环境源时风 Unknown",
            com.example.zhengdao.baopu.state.thermo.Unknown::class, real.wind::class)
        assertEquals("生产无 medium 读数不得把沙含水写成接触沙",
            com.example.zhengdao.baopu.state.thermo.Unknown::class, real.medium::class)
        assertEquals("无 727 触碰＝本拍未触发（NotApplicable）",
            com.example.zhengdao.baopu.state.thermo.NotApplicable::class, real.trigger::class)
        val run = ThermoContract.runRealSeven(real)
        val snap = requireNotNull(run.snapshot)
        assertTrue("缺源留痕", snap.missingInputs.containsAll(listOf("wind", "medium", "turgor")))
        assertTrue("真实温度/湿度机制仍在", snap.contributions.any { it.mechanismId == MechanismIds.M2_COLD || it.mechanismId == MechanismIds.M3_HEAT })
        assertNull("无 fixture 贡献", snap.contributions.firstOrNull { it.mechanismId.startsWith("fixture-") })
        assertTrue("缺源置信度下降", snap.confidence.level < com.example.zhengdao.baopu.state.thermo.Confidence.HIGH.level)
    }

    // ── W5：P2 演化状态跨拍延续，缺源拍不清零，有上拍后 DOWN 可落档 ────────────

    @Test
    fun `W5_P2跨拍状态随SceneState延续_缺源拍不清零_有上拍后冷机制可降档`() {
        LegacySwitch.setRealSevenEnabled(true)
        val base = requireNotNull(WorldSimSceneSource.scene()).beats.single()
        val hotBeat = base.copy(thermoP2 = p2Of(AmbientTempBand.HOT, HumidityBand.HUMID))
        val unknownBeat = base.copy(thermoP2 = RealThermoInputs.allUnknown("1518 缺源拍"))
        val coolBeat = base.copy(thermoP2 = p2Of(AmbientTempBand.COOL, HumidityBand.DRY))

        val one = doneOf(WorldModel.simulate(SceneState.start(), listOf(hotBeat)))
        assertEquals("热拍体积须升到 1 档", 1, one.state.level(SimDim.THERMO_VOLUME))
        val two = doneOf(WorldModel.simulate(SceneState.start(), listOf(hotBeat, unknownBeat)))
        assertEquals("缺源拍沿用上一拍 P2 档位，不得清零", 1, two.state.level(SimDim.THERMO_VOLUME))
        assertEquals("跨拍演化步数须累计到第 2 拍", 2, two.state.thermoP2State?.step)

        val three = doneOf(WorldModel.simulate(SceneState.start(), listOf(hotBeat, unknownBeat, coolBeat)))
        assertEquals("有上拍正档后冷机制可把体积降到 0 档", 0, three.state.level(SimDim.THERMO_VOLUME))
        assertEquals("跨拍状态随 SceneState 传递到第 3 拍", 3, three.state.thermoP2State?.step)
    }
}

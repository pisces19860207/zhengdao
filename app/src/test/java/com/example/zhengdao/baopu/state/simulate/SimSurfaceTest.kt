// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百五十七批 · 5 条判据的测试：R1 位置／R2 只搬不算／R3 只读数不进推进／
// R4 确定性可回放／R5 冲突照报／R6 缺件记 absent／R8 步数上限写明。
//
// 夹具 F1–F5 都落在这里：
//   F1 调度表里没有这一步 ⇒ 红（[R1] 顺序断言）；
//   F2 自己算气味/伤情（没调 827/728）⇒ 红（[R2] 与组件结果逐档比对 ＋ 源码断言见 SimSurfaceSourceAssertTest）；
//   F3 把包皮冠沟/体毛轴当推进用了 ⇒ 红（[R3] 源码断言禁 import 并检查维度表无主）；
//   F4 同输入两次 trace 不一致 ⇒ 红（[F4] 逐字节 ＋ 回放）；
//   F5 与 727/728 矛盾静默取一 ⇒ 红（[F5] 必须 SIM-CONFLICT）。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.environment.EnvironmentSolver
import com.example.zhengdao.baopu.state.garment.GarmentLockSegment
import com.example.zhengdao.baopu.state.garment.GarmentLockSnapshot
import com.example.zhengdao.baopu.state.garment.PantsState
import com.example.zhengdao.baopu.state.garment.UndressedTier
import com.example.zhengdao.baopu.state.geometry.applied.ColorTier
import com.example.zhengdao.baopu.state.geometry.applied.ElasticLimitTier
import com.example.zhengdao.baopu.state.geometry.applied.EntryCell
import com.example.zhengdao.baopu.state.geometry.applied.EntryDepth
import com.example.zhengdao.baopu.state.geometry.applied.EntryParams
import com.example.zhengdao.baopu.state.geometry.applied.EntryScenario
import com.example.zhengdao.baopu.state.geometry.applied.EntrySegment
import com.example.zhengdao.baopu.state.geometry.applied.EntryTarget
import com.example.zhengdao.baopu.state.geometry.applied.GlossTier
import com.example.zhengdao.baopu.state.geometry.applied.IncarcerationInput
import com.example.zhengdao.baopu.state.geometry.applied.IncarcSigns
import com.example.zhengdao.baopu.state.geometry.applied.ReboundTier
import com.example.zhengdao.baopu.state.geometry.applied.SwellTier
import com.example.zhengdao.baopu.state.geometry.applied.TensionTier
import com.example.zhengdao.baopu.state.geometry.applied.TimingTier
import com.example.zhengdao.baopu.state.geometry.applied.Transition
import com.example.zhengdao.baopu.state.geometry.applied.VeinDim
import com.example.zhengdao.baopu.state.geometry.applied.VeinProminenceTier
import com.example.zhengdao.baopu.state.geometry.applied.VeinState
import com.example.zhengdao.baopu.state.geometry.applied.VenousReturn
import com.example.zhengdao.baopu.state.geometry.applied.BehaviorKind
import com.example.zhengdao.baopu.state.geometry.applied.BendRadiusTier
import com.example.zhengdao.baopu.state.geometry.applied.ChannelPath
import com.example.zhengdao.baopu.state.geometry.applied.CompressibilityTier
import com.example.zhengdao.baopu.state.geometry.applied.ErectStateTier
import com.example.zhengdao.baopu.state.geometry.applied.ExpansionTier
import com.example.zhengdao.baopu.state.geometry.applied.FoldabilityTier
import com.example.zhengdao.baopu.state.geometry.applied.MaterialForm
import com.example.zhengdao.baopu.state.geometry.applied.MediaKind
import com.example.zhengdao.baopu.state.geometry.applied.ParticleTier
import com.example.zhengdao.baopu.state.geometry.applied.ViscosityTier
import com.example.zhengdao.baopu.state.hygiene.Absent
import com.example.zhengdao.baopu.state.hygiene.ClothingBreathability
import com.example.zhengdao.baopu.state.hygiene.HygieneContext
import com.example.zhengdao.baopu.state.hygiene.HygieneDeriver
import com.example.zhengdao.baopu.state.hygiene.HygieneDriver
import com.example.zhengdao.baopu.state.hygiene.HygieneHabit
import com.example.zhengdao.baopu.state.hygiene.HygieneState
import com.example.zhengdao.baopu.state.hygiene.LocalWash
import com.example.zhengdao.baopu.state.hygiene.SmegmaColor
import com.example.zhengdao.baopu.state.hygiene.SmegmaTier
import com.example.zhengdao.baopu.state.hygiene.SmellSlot
import com.example.zhengdao.baopu.state.hygiene.SweatAmount
import com.example.zhengdao.baopu.state.hygiene.WarmHumidTier
import com.example.zhengdao.baopu.state.hygiene.WashCondition
import com.example.zhengdao.baopu.state.hygiene.WashFrequency
import com.example.zhengdao.baopu.state.injury.ImpactLink
import com.example.zhengdao.baopu.state.injury.InjuryGrade
import com.example.zhengdao.baopu.state.injury.PainGrade
import com.example.zhengdao.baopu.state.injury.RecoveryModel
import com.example.zhengdao.baopu.state.physiology.ActivityBand
import com.example.zhengdao.baopu.state.physiology.AmbientTempBand
import com.example.zhengdao.baopu.state.physiology.DurationBand
import com.example.zhengdao.baopu.state.physiology.EmotionBand
import com.example.zhengdao.baopu.state.physiology.HumidityBand
import com.example.zhengdao.baopu.state.physiology.IndividualBand
import com.example.zhengdao.baopu.state.physiology.LightPhysiologySolver
import com.example.zhengdao.baopu.state.physiology.PhysioInputs
import com.example.zhengdao.baopu.state.prepuce.AreaLevel
import com.example.zhengdao.baopu.state.prepuce.Circumcision
import com.example.zhengdao.baopu.state.prepuce.RetractState
import com.example.zhengdao.baopu.state.smell.ClimateEvidence
import com.example.zhengdao.baopu.state.smell.OdorClaim
import com.example.zhengdao.baopu.state.smell.OdorPresence
import com.example.zhengdao.baopu.state.smell.OdorRegion
import com.example.zhengdao.baopu.state.smell.OdorSeason
import com.example.zhengdao.baopu.state.smell.OdorSource
import com.example.zhengdao.baopu.state.smell.OdorTemporal
import com.example.zhengdao.baopu.state.smell.OdorWord
import com.example.zhengdao.baopu.state.smell.SmellIntensityRef
import com.example.zhengdao.baopu.state.smell.Trend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SimSurfaceTest {

    // ── 夹具 ───────────────────────────────────────────────────────────

    private fun hotEnv() = EnvironmentSolver.solve(31.0, 200, 12.0, 0, 0.0, 32.0, 85.0, 3, 0)

    private fun odorClaim() = OdorClaim(
        odorPresent = OdorPresence.NOTICEABLE,
        odorSource = setOf(OdorSource.BODY_SWEAT),
        odorWord = setOf(OdorWord.SWEAT),
        odorRegion = setOf(OdorRegion.AXILLA),
        odorTemporal = OdorTemporal.DAYS_UNWASHED,
        odorSeasonal = OdorSeason.SUMMER_HOT,
        climateEvidence = ClimateEvidence(env657 = hotEnv()),
        odorClimateTrend = Trend.UP,
    )

    private fun hygieneBeat(
        smegmaTier: SmegmaTier = SmegmaTier.OBVIOUS,
        cleaningFreq: WashFrequency = WashFrequency.EVERY_FEW_DAYS,
    ): HygieneBeat {
        val state = HygieneState(
            smegmaTier = smegmaTier,
            cleaningFreq = cleaningFreq,
            retractability = RetractState.FULL,
            color = SmegmaColor.WHITE,
            hygieneHabit = HygieneHabit.MIDDLE,
            washCondition = WashCondition.AVAILABLE,
            bathFreq = WashFrequency.EVERY_OTHER_DAY,
            localWash = LocalWash(WashFrequency.DAILY, cleaningFreq),
            hygieneDriver = HygieneDriver.SELF,
        )
        val context = HygieneContext(
            coverage = AreaLevel.OVER_HALF,
            circumcision = Circumcision.KEPT,
            warmHumid = WarmHumidTier.HOT_HUMID,
            sweat = SweatAmount.MODERATE,
            breathability = ClothingBreathability.MIDDLE,
            afterExercise = true,
        )
        return HygieneBeat(state, context)
    }

    private fun physioBeat() = PhysioInputs(
        ambientTemp = AmbientTempBand.WARM,
        humidity = HumidityBand.HUMID,
        activity = ActivityBand.MODERATE,
        duration = DurationBand.MEDIUM,
        emotion = EmotionBand.AROUSED,
        individual = IndividualBand.HIGH,
    )

    private fun garmentBeat(
        closing: GarmentLockSnapshot = GarmentLockSnapshot(),
        tier: UndressedTier = UndressedTier.DRESSED,
        previous: GarmentLockSnapshot? = null,
        opening: GarmentLockSnapshot? = null,
        text: String = "",
        id: String = "s1",
    ) = GarmentLockSegment(id = id, text = text, opening = opening, previous = previous, closing = closing, declaredTier = tier)

    private fun baseParams(): EntryParams {
        val scenario = EntryScenario(
            media = MediaKind.SOFT,
            form = MaterialForm.ELASTIC_FORM,
            behavior = BehaviorKind.ENTER,
            compressibility = CompressibilityTier.COMPRESSIBLE,
            elasticLimit = ElasticLimitTier.LOW,
            foldability = FoldabilityTier.FOLDABLE,
            rebound = ReboundTier.FULL,
            viscosity = ViscosityTier.THIN,
            particle = ParticleTier.NONE,
            expansion = ExpansionTier.NONE,
            bendRadius = BendRadiusTier.SMALL_BEND,
            channelPath = ChannelPath.STRAIGHT,
            erectState = ErectStateTier.FLACCID,
            thicknessTier = 1,
        )
        return EntryParams(scenario, EntryCell(EntrySegment.APEX, EntryTarget.APERTURE, EntryDepth.FULL))
    }

    private fun incarcInput(prominence: VeinProminenceTier = VeinProminenceTier.OBVIOUS): IncarcerationInput {
        val vein = VeinState(
            dims = mapOf(
                VeinDim.VISIBLE to if (prominence == VeinProminenceTier.HIDDEN) 0 else 1,
                VeinDim.PROMINENCE to prominence.level.coerceAtMost(2),
                VeinDim.MOBILE to 0,
                VeinDim.PULSE to 0,
            ),
            prominence = prominence,
        )
        val signs = IncarcSigns(
            vein = vein,
            proximalSwell = SwellTier.OBVIOUS,
            distalSwell = SwellTier.MARKED,
            balanceBasis = null,
            skinTension = TensionTier.HIGH,
            gloss = GlossTier.SHEEN,
            color = ColorTier.CYANOTIC,
            timing = TimingTier.TEENS,
        )
        return IncarcerationInput(baseParams(), true, Transition.FLACCID_TO_ERECT, VenousReturn.OBSTRUCTED, signs)
    }

    private fun fullSurfaceTick() = SurfaceTick(
        odor = odorClaim(),
        hygiene = hygieneBeat(),
        injury = InjuryBeat(impactTier = 3, elapsedRounds = 0),
        garment = garmentBeat(),
        physiology = physioBeat(),
    )

    private fun stageOf(done: SimRun.Done, part: String = SURFACE_PART) =
        done.trace.steps.single().stages.first { it.part == part }

    // ── R1 调度表位置 ──────────────────────────────────────────────────

    @Test
    fun `R1_调度表有体表与整体状态推进_位于阴茎之后因果链之前`() {
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(penile = null, surface = SurfaceTick()))) as SimRun.Done
        val parts = done.trace.steps.single().stages.map { it.part }
        val at = parts.indexOf(SURFACE_PART)
        assertTrue("第⑥段必须在调度表里：$parts", at >= 0)
        assertEquals("紧跟阴茎状态之后", "810/926/731/734/1009 阴茎状态", parts[at - 1])
        assertEquals("紧挨因果链之前", "835 因果链", parts[at + 1])
        assertEquals("因果链后仍是跨场结转", "825 跨场结转", parts[at + 2])
        assertEquals("固定在第 7 行（0 起算 6）", 6, at)
        assertEquals("八段九行", 9, parts.size)
    }

    // ── R2 只搬组件结果，不自算 ─────────────────────────────────────────

    @Test
    fun `R2_883与827只调一次_强度槽引用同一次883派生`() {
        val hygiene = hygieneBeat()
        val derived = HygieneDeriver.derive(hygiene.state, hygiene.context)
        val given = derived.smellIntensity as SmellSlot.Given
        val claim = odorClaim().copy(smellIntensity = SmellIntensityRef(1))
        val done = SimEngine.advance(
            SceneState.start(),
            listOf(SimBeat(surface = SurfaceTick(odor = claim, hygiene = hygiene))),
        ) as SimRun.Done
        assertEquals(SimCodes.OK, done.trace.code)
        assertEquals(derived.smegmaTier.tier.level, done.state.level(SimDim.SMEGMA_TIER))
        assertEquals(hygiene.state.cleaningFreq.level, done.state.level(SimDim.CLEANING_FREQ))
        assertEquals(given.intensity.level, done.state.level(SimDim.SMELL_INTENSITY))
        assertEquals(OdorPresence.NOTICEABLE.level, done.state.level(SimDim.ODOR_PRESENCE))
        val text = SimRenderer.renderTrace(done.trace)
        assertTrue("827 读数必须带 883 引用的强度档", text.contains("引用883=档" + given.intensity.level))
    }

    @Test
    fun `R2_883气味槽absent时不落强度维_827仍照判但强度清空`() {
        val hygiene = hygieneBeat(smegmaTier = SmegmaTier.TRACE)
        val derived = HygieneDeriver.derive(hygiene.state, hygiene.context)
        assertTrue(derived.smellIntensity is Absent)
        val claim = odorClaim().copy(smellIntensity = SmellIntensityRef(2))
        val done = SimEngine.advance(
            SceneState.start(),
            listOf(SimBeat(surface = SurfaceTick(odor = claim, hygiene = hygiene))),
        ) as SimRun.Done
        assertEquals(SimCodes.OK, done.trace.code)
        assertNull("883 说气味槽 absent，本步不写强度维", done.state.level(SimDim.SMELL_INTENSITY))
        assertEquals(OdorPresence.NOTICEABLE.level, done.state.level(SimDim.ODOR_PRESENCE))
        assertTrue(SimRenderer.renderTrace(done.trace).contains("缺省(883未给)"))
    }

    @Test
    fun `R2_728伤情疼痛恢复逐档等于728自己的输出`() {
        for (tier in 0..4) {
            for (elapsed in listOf(0, 1, 7)) {
                val done = SimEngine.advance(
                    SceneState.start(),
                    listOf(SimBeat(surface = SurfaceTick(injury = InjuryBeat(tier, elapsed)))),
                ) as SimRun.Done
                assertEquals(SimCodes.OK, done.trace.code)
                assertEquals(InjuryGrade.of(ImpactLink.injuryStart(tier)).level, done.state.level(SimDim.INJURY))
                assertEquals(PainGrade.of(ImpactLink.painStart(tier)).level, done.state.level(SimDim.PAIN))
                val expectedRecovery = RecoveryModel.at(ImpactLink.recoveryStart(tier), elapsed)?.level ?: 0
                assertEquals("恢复档随轮次回落，回落后记 0 不卡旧档", expectedRecovery, done.state.level(SimDim.INJURY_RECOVERY))
            }
        }
    }

    @Test
    fun `R2_658四整体状态逐档等于658求解器_三液不落维`() {
        val inputs = physioBeat()
        val expected = LightPhysiologySolver.solve(inputs)
        val done = SimEngine.advance(
            SceneState.start(),
            listOf(SimBeat(surface = SurfaceTick(physiology = inputs))),
        ) as SimRun.Done
        assertEquals(SimCodes.OK, done.trace.code)
        assertEquals(expected.bodyTempShift.grade.level, done.state.level(SimDim.BODY_TEMP))
        assertEquals(expected.heartRateBand.grade.level, done.state.level(SimDim.HEART_RATE))
        assertEquals(expected.sweatLevel.grade.level, done.state.level(SimDim.SWEAT_LEVEL))
        assertEquals(expected.fatigue.grade.level, done.state.level(SimDim.FATIGUE))
        assertNull("体表液量归 780 第③步，658 三液分道只进读数", done.state.level(SimDim.FLUID_VOLUME))
        assertNull("体表黏度归 780 第③步", done.state.level(SimDim.FLUID_VISCOSITY))
        assertNull("体表液温归 780 第③步", done.state.level(SimDim.FLUID_TEMP))
        assertNull("体表湿归 780 第③步", done.state.level(SimDim.SKIN_WETNESS))
        assertTrue(SimRenderer.renderTrace(done.trace).contains("三液分道只进读数不落维"))
    }

    @Test
    fun `R2_929五件与汇总档来自929_跨段继承照账`() {
        val snap = GarmentLockSnapshot(pants = PantsState.HALF_KNEE)
        val beat = SimBeat(
            surface = SurfaceTick(
                garment = garmentBeat(
                    closing = snap, tier = UndressedTier.HALF, previous = snap, opening = null,
                ),
            ),
        )
        val done = SimEngine.advance(SceneState.start(), listOf(beat)) as SimRun.Done
        assertEquals(SimCodes.OK, done.trace.code)
        assertEquals(PantsState.HALF_KNEE.level, done.state.level(SimDim.GARMENT_PANTS))
        assertEquals(0, done.state.level(SimDim.GARMENT_TOP))
        assertEquals(0, done.state.level(SimDim.GARMENT_UNDERWEAR))
        assertEquals(0, done.state.level(SimDim.GARMENT_SOCKS))
        assertEquals(0, done.state.level(SimDim.GARMENT_SHOES))
        assertEquals(UndressedTier.HALF.level, done.state.level(SimDim.GARMENT_TIER))
    }

    @Test
    fun `R2_1072只在嵌顿路径触发时读_七档原样落维`() {
        val done = SimEngine.advance(
            SceneState.start(),
            listOf(SimBeat(surface = SurfaceTick(incarceration = incarcInput()))),
        ) as SimRun.Done
        assertEquals(SimCodes.OK, done.trace.code)
        assertEquals(1, done.state.level(SimDim.INCARC_FLIP))
        assertEquals(VeinProminenceTier.OBVIOUS.level, done.state.level(SimDim.INCARC_VEIN))
        assertEquals(SwellTier.OBVIOUS.level, done.state.level(SimDim.INCARC_SWELL_PROX))
        assertEquals(SwellTier.MARKED.level, done.state.level(SimDim.INCARC_SWELL_DISTAL))
        assertEquals(ColorTier.CYANOTIC.level, done.state.level(SimDim.INCARC_COLOR))
        assertEquals(1, done.state.level(SimDim.INCARC_TIMING))
        assertEquals(GlossTier.SHEEN.level, done.state.level(SimDim.INCARC_GLOSS))
        assertTrue(SimRenderer.renderTrace(done.trace).contains("[嵌顿]是"))
    }

    @Test
    fun `R2_1072判红整段收口_不落半截账`() {
        val bad = incarcInput(prominence = VeinProminenceTier.HIDDEN)
        val run = SimEngine.advance(SceneState.start(), listOf(SimBeat(surface = SurfaceTick(incarceration = bad))))
        assertTrue("1072 判红必须收口", run is SimRun.Refused)
        val stop = run as SimRun.Refused
        assertEquals(SimCodes.PART_RED, stop.code)
        val stage = stop.trace.steps.single().stages.first { it.part == SURFACE_PART }
        assertEquals(StageStatus.BLOCKED, stage.status)
        assertTrue("判红时一条 1072 维都不落", stop.trace.steps.single().wrote.none { it.dim.owner == "1072" })
    }

    // ── R3 1008/1010 只读数不推进（运行时边界） ─────────────────────────

    @Test
    fun `R3_本步维度表没有1008与1010业主`() {
        assertTrue(SimDim.entries.none { it.owner == "1008" || it.owner == "1010" })
        assertTrue(SimDim.entries.none { it.label.contains("1008") || it.label.contains("1010") })
    }

    // ── R4 确定性 / 可回放 ──────────────────────────────────────────────

    @Test
    fun `F4_同输入两次trace与state逐字节一致_回放折得回`() {
        val beat = SimBeat(surface = fullSurfaceTick())
        val a = SimEngine.advance(SceneState.start(), listOf(beat)) as SimRun.Done
        val b = SimEngine.advance(SceneState.start(), listOf(beat)) as SimRun.Done
        assertEquals(SimRenderer.renderTrace(a.trace), SimRenderer.renderTrace(b.trace))
        assertEquals(SimRenderer.renderState(a.state), SimRenderer.renderState(b.state))
        val folded = SimReplay.fold(a.trace, SceneState.start())
        assertEquals(SimRenderer.renderState(a.state), SimRenderer.renderState(folded))
    }

    // ── R5 冲突照报 ─────────────────────────────────────────────────────

    @Test
    fun `F5_728伤情与727矛盾_报冲突不静默取一`() {
        val beat = SimBeat(
            pose = SimScenarios.poseWithCompression(),
            surface = SurfaceTick(injury = InjuryBeat(impactTier = 4, elapsedRounds = 0)),
        )
        val run = SimEngine.advance(SceneState.start(), listOf(beat))
        assertTrue("必须整拍收口", run is SimRun.Refused)
        val stop = run as SimRun.Refused
        assertEquals(SimCodes.CONFLICT, stop.code)
        val conflict = stop.trace.conflicts.single()
        assertEquals(SimDim.INJURY, conflict.dim)
        assertEquals("727", conflict.first)
        assertEquals(2, conflict.firstLevel)
        assertEquals("728", conflict.second)
        assertEquals(3, conflict.secondLevel)
        val stage = stop.trace.steps.single().stages.first { it.part == SURFACE_PART }
        assertEquals("冲突由收口报，阶段本身是调过的", StageStatus.RAN, stage.status)
    }

    @Test
    fun `F5_728伤情与727同档_记一致不报冲突`() {
        val beat = SimBeat(
            pose = SimScenarios.poseWithCompression(),
            surface = SurfaceTick(injury = InjuryBeat(impactTier = 3, elapsedRounds = 0)),
        )
        val done = SimEngine.advance(SceneState.start(), listOf(beat)) as SimRun.Done
        assertEquals(SimCodes.OK, done.trace.code)
        assertEquals(0, done.trace.conflicts.size)
        assertEquals(2, done.state.level(SimDim.INJURY))
        assertTrue("同档写要记一致", done.trace.steps.single().agreements >= 1)
    }

    @Test
    fun `F5_730垂度与727压扁矛盾_带着体表步也照报`() {
        val beat = SimBeat(
            thermo = SimScenarios.thermoHot(),
            pose = SimScenarios.poseWithCompression(),
            surface = SurfaceTick(physiology = physioBeat()),
        )
        val run = SimEngine.advance(SceneState.start(), listOf(beat))
        assertTrue(run is SimRun.Refused)
        val stop = run as SimRun.Refused
        assertEquals(SimCodes.CONFLICT, stop.code)
        val conflict = stop.trace.conflicts.first { it.dim == SimDim.SHAPE_EXTENT }
        assertEquals("730", conflict.first)
        assertEquals("727", conflict.second)
    }

    @Test
    fun `R5_929防漂移判红_整段收口`() {
        val drift = garmentBeat(
            closing = GarmentLockSnapshot(),
            tier = UndressedTier.DRESSED,
            previous = GarmentLockSnapshot(pants = PantsState.HALF_KNEE),
            opening = GarmentLockSnapshot(),
            text = "",
            id = "drift",
        )
        val run = SimEngine.advance(SceneState.start(), listOf(SimBeat(surface = SurfaceTick(garment = drift))))
        assertTrue(run is SimRun.Refused)
        val stop = run as SimRun.Refused
        assertEquals(SimCodes.PART_RED, stop.code)
        val stage = stop.trace.steps.single().stages.first { it.part == SURFACE_PART }
        assertEquals(StageStatus.BLOCKED, stage.status)
        assertTrue(stage.note.contains("K4-NO-INHERIT"))
    }

    // ── R6 缺件记 absent，推演继续 ──────────────────────────────────────

    @Test
    fun `R6_五件全缺记五个pending_推演继续但不算调用`() {
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(surface = SurfaceTick()))) as SimRun.Done
        assertEquals(SimCodes.OK, done.trace.code)
        val stage = stageOf(done)
        assertEquals(StageStatus.ABSENT, stage.status)
        val text = stage.read + "｜" + stage.note
        listOf("827", "883", "728", "929", "658").forEach { part ->
            assertTrue("缺 $part 必须记 absent(pending:$part)：$text", text.contains("absent(pending:$part)"))
        }
        assertTrue("未走嵌顿路径不记缺件、记未触发：$text", text.contains("1072=未触发"))
        assertEquals("缺件不算调用", 0, done.trace.steps.single().calledCount())
    }

    @Test
    fun `R6_只给一件时其余四件记pending_已给的那件照推`() {
        val done = SimEngine.advance(
            SceneState.start(),
            listOf(SimBeat(surface = SurfaceTick(injury = InjuryBeat(impactTier = 3, elapsedRounds = 0)))),
        ) as SimRun.Done
        assertEquals(SimCodes.OK, done.trace.code)
        val stage = stageOf(done)
        assertEquals(StageStatus.RAN, stage.status)
        val text = stage.read + "｜" + stage.note
        listOf("827", "883", "929", "658").forEach { part ->
            assertTrue("缺 $part 必须记 pending", text.contains("absent(pending:$part)"))
        }
        assertTrue("已给的 728 必须真读", stage.read.contains("728="))
        assertEquals(2, done.state.level(SimDim.INJURY))
        assertNull(done.state.level(SimDim.ODOR_PRESENCE))
    }

    // ── R8 步数上限 ─────────────────────────────────────────────────────

    @Test
    fun `R8_拍数上限仍为6_阶段组增至8组9行`() {
        assertEquals("拍数上限沿用 730 同一读数", 6, SimClock.MAX_STEPS)
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(surface = SurfaceTick()))) as SimRun.Done
        assertEquals(9, done.trace.steps.single().stages.size)
    }

    // ── 真 trace 可读 ───────────────────────────────────────────────────

    @Test
    fun `全件一拍_九行里体表步读得到五件并落满新维`() {
        val done = SimEngine.advance(SceneState.start(), listOf(SimBeat(surface = fullSurfaceTick()))) as SimRun.Done
        assertEquals(SimCodes.OK, done.trace.code)
        val stage = stageOf(done)
        assertEquals(StageStatus.RAN, stage.status)
        listOf("883=", "827=", "728=", "929=", "658=", "1072=未触发").forEach { token ->
            assertTrue("读数缺 $token：${stage.read}", stage.read.contains(token))
        }
        assertNotNull(done.state.level(SimDim.ODOR_PRESENCE))
        assertNotNull(done.state.level(SimDim.SMEGMA_TIER))
        assertNotNull(done.state.level(SimDim.INJURY_RECOVERY))
        assertNotNull(done.state.level(SimDim.GARMENT_TIER))
        assertNotNull(done.state.level(SimDim.HEART_RATE))
    }

    companion object {
        private const val SURFACE_PART = "827/883/728/929/658/1072 体表与整体状态推进"
    }
}

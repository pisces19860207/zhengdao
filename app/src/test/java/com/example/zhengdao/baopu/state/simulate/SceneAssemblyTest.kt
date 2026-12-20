// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百三十七批 · 真实场景装配测试：
//   · R1 五条「场景数据 → 模型输入」装配入口（911／924／784／957／1419）各一组行为断言；
//   · 1419 真接线：SimBeat 真实读数 → EjaculationSource → SimStep ⑤ 段 trace note；WorldModel 门面可读；
//   · 缺输入 absent（不造默认档）；既有只读出口与判据原样保留（不把只读出口当动态消费）。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.activity.ACTIVITY_READ
import com.example.zhengdao.baopu.state.activity.ActivityFreq
import com.example.zhengdao.baopu.state.bodyparts.DensityTier
import com.example.zhengdao.baopu.state.bodyparts.MassTier
import com.example.zhengdao.baopu.state.bodyparts.PendulousLoad
import com.example.zhengdao.baopu.state.bodyparts.VolumeTier
import com.example.zhengdao.baopu.state.bodyparts.WeightMassChecks
import com.example.zhengdao.baopu.state.bodyparts.WeightMassInput
import com.example.zhengdao.baopu.state.climax.ClimaxChecks
import com.example.zhengdao.baopu.state.climax.ClimaxOutcome
import com.example.zhengdao.baopu.state.climax.Coercion
import com.example.zhengdao.baopu.state.climax.DistractionTension
import com.example.zhengdao.baopu.state.climax.EjacVariance
import com.example.zhengdao.baopu.state.climax.EvidenceSource
import com.example.zhengdao.baopu.state.climax.MentalPresence
import com.example.zhengdao.baopu.state.climax.PreferenceFit
import com.example.zhengdao.baopu.state.climax.RelationTrust
import com.example.zhengdao.baopu.state.ejaculation.ArousalGrade
import com.example.zhengdao.baopu.state.ejaculation.EjaculationChecks
import com.example.zhengdao.baopu.state.ejaculation.EmissionGrade
import com.example.zhengdao.baopu.state.ejaculation.ErectionScope
import com.example.zhengdao.baopu.state.ejaculation.ExpulsionGrade
import com.example.zhengdao.baopu.state.ejaculation.PlateauGrade
import com.example.zhengdao.baopu.state.ejaculation.RecoveryGrade
import com.example.zhengdao.baopu.state.erect.AfterglowCase
import com.example.zhengdao.baopu.state.erect.DeclineTier
import com.example.zhengdao.baopu.state.erect.DrynessTier
import com.example.zhengdao.baopu.state.erect.HardnessTier
import com.example.zhengdao.baopu.state.erect.NextDayAbility
import com.example.zhengdao.baopu.state.erect.NextDayLibido
import com.example.zhengdao.baopu.state.erect.NextDayTier
import com.example.zhengdao.baopu.state.erect.PressureAcheTier
import com.example.zhengdao.baopu.state.erect.RecoveryFactor
import com.example.zhengdao.baopu.state.erect.RecoveryTier
import com.example.zhengdao.baopu.state.erect.RefractoryTier
import com.example.zhengdao.baopu.state.erect.RoundCountTier
import com.example.zhengdao.baopu.state.erect.SafetyBoundary
import com.example.zhengdao.baopu.state.erect.SecondRoundTier
import com.example.zhengdao.baopu.state.erect.SexualDrive
import com.example.zhengdao.baopu.state.erect.StimulusTier
import com.example.zhengdao.baopu.state.physiology.ActivityBand
import com.example.zhengdao.baopu.state.physiology.AmbientTempBand
import com.example.zhengdao.baopu.state.physiology.DurationBand
import com.example.zhengdao.baopu.state.physiology.EmotionBand
import com.example.zhengdao.baopu.state.physiology.Fatigue
import com.example.zhengdao.baopu.state.physiology.HumidityBand
import com.example.zhengdao.baopu.state.physiology.IndividualBand
import com.example.zhengdao.baopu.state.physiology.LightPhysiologySolver
import com.example.zhengdao.baopu.state.physiology.PhysioInputs
import com.example.zhengdao.baopu.state.prostate.ExpulsionKind
import com.example.zhengdao.baopu.state.prostate.OutflowVolume
import com.example.zhengdao.baopu.state.prostate.ProstateSensation
import com.example.zhengdao.baopu.state.prostate.TriggerClass
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SceneAssemblyTest {

    // ── 共用夹具 ──────────────────────────────────────────────────────────

    private fun physio(
        activity: ActivityBand = ActivityBand.REST,
        duration: DurationBand = DurationBand.SHORT,
        emotion: EmotionBand = EmotionBand.CALM,
    ): PhysioInputs = PhysioInputs(
        ambientTemp = AmbientTempBand.MILD,
        humidity = HumidityBand.COMFORT,
        activity = activity,
        duration = duration,
        emotion = emotion,
        individual = IndividualBand.TYPICAL,
    )

    private fun prostate(
        kind: ExpulsionKind? = ExpulsionKind.OUTFLOW,
        volume: OutflowVolume? = OutflowVolume.TRACE,
        emissionCondition: String? = "有节律",
    ): ProstateTick = ProstateTick(
        sensation = ProstateSensation.DEEP_PRESS,
        trigger = TriggerClass.EXTERNAL,
        kind = kind,
        outflowVolume = volume,
        emissionCondition = emissionCondition,
    )

    private fun ejacBeat(
        drive: StimulusTier? = StimulusTier.CLEAR,
        tick: ProstateTick = prostate(),
        penile: PenileTick = SimScenarios.penileTick(),
        prostateTick: ProstateTick? = tick,
    ): SimBeat = SimBeat(
        penile = penile,
        sexualDrive = drive?.let { SexualDrive(it, "场景：性刺激通道给档") },
        surface = prostateTick?.let { SurfaceTick(prostate = it) },
    )

    // ── ① 1419：真实场景拍 → EjaculationReading（真接线）──────────────────

    @Test
    fun `R1_1419本拍真实读数生产EjaculationReading_四段链逐档对应`() {
        val beat = ejacBeat(
            drive = StimulusTier.CLEAR,
            tick = prostate(kind = ExpulsionKind.EMISSION, volume = null, emissionCondition = "有节律，搏动由强到弱"),
        )
        val reading = EjaculationSource.readingFrom(beat)
        assertNotNull("齐输入必须产出读数", reading)
        val r = reading!!
        assertEquals(ArousalGrade.RISING, r.arousal)
        val radius = beat.penile!!.zone!!.shape.radius!!
        assertEquals("平台档照 731 充血半径档一一对应", PlateauGrade.of(radius), r.plateau)
        assertEquals(EmissionGrade.COMPLETE, r.emission)
        assertEquals(ExpulsionGrade.JET, r.expulsion)
        assertEquals(RecoveryGrade.NONE, r.recovery)
        assertEquals("硬度只作字符串引用", "EHS 4", r.hardnessRef)
        assertEquals(ErectionScope.FULL, r.erectionScope)
        assertTrue("1419 自判据全绿：${r.line()}", EjaculationChecks.green(r))
        assertEquals("门面与源同一读数", r, WorldModel.ejaculationReadingFrom(beat))
    }

    @Test
    fun `R1_1419_868四档到唤起档一一对应`() {
        val expected = mapOf(
            StimulusTier.NONE to ArousalGrade.NONE,
            StimulusTier.LIGHT to ArousalGrade.START,
            StimulusTier.CLEAR to ArousalGrade.RISING,
            StimulusTier.SUSTAINED to ArousalGrade.HIGH,
        )
        expected.forEach { (tier, grade) ->
            val reading = EjaculationSource.readingFrom(ejacBeat(drive = tier))
            assertEquals("刺激档 $tier 应映到 $grade", grade, reading!!.arousal)
        }
        assertEquals(4, expected.size)
    }

    @Test
    fun `R1_1419_735排出两型与流出量到泄精射出两档`() {
        val outflowTrace = EjaculationSource.readingFrom(
            ejacBeat(tick = prostate(kind = ExpulsionKind.OUTFLOW, volume = OutflowVolume.TRACE)),
        )!!
        assertEquals(EmissionGrade.START, outflowTrace.emission)
        assertEquals(ExpulsionGrade.SEEP, outflowTrace.expulsion)

        val outflowSmall = EjaculationSource.readingFrom(
            ejacBeat(tick = prostate(kind = ExpulsionKind.OUTFLOW, volume = OutflowVolume.SMALL)),
        )!!
        assertEquals(EmissionGrade.CLEAR, outflowSmall.emission)
        assertEquals(ExpulsionGrade.FLOW, outflowSmall.expulsion)

        val emission = EjaculationSource.readingFrom(
            ejacBeat(tick = prostate(kind = ExpulsionKind.EMISSION, emissionCondition = "有节律")),
        )!!
        assertEquals(EmissionGrade.COMPLETE, emission.emission)
        assertEquals(ExpulsionGrade.JET, emission.expulsion)
        assertFalse("流出档不得写成节律喷射", outflowSmall.expulsion == ExpulsionGrade.JET)
    }

    @Test
    fun `R1_1419_疲软态取疲软档与回落_不拿勃起档顶`() {
        val flaccid = SimScenarios.penileTick(
            state = PenileState.FLACCID,
            erect = SimScenarios.erectSheet(ehs = HardnessTier.EHS4),
        )
        val r = EjaculationSource.readingFrom(ejacBeat(drive = null, penile = flaccid)) // drive null → absent
        assertNull("缺刺激驱动整条链 absent", r)

        val withDrive = EjaculationSource.readingFrom(ejacBeat(penile = flaccid))
        assertNotNull(withDrive)
        assertEquals("疲软态取 810 疲软档 EHS 0，不取 EHS 4", "EHS 0", withDrive!!.hardnessRef)
        assertEquals(ErectionScope.FLACCID, withDrive.erectionScope)
        assertEquals(RecoveryGrade.FADING, withDrive.recovery)
        assertFalse(withDrive.hardnessDrivesCapability)
    }

    @Test
    fun `R1_1419_缺链路任一读数即absent不造默认档`() {
        assertNull("全空拍 absent", EjaculationSource.readingFrom(SimBeat()))
        assertNull("缺驱动 absent", EjaculationSource.readingFrom(ejacBeat(drive = null)))
        assertNull("缺区现值（平台档）absent", EjaculationSource.readingFrom(
            ejacBeat(penile = SimScenarios.penileTick(zone = null)),
        ))
        assertNull("缺 735（泄精/射出）absent", EjaculationSource.readingFrom(ejacBeat(prostateTick = null)))
        assertNull("门面缺输入为 null", WorldModel.ejaculationReadingFrom(SimBeat()))
        assertNull("出口缺输入为 null", SimStep.ejaculationReadingFrom(SimBeat()))
    }

    @Test
    fun `R1_1419经SimStep五段真消费_进trace_note且仍九条stage`() {
        val beat = ejacBeat()
        val run = WorldModel.simulate(SceneState.start(), listOf(beat))
        assertTrue(run is SimRun.Done)
        val done = run as SimRun.Done
        val steps = done.trace.steps.single().stages
        assertEquals("八阶段 + 收口 = 9 条 stage，1419 消费不新增 stage", 9, steps.size)
        val stage = steps.first { it.part == "810/926/731/734/1009 阴茎状态" }
        val expected = EjaculationSource.readingFrom(beat)!!.line()
        assertTrue("⑤ 段 note 须含射精链生产读数行", stage.note.contains("射精链(1419)｜" + expected))
        assertTrue("既有血流机制行不得被顶掉", stage.note.contains("810") || stage.read.contains("EHS"))

        val empty = WorldModel.simulate(SceneState.start(), listOf(SimBeat())) as SimRun.Done
        val emptyStage = empty.trace.steps.single().stages.first { it.part == "810/926/731/734/1009 阴茎状态" }
        assertFalse("空拍不得出现射精链读数", emptyStage.note.contains("射精链(1419)"))
        assertEquals(9, empty.trace.steps.single().stages.size)
    }

    // ── ② 911：场景活动历史 → 活动频率档 ──────────────────────────────

    @Test
    fun `R1_911场景活动历史累积到五档_空历史与缺席分开`() {
        assertNull("没给历史 ⇒ absent", SceneActivitySource.freqFrom(null))
        assertEquals("给了空历史 ⇒ 几乎为零", ActivityFreq.ALMOST_ZERO, SceneActivitySource.freqFrom(SceneActivityHistory(emptyList())))
        val inactive = SceneActivityHistory(listOf(SceneActivityEvent(1, false), SceneActivityEvent(2, false)))
        assertEquals("全是不发生活动的场次 ⇒ 几乎为零", ActivityFreq.ALMOST_ZERO, SceneActivitySource.freqFrom(inactive))

        val cases = listOf(
            1 to ActivityFreq.RARE,
            2 to ActivityFreq.RARE,
            3 to ActivityFreq.OCCASIONAL,
            5 to ActivityFreq.OCCASIONAL,
            6 to ActivityFreq.REGULAR,
            11 to ActivityFreq.REGULAR,
            12 to ActivityFreq.FREQUENT,
            30 to ActivityFreq.FREQUENT,
        )
        cases.forEach { (n, expect) ->
            val history = SceneActivityHistory((1..n).map { SceneActivityEvent(it, true) })
            assertEquals("$n 场活动应定 $expect", expect, SceneActivitySource.freqFrom(history))
            assertEquals("门面同值", expect, WorldModel.activityFrequencyFrom(history))
        }
        assertTrue(SceneActivitySource.line(null).startsWith("absent("))
        assertEquals("活动频率档=规律", SceneActivitySource.line(
            SceneActivityHistory((1..8).map { SceneActivityEvent(it, true) }),
        ))
    }

    // ── ③ 924：角色卡 / 体格读数 → WeightMassInput ─────────────────────

    @Test
    fun `R1_924角色卡体格读数装配体积与密度_质量坠感缺项留空不造`() {
        assertEquals(VolumeTier.SMALL, SceneWeightMassSource.volumeOf(0, 0))
        assertEquals(VolumeTier.MID, SceneWeightMassSource.volumeOf(1, 1))
        assertEquals(VolumeTier.LARGE, SceneWeightMassSource.volumeOf(2, 2))
        assertEquals(VolumeTier.VERY_LARGE, SceneWeightMassSource.volumeOf(3, 3))
        assertNull(SceneWeightMassSource.volumeOf(4, 0))
        assertNull(SceneWeightMassSource.volumeOf(0, null))

        assertEquals(DensityTier.FATTY, SceneWeightMassSource.densityOf(3, null))
        assertEquals(DensityTier.MUSCULAR, SceneWeightMassSource.densityOf(null, 4))
        assertNull("两项都到顶不猜", SceneWeightMassSource.densityOf(3, 4))
        assertNull("未到顶不猜", SceneWeightMassSource.densityOf(2, 3))
        assertNull("缺两轴不猜", SceneWeightMassSource.densityOf(null, null))

        assertNull("没给体格读数 ⇒ absent", SceneWeightMassSource.inputFrom(null))
        val cardFacts = BodySceneFacts(lengthTier = 2, girthTier = 3, fatTier = 3)
        val input = SceneWeightMassSource.inputFrom(cardFacts)!!
        assertEquals(VolumeTier.LARGE, input.volumeTier)
        assertEquals(DensityTier.FATTY, input.densityTier)
        assertNull("卡内无质量档 ⇒ 留空", input.massTier)
        assertNull("卡内无坠感档 ⇒ 留空", input.pendulousLoad)
        assertEquals("缺质量档与坠感档（1 体积 2 质量 3 坠感 4 密度）", listOf(2, 3), WeightMassChecks.missing(input))
        assertEquals("门面同值", input, WorldModel.weightMassInputFrom(cardFacts))

        val declared = BodySceneFacts(
            lengthTier = 2, girthTier = 3, muscleTier = 4,
            massTier = MassTier.HEAVY, pendulousLoad = PendulousLoad.OBVIOUS,
        )
        val full = SceneWeightMassSource.inputFrom(declared)!!
        assertEquals(DensityTier.MUSCULAR, full.densityTier)
        assertEquals(MassTier.HEAVY, full.massTier)
        assertEquals(PendulousLoad.OBVIOUS, full.pendulousLoad)
        assertTrue("四件齐才成立", WeightMassChecks.complete(full))
    }

    // ── ④ 784：场景事实 → ClimaxCase ─────────────────────────────────

    @Test
    fun `R1_784场景事实装配ClimaxCase_658疲劳与735排出真接_缺维拒绝出结论`() {
        assertEquals("658 真解：剧烈活动 ⇒ 力竭", Fatigue.EXHAUSTED, SceneClimaxSource.fatigueOf(physio(ActivityBand.INTENSE)))
        assertEquals("658 真解：静息短时 ⇒ 清醒", Fatigue.AWAKE, SceneClimaxSource.fatigueOf(physio()))
        assertEquals(Fatigue.EXHAUSTED, LightPhysiologySolver.solve(physio(ActivityBand.INTENSE)).fatigue.grade)
        assertNull(SceneClimaxSource.fatigueOf(null))

        val full = ClimaxSceneFacts(
            roleId = "测试角色",
            physiology = physio(ActivityBand.INTENSE),
            prostate = prostate(kind = ExpulsionKind.EMISSION, emissionCondition = "有节律"),
            ejacVariance = EjacVariance.MID,
            preferenceFit = PreferenceFit.LIKE,
            presence = MentalPresence.PRESENT,
            trust = RelationTrust.HIGH,
            distraction = DistractionTension.NONE,
            coercion = Coercion.FREE,
        )
        val case = SceneClimaxSource.caseFrom(full)
        assertEquals("测试角色", case.roleId)
        assertEquals(Fatigue.EXHAUSTED, case.context!!.fatigue)
        assertEquals(ExpulsionKind.EMISSION, case.expulsionKind)
        assertEquals(TriggerClass.EXTERNAL, case.triggerClass)
        assertNull("734 积累档场景无来源 ⇒ 留空", case.accumulationIntensity)
        assertNull("单场不得改写个体差异档", case.sceneVarianceOverride)
        assertTrue("门面同值", case == WorldModel.climaxCaseFrom(full))
        val outcome = ClimaxChecks.judge(case)
        assertTrue("三因子齐且依据链 735+658 两条 ⇒ 出判定", outcome is ClimaxOutcome.Judged)
        val verdict = (outcome as ClimaxOutcome.Judged).verdict
        assertEquals(ClimaxChecks.verdictOf(case), verdict.state)
        val sources = verdict.evidence.map { it.source }.toSet()
        assertTrue("依据链含 735", sources.contains(EvidenceSource.E735))
        assertTrue("依据链含 658", sources.contains(EvidenceSource.E658))
        assertFalse("734 缺位不入链", sources.contains(EvidenceSource.E734))

        val partial = SceneClimaxSource.caseFrom(full.copy(presence = null))
        assertNull("情境五维缺一 ⇒ context 为 null", partial.context)
        val rejected = ClimaxChecks.judge(partial)
        assertTrue(rejected is ClimaxOutcome.Rejected)
        assertTrue((rejected as ClimaxOutcome.Rejected).reason.contains("三因子不齐"))
    }

    // ── ⑤ 957：场景显式十一档 → AfterglowCase ─────────────────────────

    private fun fullAfterglow(): AfterglowSceneFacts = AfterglowSceneFacts(
        refractory = RefractoryTier.VERY_LONG,
        recovery = RecoveryTier.LONG,
        secondRound = SecondRoundTier.SLOW,
        pressureAche = PressureAcheTier.OBVIOUS,
        dryness = DrynessTier.SLOW,
        safety = SafetyBoundary.DANGER,
        roundCount = RoundCountTier.MANY,
        decline = DeclineTier.OBVIOUS,
        nextDay = NextDayTier.SLIGHT_TIRED,
        nextDayLibido = NextDayLibido.LOW,
        nextDayAbility = NextDayAbility.SLIGHT,
        factors = setOf(RecoveryFactor.SLEEP_DEPRIVED),
        narration = "",
    )

    @Test
    fun `R1_957场景显式十一档全齐才装配_缺档不拿缺省档顶`() {
        assertNull("没给声明 ⇒ absent", SceneAfterglowSource.caseFrom(null))
        assertNull("空声明（全缺）⇒ absent", SceneAfterglowSource.caseFrom(AfterglowSceneFacts()))

        val full = fullAfterglow()
        val case: AfterglowCase? = SceneAfterglowSource.caseFrom(full)
        assertNotNull("十一档全齐才装配", case)
        val c = case!!
        assertEquals(RefractoryTier.VERY_LONG, c.refractory)
        assertEquals(RecoveryTier.LONG, c.recovery)
        assertEquals(SecondRoundTier.SLOW, c.secondRound)
        assertEquals(PressureAcheTier.OBVIOUS, c.pressureAche)
        assertEquals(DrynessTier.SLOW, c.dryness)
        assertEquals(SafetyBoundary.DANGER, c.safety)
        assertEquals(RoundCountTier.MANY, c.roundCount)
        assertEquals(DeclineTier.OBVIOUS, c.decline)
        assertEquals(NextDayTier.SLIGHT_TIRED, c.nextDay)
        assertEquals(NextDayLibido.LOW, c.nextDayLibido)
        assertEquals(NextDayAbility.SLIGHT, c.nextDayAbility)
        assertEquals(setOf(RecoveryFactor.SLEEP_DEPRIVED), c.factors)
        assertEquals("门面同值", c, WorldModel.afterglowCaseFrom(full))
        assertTrue("装配后走 957 原判据且不带入缺省方向档", WorldModel.afterglow(c).contains("不应期=很长"))

        assertNull("缺任一一档 ⇒ absent（不拿默认 SHORT 顶）",
            SceneAfterglowSource.caseFrom(full.copy(nextDayAbility = null)))
        val noFactors = SceneAfterglowSource.caseFrom(full.copy(factors = emptySet()))
        assertNotNull("因素集合可空（是否判红仍归 957 自己的 E11）", noFactors)
        assertTrue(noFactors!!.factors.isEmpty())
    }

    // ── ⑥ 只读出口保留 + 硬规七 + 源码闸 ─────────────────────────────

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun stripped(text: String): String {
        val noBlock = text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    @Test
    fun `R3_既有只读出口原样保留_不把只读表快照当动态消费`() {
        val step = stripped(source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        assertTrue("911 只读出口原样", step.contains("fun activityFrequency(): ActivityView = ACTIVITY_READ"))
        assertTrue("924 只读出口原样", step.contains("fun weightMassVolume(): WeightMassView = WEIGHT_MASS_READ"))
        assertTrue("784 只读出口原样", step.contains("fun climaxVerdict(c: ClimaxCase): String = ClimaxChecks.sceneLine(c)"))
        assertTrue("1419 只读规格出口原样", step.contains("fun ejaculationChain(): EjaculationChainSpec = EjaculationChain.spec()"))
        assertTrue("957 只读出口原样", step.contains("fun afterglow(c: AfterglowCase): String = AfterglowChecks.sceneLine(afterglowSheet(c), c)"))
        assertSame("911 固定表仍是同一份快照", ACTIVITY_READ, WorldModel.activityFrequency())
        assertEquals("八阶段结构不动", 9, (WorldModel.simulate(SceneState.start(), listOf(SimBeat())) as SimRun.Done).trace.steps.single().stages.size)
    }

    @Test
    fun `R5_硬规七_装配源顶层声明全internal且SimStep真调`() {
        val raw = source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SceneAssembly.kt")
        val code = stripped(raw)
        val decl = Regex("^(?:(public|private|protected)\\s+)?((?:sealed|abstract|open|data|annotation|enum|value|fun)\\s+)*(class|object|interface|fun|val|var|const\\s+val)\\b")
        val leaks = code.lines().filter { decl.containsMatchIn(it) && !it.startsWith("internal ") }
        assertTrue("顶层声明必须全 internal：$leaks", leaks.isEmpty())
        assertTrue("负例自检：public 顶层类必被咬住", decl.containsMatchIn("data class Sneaky(val x: Int)"))
        assertFalse("negative：internal 不算命中", decl.containsMatchIn("internal data class Ok(val x: Int)"))

        val step = stripped(source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        assertTrue("SimStep ⑤ 段真调 1419 生产入口", step.contains("EjaculationSource.lineFrom(beat)"))
        assertTrue("SimStep 生产构造出口转发同一入口", step.contains("EjaculationSource.readingFrom(beat)"))
        val wm = stripped(source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"))
        assertTrue("门面只转发 SimStep", wm.contains("SimStep.ejaculationReadingFrom(beat)"))
        assertTrue("门面登记 file:行", raw.contains("SceneAssembly.kt:EjaculationSource.readingFrom") ||
            source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt").contains("SceneAssembly.kt:EjaculationSource.readingFrom"))
    }
}

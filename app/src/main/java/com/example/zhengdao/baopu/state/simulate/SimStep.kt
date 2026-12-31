// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：**一拍**怎么走（八段的固定顺序就在这里；第⑤段由 1347 补、第⑥段由 1357 补）。
//
// 顺序写死在 [run] 里，不查表、不按数据决定先调谁：
//   ① 657 时间/环境 → ② 730 温湿提睾 → ③ 806 汗流判定 / 780 三液一步
//   → ④ 725/686/901 姿态与 727 受力 → ⑤ 810/926/731/734/1009 阴茎状态
//   → ⑥ 827/883/728/929/658/1072 体表与整体状态推进 → ⑦ 835 因果链 → ⑧ 825 跨场结转
//
// 第⑤步为什么在 ④ 之后、⑥ 之前（1347）：阴茎的"当前态"要先看姿态与受力（压扁/牵拉/接触），
// 再看它自己的硬度/角度/反射/充血；而 835 的因果链吃的是"这一拍之后的部位状态"，
// 825 的结转吃的是全拍终态——所以它必须排在 ④ 之后、⑥ 之前，不能提到 ④ 前面。
//
// 第⑥步为什么在 ④⑤ 之后、⑦ 之前（1357）：883 包皮垢/清洁与 827 气味吃第③步的汗与清洁语境，
// 728 伤情观察档吃第④步 727 的冲击并在 727 已写 INJURY 上对账，929 服装吃本拍事件，658 轻生理吃整体驱动；
// 而 835 的因果链吃的是"这一拍之后的部位/整体状态"，825 结转吃全拍终态——所以它必须排在 ④⑤ 之后、⑦ 之前。
//
// 三条不许越的线：
//   · 每一步**只调部件、不重算内部**：投影表在 [SimParts]/[SimPenile]/[SimSurface]，这里连一个系数都不出现；
//   · 每一拍**落一条 stage**，SKIPPED 与 ABSENT 也落——"没调"和"调了没事"必须分得开；
//   · 任何一步判红（部件判红／步长不对／同维冲突）**当场收口**，不带着红往下推。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.brain.BrainShadow
import com.example.zhengdao.baopu.body.FabricVisibilityVerdict
import com.example.zhengdao.baopu.state.activity.ACTIVITY_READ
import com.example.zhengdao.baopu.state.activity.ActivityFreq
import com.example.zhengdao.baopu.state.activity.ActivityView
import com.example.zhengdao.baopu.state.anatomy.AdmittedParameters
import com.example.zhengdao.baopu.state.anatomy.ConstraintFinding
import com.example.zhengdao.baopu.state.anatomy.ConstraintInput
import com.example.zhengdao.baopu.state.anatomy.DeclaredConstraintEngine
import com.example.zhengdao.baopu.state.anatomy.DeclaredShapeAdapter
import com.example.zhengdao.baopu.state.anatomy.DeclaredTopologyGraph
import com.example.zhengdao.baopu.state.anatomy.Resolution
import com.example.zhengdao.baopu.state.anatomy.ShapePrimitive
import com.example.zhengdao.baopu.state.anatomy.TopologyRelations
import com.example.zhengdao.baopu.science.bio.circulation.ErectHemodynamics
import com.example.zhengdao.baopu.science.bio.circulation.HemodynamicReading
import com.example.zhengdao.baopu.predictive.PredictiveHistoryReadPort
import com.example.zhengdao.baopu.predictive.PredictiveLevel
import com.example.zhengdao.baopu.predictive.PredictiveReporter
import com.example.zhengdao.baopu.predictive.SurpriseReading
import com.example.zhengdao.baopu.predictive.SurpriseSink
import com.example.zhengdao.baopu.reservoir.ReservoirShadow
import com.example.zhengdao.baopu.state.bodyparts.WEIGHT_MASS_READ
import com.example.zhengdao.baopu.state.bodyparts.WeightMassInput
import com.example.zhengdao.baopu.state.bodyparts.WeightMassView
import com.example.zhengdao.baopu.state.carryover.CarryVerdict
import com.example.zhengdao.baopu.state.carryover.CarryoverChecks
import com.example.zhengdao.baopu.state.carryover.ResidueItem
import com.example.zhengdao.baopu.state.causal.CausalDim
import com.example.zhengdao.baopu.state.causal.CausalLog
import com.example.zhengdao.baopu.state.causal.CausalReplay
import com.example.zhengdao.baopu.state.climax.ClimaxCase
import com.example.zhengdao.baopu.state.climax.ClimaxChecks
import com.example.zhengdao.baopu.state.drive.DRIVE_READ
import com.example.zhengdao.baopu.state.drive.DriveCase
import com.example.zhengdao.baopu.state.drive.DriveChecks
import com.example.zhengdao.baopu.state.drive.DriveView
import com.example.zhengdao.baopu.state.erect.AFTERGLOW_PENDING_CLIMAX
import com.example.zhengdao.baopu.state.erect.AFTERGLOW_PENDING_FREQUENCY
import com.example.zhengdao.baopu.state.erect.AfterglowCase
import com.example.zhengdao.baopu.state.erect.AfterglowChecks
import com.example.zhengdao.baopu.state.erect.AfterglowSheet
import com.example.zhengdao.baopu.state.erect.PremonitionCase
import com.example.zhengdao.baopu.state.erect.PremonitionChecks
import com.example.zhengdao.baopu.state.erect.SexualDrive
import com.example.zhengdao.baopu.state.ejaculation.EjaculationChain
import com.example.zhengdao.baopu.state.ejaculation.EjaculationChainSpec
import com.example.zhengdao.baopu.state.ejaculation.EjaculationReading
import com.example.zhengdao.baopu.state.face.FaceAssembly
import com.example.zhengdao.baopu.state.face.FaceClaim
import com.example.zhengdao.baopu.state.fluid.FluidBody
import com.example.zhengdao.baopu.state.geometry.PoseGateState
import com.example.zhengdao.baopu.state.erect.HardnessState
import com.example.zhengdao.baopu.state.erect.ReflexEvent
import com.example.zhengdao.baopu.state.impact.ConflictInput
import com.example.zhengdao.baopu.state.impact.ConflictInjury
import com.example.zhengdao.baopu.state.impact.ConflictResult
import com.example.zhengdao.baopu.state.impact.ErectionWitness
import com.example.zhengdao.baopu.state.geometry.RotationValidator
import com.example.zhengdao.baopu.state.geometry.Rot3
import com.example.zhengdao.baopu.state.impact.FRACTURE_READ
import com.example.zhengdao.baopu.state.impact.ForceKind
import com.example.zhengdao.baopu.state.impact.FractureChecks
import com.example.zhengdao.baopu.state.impact.FractureView
import com.example.zhengdao.baopu.state.impact.PlayfulInput
import com.example.zhengdao.baopu.state.impact.PlayfulLanding
import com.example.zhengdao.baopu.state.impact.PlayfulResult
import com.example.zhengdao.baopu.state.injury.InjuryInput
import com.example.zhengdao.baopu.state.injury.InjuryOutcome
import com.example.zhengdao.baopu.state.injury.InjurySheet
import com.example.zhengdao.baopu.state.projection.GroinSceneInput
import com.example.zhengdao.baopu.state.projection.GroinSource
import com.example.zhengdao.baopu.state.projection.GroinVerdict
import com.example.zhengdao.baopu.state.thermo.EvolverState
import com.example.zhengdao.baopu.state.thermo.ThermoReading
import com.example.zhengdao.baopu.userprofile.DecisionLoadReadPort
import com.example.zhengdao.baopu.userprofile.SimulatedUserReadPort
import com.example.zhengdao.baopu.shadow.ProxyTierProducer
import com.example.zhengdao.baopu.state.zone.ZoneState
import com.example.zhengdao.baopu.loop.reflect.ReflectReplayReadPort
import com.example.zhengdao.baopu.worldmodel.CoordWiring
import com.example.zhengdao.baopu.worldmodel.DefaultSceneInputs
import com.example.zhengdao.baopu.worldmodel.WorldSimSceneSource
import com.example.zhengdao.baopu.worldmodel.SpatialQueryWiring
import com.example.zhengdao.baopu.worldmodel.PelvicWiring
import com.example.zhengdao.baopu.worldmodel.RankDirection
import com.example.zhengdao.baopu.worldmodel.SpatialPoseProbe
import com.example.zhengdao.baopu.worldmodel.SpatialPoseReading
import com.example.zhengdao.baopu.userprofile.ProfileReadPort
import com.example.zhengdao.baopu.worldmodel.LoopParamReadPort

/** 一拍的终局：要么推进出一拍，要么当场收口（[Stop.code] 点名是哪一条）。 */
internal sealed interface StepRun {
    val trace: BeatTrace

    /** 走完了：新状态 ＋ 这一拍的账。 */
    data class Ok(val state: SceneState, override val trace: BeatTrace) : StepRun

    /** 收口：已经走完的那几拍是事实，[trace] 一样要落。 */
    data class Stop(val code: String, val detail: String, override val trace: BeatTrace) : StepRun
}

/** 一拍之内的可变槽：只在 [SimStep.run] 里活一次，不泄漏到状态上。 */
internal class SimBox(initial: SceneState) {
    val stages = ArrayList<StageTrace>()
    var env: EnvReading? = initial.env
    var thermo: ThermoReading? = initial.thermo
    var thermoP2State: EvolverState? = initial.thermoP2State
    var fluid: FluidBody? = initial.fluid
    var pose: PoseReading? = initial.pose
    var log: CausalLog = initial.log
    var carry = initial.carry
    var halt: Pair<String, String>? = null

    fun stage(trace: StageTrace) {
        stages.add(trace)
    }

    fun stop(code: String, detail: String) {
        if (halt == null) halt = code to detail
    }

    fun slots(): SimSlots = SimSlots(
        env = env,
        thermo = thermo,
        fluid = fluid,
        pose = pose,
        log = log,
        carry = carry,
    )
}

internal object SimStep {

    /**
     * 走一拍。八个阶段按固定次序调，每个阶段无论调没调都落一条 stage。
     *
     * [seq] 是这一拍的拍号（上一拍 +1，由 [SimEngine] 保证）。
     */
    fun run(cur: SceneState, beat: SimBeat, seq: Int): StepRun {
        val box = SimBox(cur)
        val ledger = SimLedger(seq)
        stageEnv(cur, beat, box, ledger)
        stageThermo(cur, beat, box, ledger)
        stageFluid(cur, beat, box, ledger)
        if (box.halt == null) {
            stagePose(beat, box, ledger)
            stagePenile(beat, box, ledger)
            stageSurface(beat, box, ledger)
            stageCausal(cur, beat, box, ledger)
            stageCarry(beat, box)
        }
        return close(cur, seq, box, ledger)
    }

    // ── ① 657 ─────────────────────────────────────────────────────────

    private fun stageEnv(cur: SceneState, beat: SimBeat, box: SimBox, ledger: SimLedger) {
        val env = beat.env
        if (env == null) {
            box.stage(StageTrace("657 环境", StageStatus.SKIPPED, "沿上一拍 " + (cur.env?.line() ?: "未给")))
            return
        }
        val reading = SimParts.envReading(env)
        val writes = SimParts.envWrites(reading)
        writes.forEach { ledger.write("657", it) }
        box.env = reading
        box.stage(StageTrace("657 环境", StageStatus.RAN, reading.line(), writes))
    }

    // ── ② 730 ─────────────────────────────────────────────────────────

    private fun stageThermo(cur: SceneState, beat: SimBeat, box: SimBox, ledger: SimLedger) {
        // 1518 P2：默认关闭 ⇒ null ⇒ 下面旧路径逐字节不变；打开才消费真实七机制结果。
        beat.thermoP2?.let { real ->
            val run = SimParts.thermoRealSeven(real, cur.thermoP2State) ?: return@let
            box.thermoP2State = run.evolverState ?: cur.thermoP2State
            if (run.verdict.red) {
                box.stage(
                    StageTrace(
                        "730 温湿提睾", StageStatus.BLOCKED,
                        read = run.verdict.codes.joinToString(","),
                        note = run.verdict.messages.joinToString("；"),
                    ),
                )
                box.stop(SimCodes.PART_RED, "730 P2 判红：" + run.verdict.messages.joinToString("；"))
                return
            }
            val reading = requireNotNull(run.verdict.reading) { "730 P2 判过却没有读数" }
            val writes = SimParts.thermoWrites(reading)
            writes.forEach { ledger.write("730", it) }
            box.thermo = reading
            val snapshot = requireNotNull(run.snapshot) { "730 P2 快照不可缺" }
            box.stage(
                StageTrace(
                    "730 温湿提睾", StageStatus.RAN,
                    oneLine(SimParts.thermoText(reading)),
                    writes,
                    note = "P2真实七机制｜快照=" + (cur.snapshot?.version ?: "无") + "｜缺项=" +
                        snapshot.missingInputs.size + "｜置信=" + snapshot.confidence.label,
                ),
            )
            return
        }
        val input = beat.thermo
        if (input == null) {
            box.stage(StageTrace("730 温湿提睾", StageStatus.SKIPPED, "本拍没给温湿入参"))
            return
        }
        if (input.steps != SimClock.STEP) {
            box.stage(
                StageTrace(
                    "730 温湿提睾", StageStatus.BLOCKED,
                    read = "steps=" + input.steps,
                    note = "步长固定 " + SimClock.STEP + " 拍，引擎不替调用方改值",
                ),
            )
            box.stop(SimCodes.STEP_SIZE, "730 入参 steps=" + input.steps + "，必须显式写 " + SimClock.STEP)
            return
        }
        val verdict = SimParts.thermoJudge(input)
        if (verdict.red) {
            box.stage(
                StageTrace(
                    "730 温湿提睾", StageStatus.BLOCKED,
                    read = verdict.codes.joinToString(","),
                    note = verdict.messages.joinToString("；"),
                ),
            )
            box.stop(SimCodes.PART_RED, "730 判红：" + verdict.messages.joinToString("；"))
            return
        }
        val reading = requireNotNull(verdict.reading) { "730 判过却没有读数" }
        val writes = SimParts.thermoWrites(reading)
        writes.forEach { ledger.write("730", it) }
        box.thermo = reading
        box.stage(StageTrace("730 温湿提睾", StageStatus.RAN, oneLine(SimParts.thermoText(reading)), writes))
    }

    // ── ③ 806 / 780 ───────────────────────────────────────────────────

    private fun stageFluid(cur: SceneState, beat: SimBeat, box: SimBox, ledger: SimLedger) {
        stageFlow(beat, box)
        if (box.halt == null) stageLiquid(cur, beat, box, ledger)
    }

    /** 806：判据口，不产状态——它只在 trace 的"读"里留一行。 */
    private fun stageFlow(beat: SimBeat, box: SimBox) {
        val claim = beat.flow
        if (claim == null) {
            box.stage(StageTrace("806 体表水流", StageStatus.SKIPPED, "本拍没给汗流 claim（806 是判据口，不产状态）"))
            return
        }
        val verdict = SimParts.flowJudge(claim)
        if (verdict.reds.isNotEmpty()) {
            val why = verdict.reds.joinToString("；") { it.line() }
            box.stage(StageTrace("806 体表水流", StageStatus.BLOCKED, claim.source.label, note = why))
            box.stop(SimCodes.PART_RED, "806 判红：" + why)
            return
        }
        box.stage(
            StageTrace(
                "806 体表水流", StageStatus.RAN,
                read = claim.source.label + "／" + claim.source.name,
                note = "提示 " + verdict.prompts.size + " 条；806 只判据、不写档",
            ),
        )
    }

    /** 780：唯一一个"吃上一拍、吐这一拍"的液体推进口。没有上一拍就不推，不拿默认顶。 */
    private fun stageLiquid(cur: SceneState, beat: SimBeat, box: SimBox, ledger: SimLedger) {
        val step = beat.fluid
        if (step == null) {
            box.stage(StageTrace("780 三液", StageStatus.SKIPPED, "本拍没给液体一步"))
            return
        }
        val before = box.fluid
        if (before == null) {
            box.stage(
                StageTrace(
                    "780 三液", StageStatus.ABSENT,
                    read = "干涸 " + (cur.fluid?.dryness?.grade?.label ?: "未给"),
                    note = "没有上一拍的液体体（缺基线），不拿默认值顶",
                ),
            )
            return
        }
        val verdict = SimParts.fluidStep(before, step)
        if (verdict.reds.isNotEmpty()) {
            val why = verdict.reds.joinToString("；") { it.line() }
            box.stage(StageTrace("780 三液", StageStatus.BLOCKED, "干涸 " + before.dryness.grade.label, note = why))
            box.stop(SimCodes.PART_RED, "780 判红：" + why)
            return
        }
        val after = requireNotNull(verdict.value) { "780 判过却没有体" }
        val writes = SimParts.fluidWrites(after)
        writes.forEach { ledger.write("780", it) }
        box.fluid = after
        box.stage(
            StageTrace(
                "780 三液", StageStatus.RAN,
                read = "量" + after.volume.grade.label + "/黏" + after.viscosity.grade.label +
                    "/温" + after.temperature.grade.label + "/干涸" + after.dryness.grade.label,
                wrote = writes,
            ),
        )
    }

    // ── ④ 725 / 686 / 901 / 727 ───────────────────────────────────────

    /**
     * ④ 姿态与受力：**只收档**。
     *
     * 蓝总管 2026-12-15 20:00 裁定①：不调 655/686 的连续几何入口（Vec3/浮点）——本包是调度与
     * 串接，不是几何求解器；要连续几何让 655/686 自己判，本包只收它们算好的档（[PoseReading]、
     * `ContactBucket`、`PoseGateState`）。要连续入口另立单。
     *
     * 裁定②：726 摆动进六步、位在本步（子部件或半步），合入前空着——缺项由 [SimPending] 每拍标一行；
     * 749 不进六步（另一层颗粒度），同样只标注、不占行。空位不拿别的件顶：顶上就等于替 726 判了。
     */
    private fun stagePose(beat: SimBeat, box: SimBox, ledger: SimLedger) {
        val tick = beat.pose
        if (tick == null) {
            box.stage(StageTrace("655/686/727 姿态受力", StageStatus.SKIPPED, "本拍没给姿态与受力"))
            return
        }
        // 1428：真实空间探针 → 916 FrameGraph/Transform3 → 917 SpatialQuery(distance/overlap)。
        // 先算后写：拒答即收口，不落任何维、不拿单位位姿或默认档顶。
        val spatialVerdict = tick.spatial?.let { SpatialQueryWiring.poseVerdict(it) }
        if (spatialRefused(spatialVerdict)) {
            blockSpatialRefusal(requireNotNull(spatialVerdict), box)
            return
        }
        val writes = ArrayList<SimLevel>()
        tick.joint?.let {
            writes.add(SimLevel(SimDim.JOINT_ANGLE, it))
            ledger.write("725", SimLevel(SimDim.JOINT_ANGLE, it))
        }
        tick.com?.let {
            writes.add(SimLevel(SimDim.COM, it))
            ledger.write("725", SimLevel(SimDim.COM, it))
        }
        tick.contact?.let {
            writes.add(SimLevel(SimDim.CONTACT, it.ordinal))
            ledger.write("686", SimLevel(SimDim.CONTACT, it.ordinal))
        }
        tick.gate?.let {
            writes.add(SimLevel(SimDim.POSE_GATE, gateLevel(it)))
            ledger.write("901", SimLevel(SimDim.POSE_GATE, gateLevel(it)))
        }
        val hits = ArrayList<String>()
        var heaviest = -1
        tick.hits.forEach { hit ->
            val cell = SimParts.impactCell(hit)
            if (cell.tier < 0) {
                hits.add(hit.force.label + "@" + hit.site.label + "=不适用")
            } else {
                hits.add(hit.force.label + "@" + hit.site.label + "=" + cell.tierLabel)
                heaviest = maxOf(heaviest, cell.tier)
                shapeClaim(hit, cell.tier)?.let {
                    writes.add(it)
                    ledger.write("727", it)
                }
            }
        }
        if (heaviest >= 0) {
            writes.add(SimLevel(SimDim.INJURY, heaviest))
            ledger.write("727", SimLevel(SimDim.INJURY, heaviest))
        }
        box.pose = PoseReading(tick.joint, tick.com, tick.contact, tick.gate, tick.violations, spatialVerdict)
        val poseText = box.pose?.line() ?: "未给"
        // 916 G-1：坐标契约经推演引擎可达——只读留痕，不落任何维、不改任何档。
        // 经世界模型门面 CoordWiring 取读数（worldmodel/CoordWiring.kt:22）；确定性纯串。
        val coordNote = CoordWiring.defaultLine()
        // 917 G-3：经世界模型 SpatialQueryWiring 取只读契约行（worldmodel/SpatialQueryWiring.kt:23），
        // 只留痕、不落维、不改档。
        val spatialNote = SpatialQueryWiring.defaultLine()
        // 1423（917 异常语义）：EPA 四态＋执行异常态的只读契约行经推演引擎可达；
        // 只留痕、不落维、不改档——数值求解失败（NonConverged）与几何接触（Success）分列。
        val epaNote = SpatialQueryWiring.epaLine()
        // 919 G1：骨盆帧/区域锚点经推演引擎可达——只读留痕，不落任何维、不改任何档。
        // 经世界模型门面 PelvicWiring 取读数（worldmodel/PelvicWiring.kt:37）；确定性纯串。
        val pelvicNote = PelvicWiring.defaultLine()
        // 1428：探针给了就真算（verdict 已进 read 与 PoseReading.spatial）；没给则说明上列只是诊断。
        val spatialTail = spatialTailOf(spatialVerdict)
        box.stage(
            StageTrace(
                "655/686/727 姿态受力", StageStatus.RAN,
                read = poseText + if (hits.isEmpty()) "" else "｜" + hits.joinToString("、"),
                wrote = writes,
                note = coordNote + "｜" + spatialNote + "｜" + pelvicNote + "｜" + epaNote + spatialTail,
            ),
        )
    }

    /** 901 的三态 → 0..2。显式列举，不靠枚举序号（序号一重排就换档）。 */
    private fun gateLevel(gate: PoseGateState): Int = when (gate) {
        PoseGateState.OK -> 0
        PoseGateState.COLLISION -> 1
        PoseGateState.UNKNOWN -> 2
    }

    /** 1428：探针拒答（无结论）即整拍收口；判定先于写作，不落任何维。 */
    private fun spatialRefused(verdict: SpatialPoseReading?): Boolean =
        verdict != null && !verdict.concluded

    private fun blockSpatialRefusal(verdict: SpatialPoseReading, box: SimBox) {
        box.stage(
            StageTrace(
                "655/686/727 姿态受力", StageStatus.BLOCKED,
                read = verdict.line(),
                note = "1428 空间探针拒答：不拿单位位姿顶，整拍收口",
            ),
        )
        box.stop(SimCodes.PART_RED, "1428 空间姿态判红：" + verdict.line())
    }

    /** 1428：有 verdict 写「已算」，没给探针如实写「不是计算」。 */
    private fun spatialTailOf(verdict: SpatialPoseReading?): String = when (verdict) {
        null -> "｜1428 空间探针未给（上列为契约诊断，不是计算）"
        else -> "｜1428 空间探针已算"
    }

    /**
     * 727 的后果档在"形态·垂度"这一维上的落点（**接线假设，单点常量**）：
     * 挤压到明显档（≥2）＝压扁，垂度退到 0；牵拉到明显档（≥2）＝拉长，垂度到 3；
     * 其余力不动这一维（擦伤/钝击的形状后果归 748 的形态表，本包不替它写）。
     */
    private fun shapeClaim(hit: ForceHit, tier: Int): SimLevel? = when {
        hit.force == ForceKind.COMPRESSION && tier >= 2 -> SimLevel(SimDim.SHAPE_EXTENT, 0)
        hit.force == ForceKind.TRACTION && tier >= 2 -> SimLevel(SimDim.SHAPE_EXTENT, 3)
        else -> null
    }

    // ── ⑤ 810 / 926 / 731 ─────────────────────────────────────────────

    /**
     * ⑤ 阴茎状态：只搬 810/926/731/734/1009 的档，**不算 EHS、不推角度、不造敏感/青筋**。
     *
     * 五件都可缺：缺一件就记一件 `absent(pending:<号>)`，推演继续（R6）。
     * 810 的当前态角度档**不落账**，只拿去和已写的"形态·垂度"探一次：
     * 730 的垂度或 727 的压扁与它不同档 ⇒ 记冲突、整拍收口（R5，不静默取一）。
     * 受击本体在 ④ 步（727），后果经 1519 总装给源 [InjurySource] 读 748 真源；缺则明确 absent。
     */
    private fun stagePenile(beat: SimBeat, box: SimBox, ledger: SimLedger) {
        val tick = beat.penile
        // 1519：748 总装给源——本拍显式 injuryLine 优先，其次由场景受击输入生产；缺 ⇒ 明确 absent。
        val injuryInput = InjurySource.inputFrom(beat.injury)
        val injuryLine = tick?.injuryLine ?: InjurySource.line(injuryInput)
        // 1426：显式 hemodynamics 优先；未给时由 868 性刺激驱动经 HemodynamicSource 产输入；两者都缺 ⇒ 不入读数。
        // 1436：drive 也由上游刺激强度档生产（收进 hemoFromDrive，⑤ 段圈复杂度守在 15 内）。
        val hemo = beat.hemodynamics?.let { HEMO_PREFIX + ErectHemodynamics.evaluate(it).line() }
            ?: hemoFromDrive(beat)
        if (tick == null) {
            if (hemo != null) {
                box.stage(StageTrace("810/926/731/734/1009 阴茎状态", StageStatus.RAN, "本拍没给阴茎状态｜" + hemo, note = HEMO_NOTE))
                return
            }
            box.stage(StageTrace("810/926/731/734/1009 阴茎状态", StageStatus.SKIPPED, "本拍没给阴茎状态"))
            return
        }
        if (tick.erect == null && tick.reflex == null && tick.zone == null &&
            tick.sensitivity == null && tick.vein == null
        ) {
            val note = if (hemo == null) {
                "absent(pending:810)｜absent(pending:926)｜absent(pending:731)" +
                    "｜absent(pending:734)｜absent(pending:1009)｜" + injuryLine
            } else {
                "absent(pending:810)｜absent(pending:926)｜absent(pending:731)" +
                    "｜absent(pending:734)｜absent(pending:1009)｜" + injuryLine + "｜" + hemo
            }
            box.stage(StageTrace("810/926/731/734/1009 阴茎状态", StageStatus.ABSENT, "五件都没给", note = note))
            return
        }
        val read = SimPenile.read(tick.copy(injuryLine = injuryLine))
        read.writes.forEach { ledger.write(it.part, it.level) }
        box.stage(
            StageTrace(
                "810/926/731/734/1009 阴茎状态", StageStatus.RAN, read.line,
                wrote = read.writes.map { it.level },
                note = joinNote(
                    joinNote(joinNote(read.note, probeNote(tick, read, ledger)), hemo ?: ""),
                    ejacNote(beat),
                ),
            ),
        )
    }

    /**
     * ⑤ 段 drive 侧血流机制读数行（1426 + 1436）：两档优先，全缺 ⇒ null（absent，不造默认档）。
     *
     * ① 显式 [SimBeat.sexualDrive]（1426 原样，经 HemodynamicSource 产输入）；
     * ② 上游已落刺激强度档 [SimBeat.stimulusReading]（1436，经 SexualDriveSource 生产 SexualDrive 再走 1426 通路）。
     * 抽出本函数是为把 stagePenile 的圈复杂度守在 15 以内（1436 不新增 detekt 预算），
     * 同时保留 stagePenile 里 1426 的 `val hemo = beat.hemodynamics?.let` 门禁字面串。
     */
    private fun hemoFromDrive(beat: SimBeat): String? {
        HemodynamicSource.inputFrom(beat.sexualDrive)?.let {
            return HEMO_PREFIX + ErectHemodynamics.evaluate(it).line()
        }
        HemodynamicSource.inputFrom(SexualDriveSource.driveFrom(beat.stimulusReading))?.let {
            return HEMO_PREFIX + ErectHemodynamics.evaluate(it).line()
        }
        return null
    }

    /**
     * 1437 · ⑤ 段射精链读数行：本拍真实读数（810 硬度＋868 刺激＋731 充血＋735 排出）经
     * [EjaculationSource] 生产 [EjaculationReading]（生产构造点），缺任一链路读数 ⇒ 空串（absent）。
     * 只进 note、不新增 stage、不写任何 SimLevel、不改既有判据。
     */
    private fun ejacNote(beat: SimBeat): String = EjaculationSource.lineFrom(beat) ?: ""

    private const val HEMO_PREFIX = "血流机制(1378)｜"
    private const val HEMO_NOTE = "1378 血流动力学只作机制输入，不改 810 判定"

    /** 810 的角度档与 730/727 已写的垂度对账：没人写过就不写，同档记一致，不同档报冲突。 */
    private fun probeNote(tick: PenileTick, read: PenileRead, ledger: SimLedger): String {
        val claim = read.hangClaim ?: return ""
        return when (ledger.probe("810", claim)) {
            ProbeVerdict.NO_PRIOR -> ""
            ProbeVerdict.AGREED -> "与已写垂度同档（" + claim.level + "），记一致"
            ProbeVerdict.CONFLICT ->
                "与 730 垂度/727 压扁不同档：810 " + tick.state.label + "列角度 " + claim.level +
                    "，不取一，整拍收口"
        }
    }

    private fun joinNote(first: String, second: String): String = when {
        first.isBlank() -> second
        second.isBlank() -> first
        else -> first + "；" + second
    }

    // ── ⑥ 827 / 883 / 728 / 929 / 658 / 1072 ───────────────────────────
    /**
     * ⑥ 体表与整体状态推进：只搬 827/883/728/929/658 的档（1072 仅 779 嵌顿路径触发时读），
     * **不算气味、不推包皮垢、不复算伤情联动、不自造服装/整体档**。
     *
     * 五件都可缺：缺一件就记一件 `absent(pending:<号>)`，推演继续（R6）；
     * 728 写 INJURY/PAIN、658 写 BODY_TEMP/FATIGUE 时与 727/835 同维不同档 ⇒ [SimLedger.write] 报冲突（R5）。
     * 包皮冠沟/体毛轴只作别处读数，不进本步（R3）。
     */
    private fun stageSurface(beat: SimBeat, box: SimBox, ledger: SimLedger) {
        val assembly = joinNote(
            joinNote(
                FaceAssembly.note(beat.faceClaims ?: FaceAssembly.claims()),
                FabricVisibilitySource.line(beat.fabric),
            ),
            GroinSource.line(beat.groin),
        )
        val tick = beat.surface
        if (tick == null) {
            box.stage(
                StageTrace(
                    "827/883/728/929/658/1072 体表与整体状态推进", StageStatus.SKIPPED,
                    "本拍没给体表与整体输入", note = assembly,
                ),
            )
            return
        }
        val read = SimSurface.read(tick)
        val block = read.blocked
        if (block != null) {
            box.stage(
                StageTrace(
                    "827/883/728/929/658/1072 体表与整体状态推进", StageStatus.BLOCKED, read.line,
                    note = joinNote(
                        joinNote(read.notes.joinToString("；"), block.part + " 判红：" + block.detail),
                        assembly,
                    ),
                ),
            )
            box.stop(SimCodes.PART_RED, block.part + " 判红：" + block.detail)
            return
        }
        read.writes.forEach { ledger.write(it.part, it.level) }
        val status = if (read.ranParts.isEmpty()) StageStatus.ABSENT else StageStatus.RAN
        box.stage(
            StageTrace(
                "827/883/728/929/658/1072 体表与整体状态推进", status, read.line,
                wrote = read.writes.map { it.level },
                note = joinNote(read.notes.joinToString("；"), assembly),
            ),
        )
    }

    // ── ⑦ 835 ─────────────────────────────────────────────────────────

    /**
     * 835：把本拍的事件并进日志，回放到"这一拍过去之后"。
     *
     * 只写**这一拍变了的**维（与上一拍比）：835 的投影是全量投影，把没变的也写成"本拍写的"
     * 会让 trace 说谎——那一格是上一拍就有的值，不是这一拍的动作。
     */
    private fun stageCausal(cur: SceneState, beat: SimBeat, box: SimBox, ledger: SimLedger) {
        if (beat.events.isEmpty() && cur.log.events.isEmpty()) {
            box.stage(StageTrace("835 因果链", StageStatus.SKIPPED, "本拍没有事件、日志也还空"))
            return
        }
        val log = CausalLog(cur.log.events + beat.events)
        val replay = CausalReplay.of(log)
        if (replay.issues.isNotEmpty()) {
            val why = replay.issues.joinToString("；") { it.code + " " + it.message }
            box.stage(StageTrace("835 因果链", StageStatus.BLOCKED, "累计 " + log.events.size + " 条", note = why))
            box.stop(SimCodes.PART_RED, "835 日志审计红：" + why)
            return
        }
        val projection = replay.at(SimClock.BEAT_SPAN)
        val changed = projection.levels.entries.mapNotNull { (dim, level) ->
            simDimOf(dim)?.let { SimLevel(it, level) }
        }.filter { cur.level(it.dim) != it.level }
        changed.forEach { ledger.write("835", it) }
        box.log = log
        box.stage(
            StageTrace(
                "835 因果链", StageStatus.RAN,
                read = "本拍事件 " + beat.events.size + "／累计 " + log.events.size +
                    "／滞后未到 " + projection.pending.size + "（" + SimClock.BEAT_SPAN.label + "）",
                wrote = changed,
                note = if (changed.isEmpty()) "投影与上一拍同值，本拍不改档" else "",
            ),
        )
    }

    /** 835 的九维 → 本包的二十三格。九维逐条对上，没有一条落到"无主"上。 */
    private fun simDimOf(dim: CausalDim): SimDim = when (dim) {
        CausalDim.SITE_INJURY -> SimDim.INJURY
        CausalDim.SENSE_PAIN -> SimDim.PAIN
        CausalDim.POSE_JOINT -> SimDim.JOINT_ANGLE
        CausalDim.POSE_COM -> SimDim.COM
        CausalDim.SKIN_WET -> SimDim.SKIN_WETNESS
        CausalDim.SKIN_TEMP -> SimDim.BODY_TEMP
        CausalDim.SENSE_FEEL -> SimDim.SENSE_FEEL
        CausalDim.SENSE_FATIGUE -> SimDim.FATIGUE
        CausalDim.LIGHT -> SimDim.SUN_LIGHT
    }

    // ── ⑧ 825 ─────────────────────────────────────────────────────────

    private fun stageCarry(beat: SimBeat, box: SimBox) {
        val jump = beat.carry
        if (jump == null) {
            box.stage(StageTrace("825 跨场结转", StageStatus.SKIPPED, "本拍没有跨场跳跃"))
            return
        }
        val prev = box.carry
        if (prev == null) {
            box.stage(
                StageTrace(
                    "825 跨场结转", StageStatus.ABSENT,
                    read = "无上一场清单",
                    note = "首场没有余量可承（825 要上一场清单才谈得上结转），不造一张空表顶上",
                ),
            )
            return
        }
        val incoming = jump.incoming
        val relationLine = jump.relation?.summaryLine()
        val established = if (relationLine == null) {
            jump.established
        } else {
            mapOf(ResidueItem.WARMTH to relationLine) + jump.established
        }
        val jumped = if (incoming == null) SimParts.carryJump(prev, jump.tier, established) else null
        val findings = jumped?.findings ?: SimParts.carryReview(prev, incoming!!, jump.tier)
        val via = if (incoming == null) "引擎推进" else "复核外来清单"
        val read = "跳 " + jump.tier.label + "｜" + via + "｜" + CarryoverChecks.summary(findings)
        val relationNote = if (relationLine == null) "" else "关系余温（670/747）＝" + relationLine
        if (CarryoverChecks.worst(findings) == CarryVerdict.DENY) {
            val deny = findings.filter { it.verdict == CarryVerdict.DENY }
            box.stage(
                StageTrace(
                    "825 跨场结转", StageStatus.BLOCKED, read,
                    note = joinNote(deny.joinToString("；") { it.line() }, relationNote),
                ),
            )
            box.stop(SimCodes.PART_RED, "825 结转判红：" + read)
            return
        }
        box.carry = jumped?.ledger ?: incoming
        box.stage(
            StageTrace(
                "825 跨场结转", StageStatus.RAN, read,
                note = joinNote(findings.joinToString("；") { it.line() }, relationNote),
            ),
        )
    }

    // ── 收口 ──────────────────────────────────────────────────────────

    private fun close(cur: SceneState, seq: Int, box: SimBox, ledger: SimLedger): StepRun {
        val conflicts = ledger.conflicts()
        val trace = BeatTrace(
            beat = seq,
            stages = box.stages.toList(),
            wrote = ledger.accepted(),
            conflicts = conflicts,
            agreements = ledger.agreements(),
            slots = box.slots(),
        )
        box.halt?.let { return StepRun.Stop(it.first, it.second, trace) }
        if (conflicts.isNotEmpty()) {
            return StepRun.Stop(SimCodes.CONFLICT, conflicts.joinToString("；") { it.line() }, trace)
        }
        val state = SceneState(
            beat = seq,
            levels = mergeLevels(cur.levels, ledger.accepted()),
            env = box.env,
            thermo = box.thermo,
            fluid = box.fluid,
            pose = box.pose,
            log = box.log,
            carry = box.carry,
            snapshot = cur.snapshot,
            thermoP2State = box.thermoP2State,
        )
        return StepRun.Ok(state, trace)
    }

    /**
     * 924 重量·质量·体积三档的只读出口：真读 WEIGHT_MASS_READ
     * （state/bodyparts/WeightMassTable.kt 的冻结表快照），不自己拼表。
     * 三件（体积/质量/坠感）各自独立档，这里原样回显，不推导、不进八阶段、不落任何维、不改档。
     */
    fun weightMassVolume(): WeightMassView = WEIGHT_MASS_READ

    /** 部件读数可能多行；trace 一行一 stage，"读"这一格压成一行。 */
    private fun oneLine(text: String): String = text.replace("\n", "；").trim()

    // ── 918 拓扑：只读出口（不进八阶段、不落账）────────────────────────────
    /**
     * 把 918 的 [TopologyGraph] 挂到推演引擎的**只读出口**，供世界模型门面读。
     *
     * 只做一次只读引用，不改变 [run] 的八段次序、不新增 stage、不写任何 SimLevel：
     * 拓扑 ≠ 碰撞、形态 ≠ 状态，拓扑不参与档位判定，仅作为可查询的世界模型信息带出。
     */
    fun anatomyTopology(): TopologyRelations = DeclaredTopologyGraph.relations

    // ── 918 余两件：ShapeAdapter / ConstraintEngine 只读出口（不进八阶段、不落账）──────────
    /**
     * 1427 · 把 918 的 ShapeAdapter 实现（DeclaredShapeAdapter.adapt）挂到推演引擎的**只读出口**，
     * 供世界模型门面读（WorldModel.kt:anatomyShape 转发本函数）。
     *
     * 只转一次适配调用，不改变八阶段、不新增 stage、不写任何 SimLevel；
     * 适配层只换形，不做坐标（归 FrameResolver）与拓扑推断。
     */
    fun anatomyShape(parameters: AdmittedParameters): Resolution<List<ShapePrimitive>> =
        DeclaredShapeAdapter.adapt(parameters)

    /**
     * 1427 · 把 918 的 ConstraintEngine 实现（DeclaredConstraintEngine.evaluate）挂到推演引擎的
     * **只读出口**，供世界模型门面读（WorldModel.kt:anatomyConstraints 转发本函数）。
     *
     * 只转一次约束评估，不改变八阶段、不新增 stage、不写任何 SimLevel；拓扑 ≠ 碰撞。
     */
    fun anatomyConstraints(input: ConstraintInput): Resolution<List<ConstraintFinding>> =
        DeclaredConstraintEngine.evaluate(input)

    // ── 1022 射精前兆三征：只读出口（不进八阶段、不落账）────────────────────
    /**
     * 把 1022 的射精前兆三征（signs＋inference 两栏与判据）挂到推演引擎的**只读出口**，
     * 供世界模型门面读（WorldModel.kt:semenPremonition 转发本函数）。
     *
     * 只做一次只读调用 [PremonitionChecks.sceneLine]，不改变 [run] 的八段次序、
     * 不新增 stage、不写任何 SimLevel；前兆三征是可选征象，不参与射精是否发生的判定。
     */
    fun semenPremonition(c: PremonitionCase): String = PremonitionChecks.sceneLine(c)

    // ── 784 高潮与射出判定：只读出口（不进八阶段、不落账）────────────────────

    /**
     * 把 784 的高潮与射出判定（个体差异 × 偏好匹配 × 情境调制 → likely／possible／unlikely）
     * 挂到推演引擎的**只读出口**，供世界模型门面读（WorldModel.kt:climaxVerdict 转发本函数）。
     *
     * 只做一次只读调用 [ClimaxChecks.sceneLine]，不改变 [run] 的八段次序、
     * 不新增 stage、不写任何 SimLevel；不做医学判断、不预测时间与次数、不做行为指导。
     */
    fun climaxVerdict(c: ClimaxCase): String = ClimaxChecks.sceneLine(c)

    // ── 只读出口（910，不进八阶段） ──────────────────────────────────────

    /**
     * 第九百一十批 · 白膜破裂判定表的只读出口（不进八阶段、不落任何维）。
     *
     * 真读 [FRACTURE_READ] 那一份表快照，不自己拼表、不造硬度、不写医疗指引。
     * 门面 WorldModel.fracture() 只转发本出口（state/simulate/SimStep.kt:fractureRupture），
     * 三处取同一份引用。推演八阶段不因这条只读出口多落一条 stage。
     */
    fun fractureRupture(): FractureView = FRACTURE_READ
    // ── 1418 排序方向裁定：只读出口（不进八阶段、不落账）────────────────────
    /**
     * 把 1418 的排序方向裁定（effortTier 短=高、下标干扰已去除）挂到推演引擎的
     * **只读出口**，供世界模型门面读（WorldModel.kt:rankDirection 转发本函数）。
     *
     * 只做一次只读调用 [RankDirection.directionLine]，不改变 [run] 的八段次序、
     * 不新增 stage、不写任何 SimLevel；方向口径是排序层的只读信息，不参与任何
     * 推演档位判定，也不 import 画像包（R8：profile 不入推演）。
     */
    fun rankDirection(): String = RankDirection.directionLine()

    // ── 1444 SNN 时序 reservoir：只读影子出口（不进八阶段、不落账、不改档）──────────
    /**
     * 把 1444 的共享 SNN 时序 reservoir 影子读数挂到推演引擎的**只读出口**，
     * 供世界模型门面读（WorldModel.kt:snnReservoir 转发本函数）。
     *
     * 只做一次只读调用 [ReservoirShadow.snapshotLine]：未装/无 feeds/安静轮恒为
     * `[SNN时序] absent`；有活跃轮只给排序分/惊异预测/异常分/门控建议，不裁决、不改档、
     * 不写任何 SimLevel、不进八阶段。
     */
    fun snnReservoir(): String = ReservoirShadow.snapshotLine()

    // ── 1441 规则版预测编码：押一步 → 兑现 → 只把高惊异上行（不进八阶段、不改档）────
    /**
     * 1441 预测编码的只读出口，供世界模型门面读（WorldModel.kt:predictiveCoding 转发本函数）。
     * 只回显最近一次上行的一行（无上行 ⇒ `[预测编码] absent`）；本函数不押、不兑现、不上行、
     * 不改 [run] 八段次序、不写任何 SimLevel。
     */
    fun predictiveCoding(): String = PredictiveReporter.shared.snapshotLine()

    /**
     * 1467 预测账只读出口，供世界模型门面读（WorldModel.kt:predictiveHistory 转发本函数）。
     * 只回显预测账最近一条历史（无记录 ⇒ `[预测账] absent`）；不押、不兑现、不写盘、
     * 不进八阶段、不改任何 SimLevel（预测账落盘在 inspect/PredictiveHistoryLedger.kt）。
     */
    fun predictiveHistory(): String = PredictiveHistoryReadPort.line()

    /**
     * 1441 预测编码的「押一步 + 兑现 + 上行」入口（旁路，不在 [run] 八段里调）。
     * 调用方给上一拍已给档 [previous] 与本拍实际档 [actual]：先押惯性延续，再算档差，
     * 只把高惊异那一行交给 [sink]（默认 no-op）。返回惊异读数，不改判定、不打断主流程。
     */
    fun predictiveObserve(
        beat: Int,
        previous: List<PredictiveLevel>,
        actual: List<PredictiveLevel>,
        sink: SurpriseSink = {},
    ): SurpriseReading = PredictiveReporter.shared.observe(beat, previous, actual, sink)

    /**
     * 第九百一十批 · 1425 修复：判据⑥ 的勃起来源证明只读出口（不进八阶段、不落任何维）。
     *
     * 只读转发 [FractureChecks.erectionReadsOnlyExisting]：见证里每个读数都必须带 810/926 出处，
     * 缺出处／伪造出处／空见证 ⇒ false。门面 WorldModel.fractureSourceProof 只转发本出口
     * （state/simulate/SimStep.kt:fractureSourceProof）。八阶段不因这条只读出口多落一条 stage。
     */
    fun fractureSourceProof(w: ErectionWitness): Boolean = FractureChecks.erectionReadsOnlyExisting(w)

    /**
     * 第九百一十批 · 1435 生产读口：从真实生产对象装配带出处见证（不进八阶段、不落任何维）。
     *
     * 这是 SourcedRead 盖章在**生产链路**的真实调用点：接收 810 的 [HardnessState] 与
     * 926 的 [ReflexEvent]（推演引擎从 810/926 读出的生产对象），经 [ErectionWitness.from810]/
     * [ErectionWitness.from926] 走只读盖章口——批号由读口按字段写死，调用方选不了章。
     * 只做只读装配、不判据、不写医疗指引；门面 WorldModel.fractureErectionWitness 只转发本出口
     * （state/simulate/SimStep.kt:fractureErectionWitness）。八阶段不因这条只读出口多落一条 stage。
     */
    fun fractureErectionWitness(
        hardness: HardnessState? = null,
        reflex: ReflexEvent? = null,
    ): ErectionWitness {
        val a = hardness?.let { ErectionWitness.from810(it) }
        val b = reflex?.let { ErectionWitness.from926(it) }
        return ErectionWitness(
            hardness = a?.hardness,
            fullness = a?.fullness,
            source = b?.source,
        )
    }
    // ── 1419 射精链：只读出口（不进八阶段、不落账）────────────────────────────
    /**
     * 把 1419 射精链规格挂到推演引擎的**只读出口**，供世界模型门面读。
     *
     * 只做一次只读引用，不改变 [run] 的八段次序、不新增 stage、不写任何 SimLevel：
     * 射精链独立于硬度/节拍/液体档，不参与既有档位判定，仅作为可查询信息带出。
     * 真源：state/ejaculation/EjaculationChain.kt。
     */
    fun ejaculationChain(): EjaculationChainSpec = EjaculationChain.spec()

    // ── 957 高潮·不应期与风险细则：只读出口（不进八阶段、不落账） ──────────
    /**
     * 第九百五十七批 · 不应期/恢复/二次/胀痛/干涸/安全边界＋追加五档的只读判据出口。
     *
     * 真调 [AfterglowChecks.sceneLine]（六档表由 [afterglowSheet] 构造，缺档当场抛错），
     * 门面 WorldModel.afterglow 只转发本出口（state/simulate/SimStep.kt:afterglow）。
     * 只做一次只读判定，不改变 [run] 的八段次序、不新增 stage、不写任何 SimLevel；
     * 不应期只给档、不做医学、不给处置（E2/E3/E5）。未合依赖走 absent(pending:<号>)。
     */
    fun afterglow(c: AfterglowCase): String = AfterglowChecks.sceneLine(afterglowSheet(c), c)

    /** 957 基础六档表（E1）：档字段非空由类型保证，缺档/表外档在 AfterglowSheet 构造期拒绝。 */
    fun afterglowSheet(c: AfterglowCase): AfterglowSheet = AfterglowSheet.of(
        c.refractory, c.recovery, c.secondRound, c.pressureAche, c.dryness, c.safety,
    )

    /** 957 缺席依赖口径（未合单走 absent(pending:<号>)，不另造）：供门面与世界模型只读回显。 */
    fun afterglowPending(): String =
        listOf(AFTERGLOW_PENDING_CLIMAX, AFTERGLOW_PENDING_FREQUENCY).joinToString("｜")

    // ── 只读出口（911，不进八阶段） ──────────────────────────────────────

    /**
     * 第九百一十一批 · 活动频率档与全身差异的只读出口（不进八阶段、不落任何维）。
     *
     * 真读 [ACTIVITY_READ] 那一份表快照：五档、八类派生方向、775 十五子区映射（含 1429 阴囊）、阴囊弱相关。
     * 不自己拼方向、不写次数、不推出 libido（907 分离）、不做医学与行为建议。
     * 门面 WorldModel.activityFrequency() 只转发本出口（state/simulate/SimStep.kt:activityFrequency），
     * 三处取同一份引用。推演八阶段不因这条只读出口多落一条 stage。
     */
    fun activityFrequency(): ActivityView = ACTIVITY_READ

    // ── 916/1424 逆变换正交前提：只读出口（不进八阶段、不落维）────────────────
    /**
     * Transform3.inverse 的正交前提只读探针（不进八阶段、不落任何维）。
     *
     * 逆变换用转置当逆只在正交旋转下成立：构造期已由
     * [RotationValidator.isOrthonormal] 拦非正交/反射/非有限旋转；本出口把同一判定
     * 挂到推演引擎只读面，供世界模型门面 WorldModel.inversePremiseMet 只读查询。
     * 合法右手正交 ⇒ true；非正交/反射/非有限 ⇒ false。八阶段不因这条出口多落 stage。
     */
    fun inversePremiseMet(rotation: Rot3): Boolean = RotationValidator.isOrthonormal(rotation)

    // ── 1426 血流动力学给源：只读出口（不进八阶段、不落账）────────────────────

    /**
     * 把 1426 的血流动力学生产给源挂到推演引擎的**只读出口**，供世界模型门面读。
     *
     * 868 性刺激驱动（SexualDrive）→ [HemodynamicSource.inputFrom]（HemodynamicInput）→
     * ErectHemodynamics.evaluate → HemodynamicReading；drive 缺 ⇒ null（absent，不造默认档）。
     * 只做一次只读转发，不改变 [run] 的八段次序、不新增 stage、不写任何 SimLevel。
     */
    fun hemodynamicReadingFrom(drive: SexualDrive?): HemodynamicReading? =
        HemodynamicSource.readingFrom(drive)

    // ── 1436 868 性刺激驱动生产给源：只读出口（不进八阶段、不落账）──────────────

    /**
     * 把 1436 的生产给源挂到推演引擎的**只读出口**，供世界模型门面读。
     *
     * 上游已落刺激强度档（[StimulusReading]）→ [SexualDriveSource.driveFrom] → 868 [SexualDrive]
     * → [HemodynamicSource.inputFrom] → 1378 机制读数；reading 缺 ⇒ null（absent，不造默认档）。
     * 只做一次只读转发，不改变 [run] 的八段次序、不新增 stage、不写任何 SimLevel。
     */
    fun sexualDriveReadingFrom(reading: StimulusReading?): HemodynamicReading? =
        HemodynamicSource.readingFrom(SexualDriveSource.driveFrom(reading))

    /** 1436 生产给源的 868 SexualDrive 本体只读出口（供门面/测试核对逐档映射）。 */
    fun sexualDriveFrom(reading: StimulusReading?): SexualDrive? =
        SexualDriveSource.driveFrom(reading)

    // ── 1428 空间姿态：真实算的只读出口（八阶段内的消费在 stagePose）────────
    /**
     * 1428 空间姿态只读出口：转发 SpatialQueryWiring.poseVerdict（真实帧位姿 →
     * 916 FrameGraph/Transform3 → 917 SpatialQuery.distance/overlap → 判定）。
     * 只读查询、不新增 stage；八阶段中的真实消费在 stagePose（同一 verdict 进 read 与
     * PoseReading.spatial，拒答即整拍收口）。
     */
    fun spatialPoseVerdict(probe: SpatialPoseProbe): SpatialPoseReading =
        SpatialQueryWiring.poseVerdict(probe)

    /**
     * 1452 · 默认场景源的空间探针给源只读出口：转发 SceneSpatialPoseSource.line。
     * 只读一行、不进八阶段、不落账；门面 WorldModel.spatialPoseSource 读的就是它。
     */
    fun spatialPoseSourceLine(): String =
        com.example.zhengdao.baopu.worldmodel.SceneSpatialPoseSource.line()

    // ── 1430 用户画像真源：只读出口（不进八阶段、不落账）────────────────────

    /**
     * 把 1430 的 931 用户画像生产真源挂到推演引擎的**只读出口**，供世界模型门面读。
     *
     * 只从用户实际表达（自述／回话）取的八轴画像；缺轴 ⇒ absent 行（不造默认档）。
     * 这里只做一次只读转发，不改变 [run] 的八段次序、不新增 stage、不写任何 SimLevel。
     * 经中性口 [ProfileReadPort] 只读转发：不 import 画像类型、不碰文件类型
     * （B1 方向闸、Sim 禁字闸、R8「profile 不入推演」闸），只回显一行可核对的字样。
     */
    fun userValuesLine(rootPath: String?, nowMs: Long): String = ProfileReadPort.line(rootPath, nowMs)

    // ── 950 左右相拟真用户：只读出口（不进八阶段、不落账）────────────────────
    /**
     * 第九百五十批 · 左右相拟真用户的只读口径出口（三源证据/否决理由词表/三层 TTL/双相分工/冷启动/回看）。
     *
     * 经中性口 [SimulatedUserReadPort] 转发（画像包不直接入推演，守 R8）；只读、不猜、
     * 不替用户拍板，不改变 [run] 的八段次序、不新增 stage、不写任何 SimLevel。
     * 门面 WorldModel.simulatedUser() 只转发本出口（state/simulate/SimStep.kt:simulatedUserReading）。
     */
    fun simulatedUserReading(): String = SimulatedUserReadPort.line()

    // ── 932 决策负载度量：只读出口（不进八阶段、不落账）─────────────────────
    /**
     * 第九百三十二批 · 决策负载三读数口径的只读出口（decisionRounds / redundantInference /
     * suppressedPops：定义、口径、取数点与健康区间 20%–60%；<10% 或 >90% ⇒ 接歪了）。
     *
     * 经中性口 [DecisionLoadReadPort] 只读转发（画像包不直接入推演，守 R8）；只读口径行，
     * 不改左右相/调解器的判定、不新增综合评分、不做用户可见效率报告；不改变 [run] 的八段次序、
     * 不新增 stage、不写任何 SimLevel。
     * 门面 WorldModel.decisionLoad() 只转发本出口（state/simulate/SimStep.kt:decisionLoadReading）。
     */
    fun decisionLoadReading(): String = DecisionLoadReadPort.line()

    // ── 969 影子代理档：只读出口（不进八阶段、不落账）────────────────────────

    /**
     * 第九百六十九批 · 代理档的只读出口（不进八阶段、不落 SimLevel、不改任何档）。
     *
     * 只转发影子旁路生产者 [ProxyTierProducer.fromZone]（shadow/ProxyTierProducer.kt:
     * 读 731 ZoneState.shape.radius）；缺档返回 null，越界当场抛。
     * 门面 WorldModel.shadowProxyTier 只转发本出口
     * （state/simulate/SimStep.kt:shadowProxyTier），三处取同一份引用。
     * 推演八阶段不因这条只读出口多落一条 stage。
     */
    fun shadowProxyTier(zone: ZoneState): Int? = ProxyTierProducer.fromZone(zone)

    // ── 1437 真实场景装配：生产装配入口（只读出口 ×5；其中 1419 已由 ⑤ 段真消费）──────────
    /**
     * 1419 射精链的生产构造出口：转发 [EjaculationSource.readingFrom]（⑤ 段真调同一入口）。
     * 本拍真实读数（810 硬度＋868 刺激＋731 充血＋735 排出）→ [EjaculationReading]；
     * 缺任一链路读数 ⇒ null（absent，不造默认档）。只读查询，不新增 stage、不写任何 SimLevel。
     */
    fun ejaculationReadingFrom(beat: SimBeat): EjaculationReading? = EjaculationSource.readingFrom(beat)

    /** 911 装配入口：场景活动历史 → 活动频率档；history 缺 ⇒ null（只读查询，不进八阶段）。 */
    fun activityFreqFrom(history: SceneActivityHistory?): ActivityFreq? = SceneActivitySource.freqFrom(history)

    /** 924 装配入口：角色卡／体格读数 → WeightMassInput；缺项留空（只读查询，不进八阶段）。 */
    fun weightMassInputFrom(facts: BodySceneFacts?): WeightMassInput? = SceneWeightMassSource.inputFrom(facts)

    /** 784 装配入口：场景事实（658 疲劳＋735 排出/触发＋显式情境档）→ ClimaxCase（只读查询）。 */
    fun climaxCaseFrom(facts: ClimaxSceneFacts): ClimaxCase = SceneClimaxSource.caseFrom(facts)

    /** 957 装配入口：场景全量显式十一档 → AfterglowCase；缺任一档 ⇒ null（只读查询）。 */
    fun afterglowCaseFrom(facts: AfterglowSceneFacts?): AfterglowCase? = SceneAfterglowSource.caseFrom(facts)

    /** 1468 默认场景四字段真源的只读出口（不改上方 1437 五装配入口语义、不进八阶段）。 */
    fun defaultSceneInputsLine(): String = DefaultSceneInputs.line(WorldSimSceneSource.truePhysio())

    // ── 826 性欲档与梦遗（个体差异）：只读出口（不进八阶段、不落账）────────────

    /**
     * 性欲档／梦遗只读快照（826）：转发 DRIVE_READ
     * （state/drive/DriveSheet.kt:DRIVE_READ）。
     * 门面 WorldModel.drive() 只转发本出口（state/simulate/SimStep.kt:driveView），三处同一引用。
     * 只读查询：只给档与关系、不当次数（性欲档 ≠ 实际次数）、性欲 ≠ 能力、不做医学；
     * 八阶段不因这条只读出口多落一条 stage、不写任何 SimLevel。
     */
    fun driveView(): DriveView = DRIVE_READ

    /**
     * 性欲档／梦遗判据行（826）：转发 DriveChecks.sceneLine
     * （state/drive/DriveChecks.kt:sceneLine → DriveSheet.render），
     * 出门过 805 三道闸＋本包闸（DriveGuard.rejectCommon）。只读纯函数，不落维。
     */
    fun driveCase(c: DriveCase): String = DriveChecks.sceneLine(c)

    // ── 1440 SNN 生产接线做实：影子只读出口（不进八阶段、不落账、不改档）──────

    /**
     * 第一千四百四十批 · 64 神经元 SNN 影子（BrainShadow）的只读回显口。
     * 只转发 [BrainShadow.snapshotLine]（最近一次收工轮的真跑读数摘要；未跑/默认关 ⇒
     * `[SNN影子] absent`）。只读、不改状态、不新增 stage、不写任何 SimLevel。
     */
    fun snnShadow(): String = BrainShadow.snapshotLine()

    // ── 1470 SNN 跨进程状态持久化：只读出口（不进八阶段、不落账、不改档）──────────

    /**
     * 第一千四百七十批 · SNN 跨进程承载状态的只读回显口。
     * 只转发 [BrainShadow.carryStateLine]（ShadowCarry 状态摘要：版本/物类/落盘/状态/TTL；
     * 未触碰/已清 ⇒ `[SNN跨进程] absent`）。只读、不进八阶段、不写盘、不改判定。
     */
    fun snnCarry(): String = BrainShadow.carryStateLine()

    // ── 1445 真历史回放：只读出口（不进八阶段、不落账）────────────────────────
    /**
     * 第一千四百四十五批 · 776 真历史回放的只读出口。
     *
     * 经中性口 [ReflectReplayReadPort] 转发到 loop/reflect/ReflectHistoryService.replayLine：
     * 回放两端从「实际决策快照 / 真源当时可见版本 / 实际生效规则版本」三路独立读取，
     * 缺任一路 ⇒ absent 行，不记无差量。只读、不进八阶段、不写 SimLevel、不改判定。
     * 门面 WorldModel.reflectReplay 只转发本出口（state/simulate/SimStep.kt:reflectReplayLine）。
     */
    fun reflectReplayLine(rootPath: String?, decisionId: String, nowMs: Long): String =
        ReflectReplayReadPort.line(rootPath, decisionId, nowMs)

    /**
     * 第一千四百六十五批 · 回放落盘门禁只读出口。
     * 转发 [ReflectReplayReadPort.persistGateLine] → ReflectHistoryService.persistGateLine：
     * 只读回显「已落盘 / 落盘失败 / absent」，不落账、不改判定、不进八阶段。
     * 门面 WorldModel.reflectReplayGate 只转发本出口（state/simulate/SimStep.kt:reflectReplayGateLine）。
     */
    fun reflectReplayGateLine(rootPath: String?, decisionId: String, nowMs: Long): String =
        ReflectReplayReadPort.persistGateLine(rootPath, decisionId, nowMs)

    // ── 898 玩闹落点估计：只读出口（不进八阶段、不落账）──────────────────────

    /**
     * 第八百九十八批 · 玩闹落点估计只读出口（不进八阶段、不落 SimLevel、不改任何档）。
     *
     * 只转发 [PlayfulLanding.evaluate]（state/impact/PlayfulLanding.kt；内部调 727
     * ImpactTable.impact 三段映射，不改 727）；输入 null ⇒ null（absent，不造默认档）。
     * 门面 WorldModel.playfulLanding 只转发本出口
     * （state/simulate/SimStep.kt:playfulLanding），两处取同一份引用。
     * 不做医学判断；推演八阶段不因这条只读出口多落一条 stage。
     */
    fun playfulLanding(input: PlayfulInput?): PlayfulResult? =
        input?.let { PlayfulLanding.evaluate(it) }

    // ── 1446 审批写入可恢复事务：只读出口（不进八阶段、不落账、不恢复写盘）──────────

    /**
     * 第一千四百四十六批 · 776 审批写入可恢复事务的只读出口。
     * 经中性口 [EvoApprovalReadPort] 转发到 loop/evo/EvoApprovalTxn.statusLine：
     * 只读盘点未完成审批事务 / 无批准生效 / 重复生效 / 改动不符；不恢复、不写盘、不进八阶段。
     * 门面 WorldModel.approvalTxn 只转发本出口（state/simulate/SimStep.kt:evoApprovalTxnLine）。
     */
    fun evoApprovalTxnLine(rootPath: String?): String = EvoApprovalReadPort.line(rootPath)

    // ── 1469 人工审批入口：只读出口（不进八阶段、不落账、不批准/不驳回）──────────

    /**
     * 第一千四百六十九批 · 776 自进化待批提案的只读出口。
     * 经中性口 [EvoApprovalReadPort] 转发到 loop/evo/EvoApprovalUi.pendingLine：
     * 只读回显 PENDING_HUMAN 提案的三行卡（改什么/影响谁/反例几条）；人点批准/驳回不在此处。
     * 门面 WorldModel.evoPendingApprovals 只转发本出口
     * （state/simulate/SimStep.kt:evoPendingApprovalsLine）。
     */
    fun evoPendingApprovalsLine(rootPath: String?): String = EvoApprovalReadPort.pendingLine(rootPath)

    // ── 1463 提案 ID 唯一性：只读出口（不进八阶段、不落账、不写任何行）──────────

    /**
     * 第一千四百六十三批 · 776 提案 ID 唯一性的只读出口。
     * 经中性口 [EvoProposalReadPort] 转发到 loop/evo/EvoGovernance.proposalIdTaken：
     * 只读查该 ID 是否已入提案账（任何状态）；不写盘、不进八阶段、不改任何状态；
     * 路径空 ⇒ false，读盘失败/坏行 ⇒ true（1484 fail-closed，不可当未占用）。门面 WorldModel.evoProposalIdTaken 只转发本出口
     * （state/simulate/SimStep.kt:evoProposalIdTaken）。
     */
    fun evoProposalIdTaken(rootPath: String?, proposalId: String): Boolean =
        EvoProposalReadPort.taken(rootPath, proposalId)

    // ── 899 成年人肢体冲突受伤谱：只读出口（不进八阶段、不落账）──────────────

    /**
     * 第八百九十九批 · 成年人肢体冲突受伤谱只读出口（不进八阶段、不落 SimLevel、不改任何档）。
     *
     * 只转发 [ConflictInjury.evaluate]（state/impact/ConflictInjury.kt：先部位、再显伤/隐伤、
     * 最后后果；有意图冲突语境，可到 3 档但不写致命操作）；输入 null ⇒ null（absent，不造默认档）。
     * 门面 WorldModel.conflictInjury 只转发本出口；不做医学诊断/分级，不写行为指导与规避鉴定。
     * 推演八阶段不因这条只读出口多落一条 stage。
     */
    fun conflictInjury(input: ConflictInput?): ConflictResult? =
        input?.let { ConflictInjury.evaluate(it) }

    // ── 1447 CONFLICT 上浮门槛：只读出口（不进八阶段、不落账）──────────────
    /**
     * 把 1447 的生效参数 CONFLICT_SURFACE_MIN 挂到推演引擎的**只读出口**，供世界模型门面读。
     *
     * 只经中性口 [LoopParamReadPort] 传路径字符串、取回整数档（1/2/3）：
     * Sim 包不碰文件类型、不碰浮点（守 Sim 禁字闸）。账读不出/没人批过 ⇒ 默认 1。
     * 只做一次只读转发，不改变 [run] 的八段次序、不新增 stage、不写任何 SimLevel。
     */
    fun conflictSurfaceMin(rootPath: String?): Int = LoopParamReadPort.conflictSurfaceMin(rootPath)

    // ── 1451 队列消费闭环：只读出口（不进八阶段、不消费、不落账）────────────────

    /**
     * 第一千四百五十一批 · 776 队列消费闭环的只读出口。
     * 经中性口 [LoopQueueReadPort] 转发到 loop/LoopQueueStatus.line：
     * 只读回显错题/缺口两队列生命周期计数（待处理/处理中/已解/驳回）；不消费、不写盘、不进八阶段。
     * 门面 WorldModel.loopQueue 只转发本出口（state/simulate/SimStep.kt:loopQueueLine）。
     */
    fun loopQueueLine(rootPath: String?): String = LoopQueueReadPort.line(rootPath)

    // ── 1519 · 816 面部/发型：世界模型只读出口（⑥ 段真消费同一读口，不新增 stage）────────

    /** 单角色面部一行：真调 [FaceAssembly.line] → [com.example.zhengdao.baopu.state.face.FaceSheet.line]；缺 ⇒ absent(未声明)。 */
    fun faceLine(claims: List<FaceClaim>?): String = FaceAssembly.line(claims?.firstOrNull())

    /** 同场面部一行：真调 [FaceAssembly.sceneLine] → [com.example.zhengdao.baopu.state.face.FaceChecks.sceneLine]；空表 ⇒ absent。 */
    fun faceSceneLine(claims: List<FaceClaim>?): String = FaceAssembly.sceneLine(claims.orEmpty())

    /** 687 布料可见度只读出口：真调 [FabricVisibilitySource.verdictOf] → FabricVisibilityWire.grade；缺输入 ⇒ null（absent）。 */
    fun fabricVisibility(input: FabricSceneInput?): FabricVisibilityVerdict? = FabricVisibilitySource.verdictOf(input)

    /** 748 伤情后果只读出口：真调 [InjurySheet.evaluate]；缺输入 ⇒ null（absent，不补轻档）。 */
    fun injuryOutcome(input: InjuryInput?): InjuryOutcome? = input?.let { InjurySheet.evaluate(it) }

    /** 748 伤情后果唯一渲染行：真调 [InjurySource.line] → [InjurySheet.line]；缺输入 ⇒ 明确 absent。 */
    fun injuryLine(input: InjuryInput?): String = InjurySource.line(input)

    /** 875 裆部隆起只读出口：真调 [GroinSource.verdictOf] → GroinChecks.judge；缺输入 ⇒ null（absent）。 */
    fun groinVerdict(scene: GroinSceneInput?): GroinVerdict? = GroinSource.verdictOf(scene)

    /** 875 总装渲染行：真调 [GroinSource.line]，按 1514 输出轴分列引用；缺输入 ⇒ ""。 */
    fun groinLine(scene: GroinSceneInput?): String = GroinSource.line(scene)
}

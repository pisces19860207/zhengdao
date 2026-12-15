// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演的测试夹具。
//
// 关键：657/730/780 都是**真调**（不是手写档位）——657 给真跑的环境，730 给真跑的读数，
// 780 给真推的一步。835 的事件也是真结构（本级 CausalEvent），不是字符串拼出来的假账。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.bodyparts.BodyPart
import com.example.zhengdao.baopu.state.carryover.CarryoverLedger
import com.example.zhengdao.baopu.state.carryover.ClearCause
import com.example.zhengdao.baopu.state.carryover.JumpTier
import com.example.zhengdao.baopu.state.carryover.ResidueItem
import com.example.zhengdao.baopu.state.carryover.Slot
import com.example.zhengdao.baopu.state.carryover.SlotOrigin
import com.example.zhengdao.baopu.state.causal.CausalDim
import com.example.zhengdao.baopu.state.causal.CausalEvent
import com.example.zhengdao.baopu.state.causal.CausalKind
import com.example.zhengdao.baopu.state.causal.DelayedGrade
import com.example.zhengdao.baopu.state.causal.GradeWrite
import com.example.zhengdao.baopu.state.causal.InjuryMechanism
import com.example.zhengdao.baopu.state.causal.SiteRef
import com.example.zhengdao.baopu.state.causal.Span825
import com.example.zhengdao.baopu.state.cavity.ContactBucket
import com.example.zhengdao.baopu.state.environment.EnvironmentSolver
import com.example.zhengdao.baopu.state.environment.EnvironmentState
import com.example.zhengdao.baopu.state.fluid.DrynessGrade
import com.example.zhengdao.baopu.state.fluid.ElapsedBand
import com.example.zhengdao.baopu.state.fluid.EnvBand
import com.example.zhengdao.baopu.state.fluid.ExposureBand
import com.example.zhengdao.baopu.state.fluid.FluidBody
import com.example.zhengdao.baopu.state.fluid.FluidStep
import com.example.zhengdao.baopu.state.fluid.FluidTempGrade
import com.example.zhengdao.baopu.state.fluid.GradeRead
import com.example.zhengdao.baopu.state.fluid.ViscosityGrade
import com.example.zhengdao.baopu.state.fluid.VolumeGrade
import com.example.zhengdao.baopu.state.geometry.PoseGateState
import com.example.zhengdao.baopu.state.impact.ForceKind
import com.example.zhengdao.baopu.state.impact.ImpactSite
import com.example.zhengdao.baopu.state.surfaceflow.FlowPosture
import com.example.zhengdao.baopu.state.surfaceflow.SurfaceFlowClaim
import com.example.zhengdao.baopu.state.surfaceflow.WaterSource
import com.example.zhengdao.baopu.state.thermo.CremasterTrigger
import com.example.zhengdao.baopu.state.thermo.Direction
import com.example.zhengdao.baopu.state.thermo.HumidityBand
import com.example.zhengdao.baopu.state.thermo.Medium
import com.example.zhengdao.baopu.state.thermo.Posture
import com.example.zhengdao.baopu.state.thermo.ThermalBand
import com.example.zhengdao.baopu.state.thermo.ThermoInput
import com.example.zhengdao.baopu.state.thermo.WindBand

internal object SimScenarios {

    /** 657 真跑：午后 34 ℃、湿度 80%、中活动 ⇒ 产汗与体感都被推高。 */
    val HOT_ENV: EnvironmentState = EnvironmentSolver.solve(
        latitudeDeg = 23.0,
        dayOfYear = 200,
        trueSolarTimeH = 14.0,
        beaufort = 2,
        windDirDeg = 90.0,
        tempC = 34.0,
        rhPct = 80.0,
        activity = 3,
        sandMoistureGrade = 1,
    )

    /** 657 真跑：清晨 12 ℃、湿度 40% ⇒ 产汗低、日照弱。 */
    val COOL_ENV: EnvironmentState = EnvironmentSolver.solve(
        latitudeDeg = 23.0,
        dayOfYear = 200,
        trueSolarTimeH = 7.0,
        beaufort = 2,
        windDirDeg = 90.0,
        tempC = 12.0,
        rhPct = 40.0,
        activity = 1,
        sandMoistureGrade = 0,
    )

    /** 730 的热入参（垂度被推到 2 档）。步长必须显式写 1。 */
    fun thermoHot(sweat: Int = 2, steps: Int = SimClock.STEP): ThermoInput = ThermoInput(
        thermal = ThermalBand.HOT,
        humidity = HumidityBand.HUMID,
        wind = WindBand.STILL,
        medium = Medium.NONE,
        posture = Posture.STAND,
        trigger = CremasterTrigger.NONE,
        turgor = Direction.FLAT,
        sweatGrade = sweat,
        steps = steps,
    )

    /** 730 的冷入参（垂度被压到 0 档，且提睾触发）。 */
    fun thermoCold(steps: Int = SimClock.STEP): ThermoInput = ThermoInput(
        thermal = ThermalBand.COOL,
        humidity = HumidityBand.DRY,
        wind = WindBand.WINDY,
        medium = Medium.NONE,
        posture = Posture.STAND,
        trigger = CremasterTrigger.COLD,
        turgor = Direction.FLAT,
        sweatGrade = 0,
        steps = steps,
    )

    /** 780 的起点：一点量、偏稀、常温、湿润。 */
    fun fluidStart(): FluidBody = FluidBody(
        volume = GradeRead(VolumeGrade.TRACE, emptyList()),
        viscosity = GradeRead(ViscosityGrade.THIN, emptyList()),
        temperature = GradeRead(FluidTempGrade.MILD, emptyList()),
        dryness = GradeRead(DrynessGrade.WET, emptyList()),
    )

    /** 780 的一步：许久＋迎风＋凉干 ⇒ 干得最狠的一步。 */
    fun fluidDry(): FluidStep = FluidStep(
        elapsed = ElapsedBand.LONG,
        exposure = ExposureBand.AIRFLOW,
        env = EnvBand.COOL_DRY,
        event = com.example.zhengdao.baopu.state.fluid.EventKind.NONE,
    )

    /** 806 的一份合法 claim：外部水、站立、无数字无单位。 */
    fun rainClaim(): SurfaceFlowClaim = SurfaceFlowClaim(
        source = WaterSource.EXTERNAL,
        posture = FlowPosture.STANDING,
        note = "淋了一阵",
    )

    /** 806 的一份必红 claim：汗却不给分区读数。 */
    fun badSweatClaim(): SurfaceFlowClaim = SurfaceFlowClaim(
        source = WaterSource.SWEAT,
        posture = FlowPosture.STANDING,
        note = "出了点汗",
    )

    /** 姿态与受力：725 的档 3/3、686 的接触档、901 的出口三态，外加一次挤压。 */
    fun poseWithCompression(joint: Int = 3, com: Int = 3): PoseTick = PoseTick(
        joint = joint,
        com = com,
        contact = ContactBucket.FEW,
        gate = PoseGateState.OK,
        violations = 0,
        hits = listOf(ForceHit(ForceKind.COMPRESSION, ImpactSite.GLANS)),
    )

    /** 只有姿态、没有受力的一拍。 */
    fun poseQuiet(): PoseTick = PoseTick(
        joint = 3,
        com = 3,
        contact = ContactBucket.ZERO,
        gate = PoseGateState.OK,
    )

    /** 姿态：关节 3、重心 2（用来与 835 步态的关节 4／重心 2 各撞一条、各让一条）。 */
    fun poseJointCom(): PoseTick = PoseTick(
        joint = 3,
        com = 2,
        contact = ContactBucket.ZERO,
        gate = PoseGateState.OK,
    )

    /** 835 的一条根事件：受伤，写伤情 1 档，滞后项跨日才回零。 */
    fun strikeEvent(): CausalEvent = CausalEvent(
        eventId = "s1",
        parentEventId = null,
        at = 0,
        kind = CausalKind.STRIKE,
        site = SiteRef.Part(BodyPart.THIGH),
        intensity = 2,
        mechanism = InjuryMechanism.BLUNT,
        immediate = listOf(GradeWrite.to(CausalDim.SITE_INJURY, 1)),
        delayed = listOf(DelayedGrade(GradeWrite.to(CausalDim.SITE_INJURY, 0), Span825.CROSS_DAY)),
        note = "夹具：钝击一次",
    )

    /** 835 的步态事件：把关节角推到 4 档（与 725 的 3 档撞车时就是冲突）。 */
    fun gaitEvent(joint: Int = 4): CausalEvent = CausalEvent(
        eventId = "g1",
        parentEventId = "s1",
        at = 1,
        kind = CausalKind.GAIT,
        site = SiteRef.Part(BodyPart.THIGH),
        intensity = 1,
        immediate = listOf(GradeWrite.to(CausalDim.POSE_JOINT, joint), GradeWrite.to(CausalDim.POSE_COM, 2)),
        note = "夹具：伤后步态",
    )

    /** 三拍常规推演：环境＋温湿＋液体＋汗流＋姿态，第三拍来一次事件。 */
    fun beats3(): List<SimBeat> = listOf(
        SimBeat(
            env = HOT_ENV,
            thermo = thermoHot(),
            fluid = fluidDry(),
            flow = rainClaim(),
            pose = poseQuiet(),
        ),
        SimBeat(
            env = HOT_ENV,
            thermo = thermoHot(),
            fluid = fluidDry(),
            pose = poseQuiet(),
        ),
        SimBeat(
            env = COOL_ENV,
            thermo = thermoCold(),
            events = listOf(strikeEvent()),
        ),
    )

    /** 起点：带一份液体体（首场就有"上一拍的体"）。 */
    fun start(): SceneState = SceneState.start(fluid = fluidStart())

    // ── 825 的夹具 ────────────────────────────────────────────────────

    /** 上一场：只剩一道抓痕（损伤与痕迹＝有值）。 */
    fun carryBefore(): CarryoverLedger = CarryoverLedger.of(
        ResidueItem.ordered().map { item ->
            if (item == ResidueItem.INJURY) {
                Slot.Present(item, "三道抓痕", SlotOrigin.OBSERVED)
            } else {
                Slot.Absent(item, "夹具只记损伤这一项")
            }
        },
    )

    /** 下一场：伤口凭空没了（清成「结清」）——825 的 F2，必须判红。 */
    fun carryVanished(): CarryoverLedger = CarryoverLedger.of(
        ResidueItem.ordered().map { item ->
            if (item == ResidueItem.INJURY) {
                Slot.Cleared(item, ClearCause.SETTLED, "睡一夜就好了")
            } else {
                Slot.Absent(item, "夹具只记损伤这一项")
            }
        },
    )

    /** 下一场：结痂还在（有值）——合法的承上。 */
    fun carryKept(): CarryoverLedger = CarryoverLedger.of(
        ResidueItem.ordered().map { item ->
            if (item == ResidueItem.INJURY) {
                Slot.Present(item, "结了薄痂，还在", SlotOrigin.CARRIED)
            } else {
                Slot.Absent(item, "夹具只记损伤这一项")
            }
        },
    )

    /** 跨场一拍：一夜睡眠，下一场清单由调用方给（走 825 的复核口）。 */
    fun overnightBeat(incoming: CarryoverLedger): SimBeat = SimBeat(
        carry = CarryoverBeat(tier = JumpTier.OVERNIGHT, incoming = incoming),
    )
}
// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：一拍要什么。
//
// **引擎不发明事件，只调度事件**。所以"这一拍发生了什么"全部由调用方给（[SimBeat]），
// 引擎只负责按固定顺序把它们交给既有部件，再把各部件的产出收进同一条 trace。
//
// 八个口与调度表的八段一一对应（892 的六步 ＋ 1347 的"阴茎状态" ＋ 1357 的"体表与整体状态"），缺哪个就记哪个"本拍没有输入"——**不拿默认值补**：
//   ① [SimBeat.env] 给 657 一次求解的整体产出（`EnvironmentState`，834 的 `EnvironmentInput` 同一形状）
//   ② [SimBeat.thermo] 给 730 的一拍入参（`steps` 必须显式写 1）
//   ③ [SimBeat.flow] 给 806 一次判定、[SimBeat.fluid] 给 780 一步变化
//   ④ [SimBeat.pose] 给 725 的档、686 的接触档、901 的出口三态、727 的作用力清单
//   ⑤ [SimBeat.penile] 给 810 的五行表、926 的一次反射、731 的一个区级现值（阴茎状态步）
//      1378 的 [SimBeat.hemodynamics] 只作机制输入（流入→回流受阻→内压→硬度），不改 810 判定
//      1426 的 [SimBeat.sexualDrive] 是 1378 的生产给源（868 性刺激驱动 → 动脉流入档；缺驱动 absent）
//   ⑥ [SimBeat.surface] 给 827/883/728/929/658（1072 仅嵌顿路径触发）的体表与整体输入（1357 新补）
//   ⑦ [SimBeat.events] 给 835 的事件（本拍新发生的）
//   ⑧ [SimBeat.carry] 给 825 的一次跳跃（跨场时才有）
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.science.bio.circulation.HemodynamicInput
import com.example.zhengdao.baopu.state.carryover.CarryoverLedger
import com.example.zhengdao.baopu.state.carryover.JumpTier
import com.example.zhengdao.baopu.state.carryover.ResidueItem
import com.example.zhengdao.baopu.state.cavity.ContactBucket
import com.example.zhengdao.baopu.state.causal.CausalEvent
import com.example.zhengdao.baopu.state.environment.EnvironmentState
import com.example.zhengdao.baopu.state.erect.SexualDrive
import com.example.zhengdao.baopu.state.face.FaceClaim
import com.example.zhengdao.baopu.state.fluid.FluidStep
import com.example.zhengdao.baopu.state.geometry.PoseGateState
import com.example.zhengdao.baopu.state.impact.ForceKind
import com.example.zhengdao.baopu.state.impact.ImpactSite
import com.example.zhengdao.baopu.state.prepuce.AreaLevel
import com.example.zhengdao.baopu.state.prepuce.SkinAmount
import com.example.zhengdao.baopu.state.projection.GroinSceneInput
import com.example.zhengdao.baopu.state.relation.RelationSheet
import com.example.zhengdao.baopu.state.surfaceflow.SurfaceFlowClaim
import com.example.zhengdao.baopu.state.thermo.RealThermoInputs
import com.example.zhengdao.baopu.state.thermo.ThermoInput
import com.example.zhengdao.baopu.worldmodel.SpatialPoseProbe

/**
 * 一次作用力：七类力之一 ＋ 十三子区之一 ＋ 覆盖位／皮量（可空）。
 * 字段与 727 `ImpactMatrix.cell` 的签名逐字一致——本包只是搬运，不另立参数。
 */
internal data class ForceHit(
    val force: ForceKind,
    val site: ImpactSite,
    val coverage: AreaLevel? = null,
    val skin: SkinAmount? = null,
)

/**
 * 姿态与受力这一拍要给的东西。
 *
 * [joint] / [com] 是 725 的 L1..L5 档（可空＝这一拍没给）；[contact] 是 686 的接触档；
 * [gate] 是 901 的姿态出口三态；[hits] 是这一拍施加的作用力（727 查矩阵）。
 * **不给 655/686 的连续几何**：本引擎是档位级，几何内核的入口要 Vec3 与 Double，
 * 那是 655/686 自己的事；这里只收它们已经算好的档（见 `SimParts` 的边界注）。
 *
 * 726 摆动的位在 [hits] 之后、本步之内（裁定②：子部件或半步，档位级、无积分器）；
 * 合入前这一格由 [SimPending.SWAY_726] 每拍标一行缺项，不拿别的件顶。
 */
internal data class PoseTick(
    val joint: Int? = null,
    val com: Int? = null,
    val contact: ContactBucket? = null,
    val gate: PoseGateState? = null,
    val violations: Int = 0,
    val hits: List<ForceHit> = emptyList(),
    /** 1428 空间探针：真实帧位姿＋两个局部凸体；null＝本拍没给空间计算输入（不拿单位位姿顶）。 */
    val spatial: SpatialPoseProbe? = null,
)

/**
 * 跨场这一拍：825 的一次跳跃。
 *
 * 两条路，走哪条由调用方给：
 *   · [incoming] 为空 ⇒ **引擎替它推**：调 `CarryoverChecks.applyJump`，按十项 × 留存列往后走一格；
 *   · [incoming] 给了 ⇒ **引擎替它复核**：调 `CarryoverChecks.review`，凭空消失／补默认值一律判红。
 *
 * [tier] 是四档之一（同一场内／数小时／一夜／多日）；[established] 是"下游已定值"，825 的 R4 说它优先。
 * [relation] 是 670/747 的关系单：步⑥ 只读它，把 [RelationSheet.summaryLine] 接进 825 的
 * `WARMTH`（情绪与关系余温）作为下游已定值；显式写进 [established] 的 WARMTH 仍优先。
 */
internal data class CarryoverBeat(
    val tier: JumpTier,
    val incoming: CarryoverLedger? = null,
    val established: Map<ResidueItem, String> = emptyMap(),
    val relation: RelationSheet? = null,
)

/** 一拍的输入。八个口都可缺——缺就是"这一拍没有这一路"，不是"这一路等于零"。 */
internal data class SimBeat(
    val env: EnvironmentState? = null,
    val thermo: ThermoInput? = null,
    /**
     * 1518 P2 真实七机制输入：来自 834 快照＋1369/1468/727 真源；
     * 缺省 null＝本拍没给真源（不补默认档）。只有 P2 开关打开时才被 [SimStep] 消费。
     */
    val thermoP2: RealThermoInputs? = null,
    val fluid: FluidStep? = null,
    val flow: SurfaceFlowClaim? = null,
    val pose: PoseTick? = null,
    val penile: PenileTick? = null,
    /** 1378 血流动力学 v0 机制输入；只进读数/note，不写 810 的 PENILE_EHS，也不改 868 的时间进程。 */
    val hemodynamics: HemodynamicInput? = null,
    /**
     * 1426 生产给源：868 性刺激驱动（SexualDrive，四档）。
     * 缺省 null＝本拍没给 ⇒ 1378 整条链 absent，**不造 BASAL 默认档**；显式 [hemodynamics] 优先。
     */
    val sexualDrive: SexualDrive? = null,
    /**
     * 1436 生产给源：上游（场景/刺激事件/人物卡）已落好的刺激强度档（level 0..3 + 依据 + 载体）。
     * 缺省 null＝本拍没给 ⇒ 不生产 SexualDrive；显式 [sexualDrive] 与 [hemodynamics] 均优先。
     * 只在两者都缺时由 [SexualDriveSource.driveFrom] 生产；仍缺 ⇒ absent。
     */
    val stimulusReading: StimulusReading? = null,
    val surface: SurfaceTick? = null,
    /** 1519 · 816 角色档案面部断言（本拍场上的 FaceClaim 列表）；null＝本拍未给，走 FaceAssembly 档案索引，仍缺 ⇒ absent(未声明)。 */
    val faceClaims: List<FaceClaim>? = null,
    /** 1519 · 687 本拍面料/姿态读数；null＝本拍未给 ⇒ absent，不补默认面料/站姿。 */
    val fabric: FabricSceneInput? = null,
    /** 1519 · 748 本拍受击场景输入（775 子区＋727 冲击档）；null＝本拍未给 ⇒ 明确 absent。 */
    val injury: InjurySceneInput? = null,
    /** 1519 · 875 本拍裆部隆起场景输入（775 冻结子区＋875 证据包）；null＝本拍未给 ⇒ 不写 875 读数。 */
    val groin: GroinSceneInput? = null,
    val events: List<CausalEvent> = emptyList(),
    val carry: CarryoverBeat? = null,
)

// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百八十三批 · 世界模型统一入口（门面）：四个口只转发，不重写。
//
// 2026-12-15 裁定（1183）：「只建门面（calc/verify/rehearse/simulate），只转发不重写；
// 先盘清单再逐步收编；新代码绕过门面即红；收编前后输出逐字相同」。
// 不合并能力，只合并入口——影子预演与世界推演引擎仍分开。
//
// 四个口分别转给谁（file:行，本仓内可执行真源）：
//   calc     → calc/CalcEngine.kt:21            CalcEngine.evaluate
//   verify   → verify/ArtifactVerifier.kt:48    ArtifactVerifier.check
//   rehearse → agent/RehearsalRunner.kt:63      RehearsalRunner.run
//   simulate → state/simulate/SimEngine.kt:39   SimEngine.advance（892 唯一推演口）
//   fracture → state/simulate/SimStep.kt:fractureRupture  （910 白膜破裂判定表只读口，第五口）
//   afterglow → state/simulate/SimStep.kt:afterglow        （957 不应期与风险细则只读口）
//   drive → state/simulate/SimStep.kt:driveView            （826 性欲档与梦遗只读口）
//   driveLine → state/simulate/SimStep.kt:driveCase        （826 判据行只读口）
//   fractureSourceProof → state/simulate/SimStep.kt:fractureSourceProof （910 判据⑥来源证明只读口）
//   fractureErectionWitness → state/simulate/SimStep.kt:fractureErectionWitness
//                      （910/1435 生产读口：810/926 生产对象经只读盖章口装配带出处见证）
//   inversePremiseMet → state/simulate/SimStep.kt:inversePremiseMet （916/1424 逆变换正交前提只读口）
//   hemodynamicsFrom → state/simulate/SimStep.kt:hemodynamicReadingFrom
//                      （1426 血流给源口；生产构造点 state/simulate/HemodynamicSource.kt:inputFrom）
//   simulatedUser → state/simulate/SimStep.kt:simulatedUserReading （950 左右相拟真用户只读口）
//   decisionLoad → state/simulate/SimStep.kt:decisionLoadReading （932 决策负载三读数口径只读口）
//   sexualDriveFrom → state/simulate/SimStep.kt:sexualDriveFrom / sexualDriveReadingFrom
//                      （1436 868 性刺激驱动生产给源口；生产构造点 state/simulate/SexualDriveSource.kt:driveFrom）
//   ejaculationReadingFrom → state/simulate/SimStep.kt:ejaculationReadingFrom
//                      （1437 真实场景装配：1419 生产构造点 state/simulate/SceneAssembly.kt:EjaculationSource.readingFrom）
//   activityFrequencyFrom / weightMassInputFrom / climaxCaseFrom / afterglowCaseFrom
//                      → state/simulate/SimStep.kt:activityFreqFrom 等（1437 装配入口，源 state/simulate/SceneAssembly.kt）
//   playfulLanding → state/simulate/SimStep.kt:playfulLanding
//                      （898 玩闹落点估计口；生产构造点 state/impact/PlayfulLanding.kt:evaluate，
//                       内部调 727 ImpactTable.impact 三段映射，不改 727）
//   conflictInjury → state/simulate/SimStep.kt:conflictInjury
//                      （899 成年人肢体冲突受伤谱只读口；生产构造点 state/impact/ConflictInjury.kt:evaluate）
//   conflictSurfaceMin → state/simulate/SimStep.kt:conflictSurfaceMin （1447 生效参数只读口）
//   evoProposalIdTaken → state/simulate/SimStep.kt:evoProposalIdTaken （1463 提案 ID 唯一性只读口）
//   faceLine / faceSceneLine → state/simulate/SimStep.kt:faceLine / faceSceneLine
//                      （1519 · 816 面部/发型只读口；生产读口 FaceAssembly → FaceSheet/FaceChecks）
//   fabricVisibility → state/simulate/SimStep.kt:fabricVisibility
//                      （1519 · 687 布料可见度只读口；生产给源 FabricVisibilitySource → FabricVisibilityWire）
//   injuryOutcome / injuryLine → state/simulate/SimStep.kt:injuryOutcome / injuryLine
//                      （1519 · 748 伤情后果只读口；生产给源 InjurySource → InjurySheet；清 pending:748）
//   groinVerdict / groinLine → state/simulate/SimStep.kt:groinVerdict / groinLine
//                      （1519 · 875 裆部隆起只读口；生产给源 GroinSource → GroinChecks；1514 两轴隔离）
//
// 边界：本件不写任何判定、不重排阶段、不加减系数；simulate 只转发 892.advance，
// 1347/1357/835/825 的调度都在 892 的 SimStep 里，门面不重复一遍。
// 910 的 fracture 口只转发只读出口，不进八阶段、不写医疗指引（正反两侧都不写）。
package com.example.zhengdao.baopu.worldmodel

import com.example.zhengdao.baopu.agent.EnvReading
import com.example.zhengdao.baopu.agent.RehearsalPlan
import com.example.zhengdao.baopu.agent.RehearsalReport
import com.example.zhengdao.baopu.agent.RehearsalRunner
import com.example.zhengdao.baopu.body.FabricVisibilityVerdict
import com.example.zhengdao.baopu.calc.CalcAnswer
import com.example.zhengdao.baopu.calc.CalcEngine
import com.example.zhengdao.baopu.state.activity.ActivityFreq
import com.example.zhengdao.baopu.state.activity.ActivityView
import com.example.zhengdao.baopu.state.anatomy.AdmittedParameters
import com.example.zhengdao.baopu.state.anatomy.ConstraintFinding
import com.example.zhengdao.baopu.state.anatomy.ConstraintInput
import com.example.zhengdao.baopu.state.anatomy.Resolution
import com.example.zhengdao.baopu.state.anatomy.ShapePrimitive
import com.example.zhengdao.baopu.state.anatomy.TopologyRelations
import com.example.zhengdao.baopu.state.climax.ClimaxCase
import com.example.zhengdao.baopu.state.drive.DriveCase
import com.example.zhengdao.baopu.state.drive.DriveView
import com.example.zhengdao.baopu.state.erect.AfterglowCase
import com.example.zhengdao.baopu.state.erect.HardnessState
import com.example.zhengdao.baopu.state.erect.PremonitionCase
import com.example.zhengdao.baopu.state.erect.ReflexEvent
import com.example.zhengdao.baopu.state.erect.SexualDrive
import com.example.zhengdao.baopu.science.bio.circulation.ErectHemodynamics
import com.example.zhengdao.baopu.science.bio.circulation.HemodynamicInput
import com.example.zhengdao.baopu.science.bio.circulation.HemodynamicProvenance
import com.example.zhengdao.baopu.science.bio.circulation.HemodynamicReading
import com.example.zhengdao.baopu.state.impact.ConflictInput
import com.example.zhengdao.baopu.state.impact.ConflictResult
import com.example.zhengdao.baopu.state.impact.ErectionWitness
import com.example.zhengdao.baopu.state.impact.FractureView
import com.example.zhengdao.baopu.state.bodyparts.WeightMassInput
import com.example.zhengdao.baopu.state.impact.PlayfulInput
import com.example.zhengdao.baopu.state.impact.PlayfulResult
import com.example.zhengdao.baopu.state.injury.InjuryInput
import com.example.zhengdao.baopu.state.injury.InjuryOutcome
import com.example.zhengdao.baopu.state.projection.GroinSceneInput
import com.example.zhengdao.baopu.state.projection.GroinVerdict
import com.example.zhengdao.baopu.state.bodyparts.WeightMassView
import com.example.zhengdao.baopu.state.ejaculation.EjaculationReading
import com.example.zhengdao.baopu.state.ejaculation.EjaculationChainSpec
import com.example.zhengdao.baopu.state.face.FaceClaim
import com.example.zhengdao.baopu.state.geometry.Rot3
import com.example.zhengdao.baopu.state.simulate.AfterglowSceneFacts
import com.example.zhengdao.baopu.state.simulate.BodySceneFacts
import com.example.zhengdao.baopu.state.simulate.ClimaxSceneFacts
import com.example.zhengdao.baopu.state.simulate.FabricSceneInput
import com.example.zhengdao.baopu.state.simulate.SceneActivityHistory
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.StimulusReading
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimClock
import com.example.zhengdao.baopu.state.simulate.SimEngine
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.zone.ZoneState
import com.example.zhengdao.baopu.verify.ArtifactVerifier
import com.example.zhengdao.baopu.verify.Finding
import java.io.File

/** 世界模型统一入口（1183 门面）。全 internal，公开面零变化。 */
internal object WorldModel {

    /** calc 口：转发 988 的 CalcEngine.evaluate（calc/CalcEngine.kt:21）。 */
    fun calc(expression: String): CalcAnswer = CalcEngine.evaluate(expression)

    /** verify 口：转发收尾验收器 ArtifactVerifier.check（verify/ArtifactVerifier.kt:48）。 */
    fun verify(root: File, touched: Collection<String>): List<Finding> = ArtifactVerifier.check(root, touched)

    /** rehearse 口：转发军师预演 RehearsalRunner.run（agent/RehearsalRunner.kt:63）；影子预演仍另走各入口。 */
    fun rehearse(
        plan: RehearsalPlan,
        cacheRoot: File,
        env: EnvReading,
        availableBytes: Long,
        stop: () -> Boolean = { false },
    ): RehearsalReport = RehearsalRunner.run(plan, cacheRoot, env, availableBytes, stop)

    /** simulate 口：只转发 892 的唯一推演口 SimEngine.advance（state/simulate/SimEngine.kt:39）。 */
    fun simulate(
        initial: SceneState,
        beats: List<SimBeat>,
        maxSteps: Int = SimClock.MAX_STEPS,
    ): SimRun = SimEngine.advance(initial, beats, maxSteps)

    /**
     * coord 口（916 G-1）：坐标契约的只读回显口，转发 CoordWiring（worldmodel/CoordWiring.kt:22）。
     * 只读、不改状态、不重写 892 的任何一步；消费方经门面可读 G-1 契约。
     */
    fun coord(): String = CoordWiring.identityLine()

    /**
     * spatial 口（917 G-3）：统一 SpatialQuery 契约只读回显，
     * 转发 SpatialQueryWiring（worldmodel/SpatialQueryWiring.kt:19）。
     */
    fun spatial(): String = SpatialQueryWiring.identityLine()

    /**
     * spatialEpa 口（1423 · 917 异常语义）：EPA 四态＋执行异常态的只读契约行，
     * 转发 SpatialQueryWiring（worldmodel/SpatialQueryWiring.kt:62），不改既有口语义。
     * 消费者据此区分「数值求解失败（NonConverged）」与「几何接触（Success）」。
     */
    fun spatialEpa(): String = SpatialQueryWiring.epaLine()

    /**
     * anatomy 口：只读转发 918 拓扑（state/simulate/SimStep.kt:anatomyTopology →
     * state/anatomy/DeclaredTopologyGraph.kt）。不改四口门面语义，只是世界模型多一条只读查询。
     */
    fun anatomy(): TopologyRelations = SimStep.anatomyTopology()

    /**
     * anatomyShape 口（1427）：918 ShapeAdapter 的只读转发口，
     * 转发 SimStep.anatomyShape（state/simulate/SimStep.kt:anatomyShape →
     * state/anatomy/DeclaredShapeAdapter.kt）。只读、不改状态、不重写 892 的任何一步；
     * 不做坐标与拓扑推断。
     */
    fun anatomyShape(parameters: AdmittedParameters): Resolution<List<ShapePrimitive>> =
        SimStep.anatomyShape(parameters)

    /**
     * anatomyConstraints 口（1427）：918 ConstraintEngine 的只读转发口，
     * 转发 SimStep.anatomyConstraints（state/simulate/SimStep.kt:anatomyConstraints →
     * state/anatomy/DeclaredConstraintEngine.kt）。只读查询，不进八阶段、不写状态；拓扑 ≠ 碰撞。
     */
    fun anatomyConstraints(input: ConstraintInput): Resolution<List<ConstraintFinding>> =
        SimStep.anatomyConstraints(input)

    /** 血流动力学口（1378）：只转发 ErectHemodynamics.evaluate（science/bio/circulation/ErectHemodynamics.kt）。 */
    fun hemodynamics(input: HemodynamicInput): HemodynamicReading = ErectHemodynamics.evaluate(input)

    /** 血流动力学来源与适用范围：只转发 ErectHemodynamics.PROVENANCE（1378 R3）。 */
    fun hemodynamicProvenance(): HemodynamicProvenance = ErectHemodynamics.PROVENANCE

    /**
     * 血流动力学给源口（1426）：868 性刺激驱动（SexualDrive）→ 1378 动脉流入档 → 机制读数。
     * 只转发 SimStep.hemodynamicReadingFrom（state/simulate/SimStep.kt:hemodynamicReadingFrom；
     * 生产构造点 HemodynamicSource.inputFrom，state/simulate/HemodynamicSource.kt）；
     * drive 缺 ⇒ null（absent，不造默认档）。
     */
    fun hemodynamicsFrom(drive: SexualDrive?): HemodynamicReading? = SimStep.hemodynamicReadingFrom(drive)

    /**
     * 868 性刺激驱动生产给源口（1436）：上游已落刺激强度档 → 868 SexualDrive。
     *
     * 只转发 SimStep.sexualDriveFrom（state/simulate/SimStep.kt:sexualDriveFrom；生产构造点
     * SexualDriveSource.driveFrom，state/simulate/SexualDriveSource.kt）；
     * reading 缺 ⇒ null（absent，不造默认档）。与 1426 的 hemodynamicsFrom 同链、不并 1432 运动给源。
     */
    fun sexualDriveFrom(reading: StimulusReading?): SexualDrive? = SimStep.sexualDriveFrom(reading)

    /**
     * 868 性刺激驱动生产给源 → 1378 读数的门面口（1436）：转发 SimStep.sexualDriveReadingFrom。
     * reading 缺 ⇒ null（absent）。
     */
    fun sexualDriveHemodynamicsFrom(reading: StimulusReading?): HemodynamicReading? =
        SimStep.sexualDriveReadingFrom(reading)

    /**
     * semenPremonition 口（1022）：射精前兆三征只读转发，
     * 转发 SimStep.semenPremonition（state/simulate/SimStep.kt:semenPremonition → PremonitionChecks.sceneLine）。
     * 只读查询，不改四口门面语义，不进八阶段；signs＋inference 两栏由 PremonitionCase.render 出。
     */
    fun semenPremonition(c: PremonitionCase): String = SimStep.semenPremonition(c)

    /**
     * fracture 口（910）：只转发 SimStep.fractureRupture()（state/simulate/SimStep.kt:fractureRupture）。
     * 白膜破裂判定表的只读视图：三条前置、五类现象、命名纠正、775 口径。不进八阶段、不写医疗指引。
     */
    fun fracture(): FractureView = SimStep.fractureRupture()

    /**
     * fractureSourceProof 口（910 · 1425 修复）：判据⑥ 勃起来源证明的只读口，
     * 只转发 SimStep.fractureSourceProof（state/simulate/SimStep.kt:fractureSourceProof）。
     * 见证每个读数须带 810/926 出处；缺出处/伪造/空见证 ⇒ false。不进八阶段、不写医疗指引。
     */
    fun fractureSourceProof(w: ErectionWitness): Boolean = SimStep.fractureSourceProof(w)

    /**
     * fractureErectionWitness 口（910 · 1435）：810/926 生产读数的真实装配口，
     * 只转发 SimStep.fractureErectionWitness（state/simulate/SimStep.kt:fractureErectionWitness）。
     * 接收 810 的 [HardnessState]/926 的 [ReflexEvent] 生产对象，走只读盖章口装配带出处见证；
     * 批号由读口写死、调用方选不了章。不进八阶段、不写医疗指引。
     */
    fun fractureErectionWitness(
        hardness: HardnessState? = null,
        reflex: ReflexEvent? = null,
    ): ErectionWitness = SimStep.fractureErectionWitness(hardness, reflex)

    /**
     * pelvicFrame 口（919 G1）：骨盆参考系与区域锚点的只读回显口，转发 PelvicWiring（worldmodel/PelvicWiring.kt:25）。
     * 只读、不改状态、不重写 892 的任何一步；消费方经门面可读 919 帧/锚点契约。
     */
    fun pelvicFrame(): String = PelvicWiring.identityLine()

    /**
     * weightMassVolume 口（924）：重量·质量·体积三件独立档的只读回显口，
     * 只转发 SimStep.weightMassVolume()（state/simulate/SimStep.kt:weightMassVolume）。
     * 不进八阶段、不重写档位表、不做任何推导；消费方经门面可读三件各自的四档闭集。
     */
    fun weightMassVolume(): WeightMassView = SimStep.weightMassVolume()
    /**
     * rankDirection 口（1418）：SNN 排序方向裁定的只读回显口，
     * 只转发 SimStep.rankDirection()（state/simulate/SimStep.kt:rankDirection →
     * worldmodel/RankDirection.kt:directionLine）。
     * 不进八阶段、不重写档位表；消费方经门面可读「短=高、下标干扰已去除」。
     */
    fun rankDirection(): String = SimStep.rankDirection()

    /**
     * snnReservoir 口（1444）：共享 SNN 时序 reservoir 影子读数的只读回显口，
     * 只转发 SimStep.snnReservoir()（state/simulate/SimStep.kt:snnReservoir →
     * reservoir/ReservoirShadow.kt:snapshotLine）。
     * 不进八阶段、不改档；无 feeds/未装 ⇒ `[SNN时序] absent`。
     */
    fun snnReservoir(): String = SimStep.snnReservoir()

    /**
     * predictiveCoding 口（1441）：规则版预测编码最近上行行的只读回显口，
     * 只转发 SimStep.predictiveCoding（state/simulate/SimStep.kt:predictiveCoding →
     * predictive/PredictiveReporter.kt:snapshotLine）。
     * 世界模型先押一步（惯性延续上一拍已给档），兑现后只把高惊异那一行交给反思/回看链；
     * 本口只读、不进八阶段、不改任何档、不裁决。无上行 ⇒ `[预测编码] absent`。
     */
    fun predictiveCoding(): String = SimStep.predictiveCoding()

    /**
     * predictiveHistory 口（1467）：预测历史账最近一条的只读回显口，
     * 只转发 SimStep.predictiveHistory（state/simulate/SimStep.kt:predictiveHistory →
     * predictive/PredictiveHistory.kt:PredictiveHistoryReadPort.line）。
     * 一条含预测 id / 预测 / 实际 / 偏差 / 时间；无记录 ⇒ `[预测账] absent`。
     * 本口只读、不进八阶段、不改任何档、不裁决。
     */
    fun predictiveHistory(): String = SimStep.predictiveHistory()

    /**
     * ejaculation 口：只读转发 1419 射精链（state/simulate/SimStep.kt:ejaculationChain →
     * state/ejaculation/EjaculationChain.kt）。不改四口门面语义，只是世界模型多一条只读查询。
     */
    fun ejaculation(): EjaculationChainSpec = SimStep.ejaculationChain()

    /**
     * climaxVerdict 口（784）：高潮与射出判定三因子只读转发，
     * 转发 SimStep.climaxVerdict（state/simulate/SimStep.kt:climaxVerdict → ClimaxChecks.sceneLine）。
     * 只读查询，不改四口门面语义，不进八阶段；三因子缺一即拒绝出结论，
     * 输出只给 likely／possible／unlikely 三态＋依据链（≥2 条）＋固定标注「个体差异优先于规则」。
     */
    fun climaxVerdict(c: ClimaxCase): String = SimStep.climaxVerdict(c)

    /**
     * afterglow 口（957）：高潮·不应期与风险细则只读转发，
     * 转发 SimStep.afterglow（state/simulate/SimStep.kt:afterglow → AfterglowChecks.sceneLine）。
     * 只读判定，不进八阶段、不写 SimLevel；档位由 AfterglowSheet 保六档齐，
     * E2 禁一枪倒／E3 不做医学／E5 只给信号不给处置。未合依赖走 absent(pending:<号>)。
     */
    fun afterglow(c: AfterglowCase): String = SimStep.afterglow(c)

    /** afterglowPending 口（957）：未合依赖（784/911）的缺席口径，只读回显。 */
    fun afterglowPending(): String = SimStep.afterglowPending()

    /**
     * activityFrequency 口（911）：活动频率档与全身差异只读转发，
     * 转发 SimStep.activityFrequency（state/simulate/SimStep.kt:activityFrequency →
     * state/activity/ActivitySheet.kt:ACTIVITY_READ）。
     * 只读查询：五档、八类派生方向、775 十五子区映射（含 1429 阴囊正式 code）、阴囊弱相关；不进八阶段、不写次数、
     * 不推出 libido（907 分离）。门面只转发不自造视图。
     */
    fun activityFrequency(): ActivityView = SimStep.activityFrequency()

    /**
     * inversePremiseMet 口（916 · 1424 修复）：Transform3.inverse 的正交前提只读探针，
     * 只转发 SimStep.inversePremiseMet（state/simulate/SimStep.kt:inversePremiseMet）。
     * 合法右手正交 ⇒ true；非正交/反射/非有限旋转 ⇒ false。不进八阶段、不改任何状态。
     */
    fun inversePremiseMet(rotation: Rot3): Boolean = SimStep.inversePremiseMet(rotation)

    /**
     * spatialPose 口（1428）：真实帧位姿的空间姿态查询，转发
     * SimStep.spatialPoseVerdict（state/simulate/SimStep.kt → SpatialQueryWiring.poseVerdict）。
     * 只读查询、不落维、不改档：位姿缺失/图外帧/查询无结论 ⇒ contact=null 拒答。
     */
    fun spatialPose(probe: SpatialPoseProbe): SpatialPoseReading = SimStep.spatialPoseVerdict(probe)

    /**
     * spatialPoseSource 口（1452 · 1428 默认场景源的空间探针给源）：只转发
     * SimStep.spatialPoseSourceLine（state/simulate/SimStep.kt → SceneSpatialPoseSource.line）。
     * 只读回显一行：真源在场给出处/帧数，缺则 absent；不进八阶段、不写状态、不改 1428 判定。
     */
    fun spatialPoseSource(): String = SimStep.spatialPoseSourceLine()

    /**
     * userValues 口（1430 · 931 用户画像真源）：只转发 SimStep.userValuesLine
     * （state/simulate/SimStep.kt:userValuesLine → userprofile 包中性只读口 → 真源）。
     * 八轴画像只从用户实际表达（自述／回话）取，缺轴 ⇒ absent 行（不造默认档、不借 persona／280）。
     * 只读回显一行逐轴档位与观测时刻；不进八阶段、不写状态、不改四口门面语义。
     */
    fun userValues(rootPath: String?, nowMs: Long): String = SimStep.userValuesLine(rootPath, nowMs)

    /**
     * simulatedUser 口（950）：左右相拟真用户只读口径（三源证据/否决理由词表/三层 TTL/双相分工/
     * 冷启动/预测回看），只转发 SimStep.simulatedUserReading（state/simulate/SimStep.kt:simulatedUserReading →
     * userprofile/SimulatedUserReadPort.kt:line → state/profile/SimulatedUserReading.kt:line）。
     * 只读回显、不落账、不进八阶段；画像是提示，不是裁决，不替用户拍板。
     */
    fun simulatedUser(): String = SimStep.simulatedUserReading()

    /**
     * decisionLoad 口（932 决策负载度量）：三读数口径（decisionRounds / redundantInference /
     * suppressedPops；健康区间 20%–60%，<10% 或 >90% 接歪了；归因须同批请求接/不接对照；
     * 不设综合效率评分），只转发 SimStep.decisionLoadReading
     * （state/simulate/SimStep.kt:decisionLoadReading → userprofile/DecisionLoadReadPort.kt:line →
     * state/profile/DecisionLoadMetrics.kt:line）。只读回显、不落账、不进八阶段；不改任何判定。
     */
    fun decisionLoad(): String = SimStep.decisionLoadReading()

    /**
     * shadowProxyTier 口（969）：影子代理档的只读回显口，只转发
     * SimStep.shadowProxyTier（state/simulate/SimStep.kt:shadowProxyTier →
     * shadow/ProxyTierProducer.kt:fromZone → 731 ZoneState.shape.radius）。
     * 只读、不进八阶段、不写 SimLevel；消费方与 969 跑批经门面可读代理档 0–3（缺档 null）。
     */
    fun shadowProxyTier(zone: ZoneState): Int? = SimStep.shadowProxyTier(zone)

    // ── 1437 真实场景装配入口（只转发 SimStep，不自己拼输入、不改既有只读出口）──────

    /**
     * 1419 射精链生产构造口（1437）：转发 SimStep.ejaculationReadingFrom
     * （state/simulate/SimStep.kt:ejaculationReadingFrom → SceneAssembly.kt:EjaculationSource.readingFrom）。
     * 真实场景拍 → EjaculationReading；链路读数缺 ⇒ null（absent）。与既有 ejaculation() 只读规格口分开。
     */
    fun ejaculationReadingFrom(beat: SimBeat): EjaculationReading? = SimStep.ejaculationReadingFrom(beat)

    /** 911 装配入口（1437）：场景活动历史 → 活动频率档；转发 SimStep.activityFreqFrom，history 缺 ⇒ null。 */
    fun activityFrequencyFrom(history: SceneActivityHistory?): ActivityFreq? =
        SimStep.activityFreqFrom(history)

    /** 924 装配入口（1437）：角色卡／体格读数 → WeightMassInput；转发 SimStep.weightMassInputFrom。 */
    fun weightMassInputFrom(facts: BodySceneFacts?): WeightMassInput? = SimStep.weightMassInputFrom(facts)

    /** 784 装配入口（1437）：场景事实 → ClimaxCase；转发 SimStep.climaxCaseFrom。 */
    fun climaxCaseFrom(facts: ClimaxSceneFacts): ClimaxCase = SimStep.climaxCaseFrom(facts)

    /** 957 装配入口（1437）：场景全量显式十一档 → AfterglowCase；转发 SimStep.afterglowCaseFrom。 */
    fun afterglowCaseFrom(facts: AfterglowSceneFacts?): AfterglowCase? = SimStep.afterglowCaseFrom(facts)

    /** 1468 默认场景四字段真源只读行：转发 SimStep.defaultSceneInputsLine（门面可读＋SimStep 可达）。 */
    fun defaultSceneInputs(): String = SimStep.defaultSceneInputsLine()

    /**
     * drive 口（826）：性欲档与梦遗（个体差异）只读转发，
     * 转发 SimStep.driveView（state/simulate/SimStep.kt:driveView →
     * state/drive/DriveSheet.kt:DRIVE_READ）。
     * 只读：性欲档 0–4／波动／七驱动／compulsivity 0–3／梦遗频率 0–3＋七触发／四型非自愿排出；
     * 性欲档不是次数、性欲≠能力、不做医学；门面只转发不自造视图。
     */
    fun drive(): DriveView = SimStep.driveView()

    /**
     * driveLine 口（826）：把一条性欲/梦遗声明过判据并渲染，
     * 转发 SimStep.driveCase（state/simulate/SimStep.kt:driveCase →
     * state/drive/DriveChecks.kt:sceneLine）。
     * 只读纯函数、不落维、不改八阶段。
     */
    fun driveLine(c: DriveCase): String = SimStep.driveCase(c)

    /**
     * snnShadow 口（1440）：SNN 影子真跑读数只读回显口，只转发
     * SimStep.snnShadow()（state/simulate/SimStep.kt:snnShadow → brain/BrainShadow.kt:snapshotLine）。
     * 默认关；未跑 ⇒ `[SNN影子] absent`。不进八阶段、不改档。
     */
    fun snnShadow(): String = SimStep.snnShadow()

    /**
     * snnCarry 口（1470）：SNN 跨进程承载状态只读回显口，只转发 SimStep.snnCarry()
     * （state/simulate/SimStep.kt:snnCarry → brain/BrainShadow.kt:carryStateLine →
     * brain/ShadowCarry.kt:statusLine）。默认关/未触碰 ⇒ `[SNN跨进程] absent`。
     * 只读，不进八阶段、不落盘、不改档。
     */
    fun snnCarry(): String = SimStep.snnCarry()

    /**
     * reflectReplay 口（1445 · 776 真历史回放）：只转发 SimStep.reflectReplayLine
     * （state/simulate/SimStep.kt:reflectReplayLine → ReflectReplayReadPort.line →
     * loop/reflect/ReflectHistoryService.replayLine → 三路真源）。
     * 回放两端各读各的真源（决策快照 / 真源当时可见版本 / 实际生效规则版本），缺则 absent 不记无差量。
     * 只读回显一行、不进八阶段、不落账、不改判定。
     */
    fun reflectReplay(rootPath: String?, decisionId: String, nowMs: Long): String =
        SimStep.reflectReplayLine(rootPath, decisionId, nowMs)

    /**
     * reflectReplayGate 口（1465 · 1445 回放落盘门禁）：只转发 SimStep.reflectReplayGateLine
     * （state/simulate/SimStep.kt:reflectReplayGateLine → ReflectReplayReadPort.persistGateLine →
     * loop/reflect/ReflectHistoryService.persistGateLine → 回放账）。
     * 只读回显「已落盘 / 落盘失败 / absent」；append 当口的真结局由 ReplayOutcome.PersistFailed 给出。
     * 不进八阶段、不落账、不改判定。
     */
    fun reflectReplayGate(rootPath: String?, decisionId: String, nowMs: Long): String =
        SimStep.reflectReplayGateLine(rootPath, decisionId, nowMs)

    /**
     * playfulLanding 口（898）：玩闹落点与后果估计的只读转发口，只转发
     * SimStep.playfulLanding（state/simulate/SimStep.kt:playfulLanding →
     * state/impact/PlayfulLanding.kt:PlayfulLanding.evaluate；内部调 727 ImpactTable.impact）。
     * 输出落点集合＋后果档范围（非点值/非单值）；只读、不进八阶段、不落维；输入 null ⇒ null（absent）。
     * 家庭玩闹语境，不做医学判断。
     */
    fun playfulLanding(input: PlayfulInput?): PlayfulResult? = SimStep.playfulLanding(input)

    /**
     * approvalTxn 口（1446 · 776 审批写入可恢复事务）：只转发 SimStep.evoApprovalTxnLine
     * （state/simulate/SimStep.kt:evoApprovalTxnLine → EvoApprovalReadPort.line →
     * loop/evo/EvoApprovalTxn.statusLine）。只读盘点未完成审批事务/无批准生效/重复生效/改动不符；
     * 不触发恢复、不写盘、不进八阶段、不改任何状态。
     */
    fun approvalTxn(rootPath: String?): String = SimStep.evoApprovalTxnLine(rootPath)

    /**
     * conflictInjury 口（899）：成年人肢体冲突受伤谱的只读转发口，只转发
     * SimStep.conflictInjury（state/simulate/SimStep.kt:conflictInjury →
     * state/impact/ConflictInjury.kt:ConflictInjury.evaluate）。
     * 输出：部位×显伤/隐伤×后果（后续麻烦，复诊次数/住院）＋危险方向＋事后三态；只读、不进八阶段、不落维；
     * 输入 null ⇒ null（absent）。有意图冲突语境（可到 3 档，不写致命操作），不做医学诊断/分级。
     */
    fun conflictInjury(input: ConflictInput?): ConflictResult? = SimStep.conflictInjury(input)

    /**
     * conflictSurfaceMin 口（1447）：生效的「未消解冲突上浮条数」只读回显。
     * 只转发 SimStep.conflictSurfaceMin（state/simulate/SimStep.kt → worldmodel/LoopParamReadPort.kt
     * → LoopEscalation.conflictMinOf → EvoLedger 生效参数.jsonl）；闭集 1/2/3，
     * 没批过或账读不出 ⇒ 默认 1（行为不变）。不进八阶段、不写状态、不改四口门面语义。
     */
    fun conflictSurfaceMin(rootPath: String?): Int = SimStep.conflictSurfaceMin(rootPath)

    /**
     * loopQueue 口（1451 · 776 队列消费闭环）：只转发 SimStep.loopQueueLine
     * （state/simulate/SimStep.kt:loopQueueLine → LoopQueueReadPort.line → loop/LoopQueueStatus.line）。
     * 只读回显错题/缺口两队列生命周期计数（待处理/处理中/已解/驳回）；
     * 不消费、不写盘、不进八阶段、不改判定。
     */
    fun loopQueue(rootPath: String?): String = SimStep.loopQueueLine(rootPath)

    /**
     * evoProposalIdTaken 口（1463 · 776 提案 ID 唯一性）：只转发 SimStep.evoProposalIdTaken
     * （state/simulate/SimStep.kt:evoProposalIdTaken → EvoProposalReadPort.taken →
     * loop/evo/EvoGovernance.proposalIdTaken）。只读查该 ID 是否已入提案账（任何状态）；
     * 不写盘、不进八阶段、不改任何状态；路径空 ⇒ false，读盘失败/坏行 ⇒ true（1484 fail-closed，不可当未占用）。
     */
    fun evoProposalIdTaken(rootPath: String?, proposalId: String): Boolean =
        SimStep.evoProposalIdTaken(rootPath, proposalId)

    /**
     * evoPendingApprovals 口（1469 · 776 自进化人工审批入口）：只转发 SimStep.evoPendingApprovalsLine
     * （state/simulate/SimStep.kt:evoPendingApprovalsLine → EvoApprovalReadPort.pendingLine →
     * loop/evo/EvoApprovalUi.pendingLine）。只读回显待批提案的三行人批卡；不写盘、不批准、不驳回、
     * 不进八阶段、不改任何状态；路径空或读盘失败 ⇒ absent 行。
     */
    fun evoPendingApprovals(rootPath: String?): String = SimStep.evoPendingApprovalsLine(rootPath)

    /**
     * faceLine 口（1519 · 816）：只转发 SimStep.faceLine → FaceAssembly.line → FaceSheet.line。
     * 单角色面部一行，缺席逐字 absent(未声明)；只读、不进八阶段、不改任何判定。
     */
    fun faceLine(claims: List<FaceClaim>?): String = SimStep.faceLine(claims)

    /**
     * faceSceneLine 口（1519 · 816）：只转发 SimStep.faceSceneLine → FaceAssembly.sceneLine → FaceChecks.sceneLine。
     * 同场多角色一致性（含 scene() 差异下限），空表走 absent；只读、不进八阶段、不改任何判定。
     */
    fun faceSceneLine(claims: List<FaceClaim>?): String = SimStep.faceSceneLine(claims)

    /**
     * fabricVisibility 口（1519 · 687）：只转发 SimStep.fabricVisibility → FabricVisibilitySource
     * → FabricVisibilityWire.grade；分档与 ○ 设定来源标签原样保留；缺输入 ⇒ null（absent）。
     */
    fun fabricVisibility(input: FabricSceneInput?): FabricVisibilityVerdict? = SimStep.fabricVisibility(input)

    /**
     * injuryOutcome / injuryLine 口（1519 · 748）：只转发 SimStep → InjurySource → InjurySheet。
     * 775 子区与 727 冲击档经 [com.example.zhengdao.baopu.state.injury.InjuryLink] 有损落到 13 区；
     * 缺输入 ⇒ null / 明确 absent，不补默认轻档；渲染行自动带「非医疗判断」。
     */
    fun injuryOutcome(input: InjuryInput?): InjuryOutcome? = SimStep.injuryOutcome(input)

    fun injuryLine(input: InjuryInput?): String = SimStep.injuryLine(input)

    /**
     * groinVerdict / groinLine 口（1519 · 875）：只转发 SimStep → GroinSource → GroinChecks。
     * 775 十五码全表校验见 [GroinSource.subzoneCodes]；1514 两轴引用账分列输出，不混轴；
     * 缺输入 ⇒ null / ""，不补默认档。
     */
    fun groinVerdict(scene: GroinSceneInput?): GroinVerdict? = SimStep.groinVerdict(scene)

    fun groinLine(scene: GroinSceneInput?): String = SimStep.groinLine(scene)
}

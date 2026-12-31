// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零二批 · WorldModel 真实场景输入（ChatGPT 12-18 审计第三条）。
//
// 由来：1367 已把 simulate 接上生产运行期入口，但 WorldSimRuntime 的 scene 源是
// defaultScene()——`SceneState.start()` ＋ `PoseTick(joint=3,com=3)`、`maxSteps=1`，
// 那是**写死的默认场景**，不是真实场景输入。本件把运行期推演的输入换成真源：
//   ① 人物卡 ＋ 环境档：1369 的 PhysioCardSource（作品作用域 + 卡同目录《生理读数.json》
//      六维精确匹配，带 source/asOf）——生产由 CalibrationAssembly.kt:178 接到
//      CalibrationPhysiology.sceneProvider，本件只读那根已接好的缝，不重复取数逻辑。
//   ② 当前场景状态：起点用真实快照 SceneState.fromSnapshot 优先；没有快照就如实空起点
//      （首场没有"上一场"，不编默认档）。
//   ③ 动作/姿态：真源当期没有逐拍事件/姿态读数 ⇒ 那一口留空，由引擎照旧标 ABSENT，
//      **不拿 joint=3/com=3 顶上**。缺项不冒充是本仓一贯口径（825 §二）。
//
// 三步翻译，一步一出口：
//   PhysioScene（真源，带出处）→ PhysioInputs → SimBeat(surface.physiology) → SimEngine 步⑥。
// 658 的 physiologyOf 会把六维档真解成四整体状态落维（SimSurface.kt:294），
// 所以这条链真调部件、真落档、真进 trace，不是手搓的假档。
//
// 缺输入三态一律 null：无真源 / 无出处 / 解析抛错——由 WorldSimRuntime.lines() 出 absent，
// 绝不返回合成基线（PhysioInputs.BASELINE 只出现在测试夹具，生产侧一步都不碰）。
//
// 第一千四百六十八批 · 真实输入扩展：由 [DefaultSceneInputs.beatOf] 把四字段的既有真源汇成一拍——
// stimulusReading（1369/1440）、sexualDrive（1436）、penile（810/731）、surface.prostate（735）；
// 缺项仍一律 null，不造默认档/不造位姿；1437 已接的 1419 真实链由此能被默认场景喂全。
//
// 全 internal（硬规七：公开面零变化）。
package com.example.zhengdao.baopu.worldmodel

import com.example.zhengdao.baopu.calibration.CalibrationPhysiology
import com.example.zhengdao.baopu.calibration.SceneInputFreshness
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimClock
import com.example.zhengdao.baopu.state.simulate.SimDim

/**
 * 把真实场景事实翻译成一次推演的输入（1367 门面的三参形状）。
 *
 * 只读生产已接好的真源缝，不读墙钟、不造默认档；取不到就 null（缺席），
 * 调用方 [WorldSimRuntime] 如实出 absent。
 */
internal object WorldSimSceneSource {

    /** 真源：卡 + 《生理读数.json》六维档（1369），由 CalibrationAssembly 接好；null ⇒ 无真源。 */
    internal fun truePhysio() = runCatching { CalibrationPhysiology.sceneProvider?.invoke() }
        .getOrNull()
        ?.takeIf { it.source.isNotBlank() && SceneInputFreshness.fresh(it.asOf) }

    /**
     * 本轮真实场景输入：一拍，来自角色卡的六维生理档 ＋ 1468 四字段真源；起点空场（无快照）。
     * 缺真源 ⇒ null（读源抛错、缺出处、无角色/作品同样在此收敛为 null）。
     */
    fun scene(): WorldSimRuntime.SceneInput? {
        val physio = truePhysio() ?: return null
        val snapshot = ThermoP2SceneWiring.snapshotOf(physio)
        val beat = DefaultSceneInputs.beatOf(physio).copy(
            pose = SceneSpatialPoseSource.poseForScene(),
            thermoP2 = ThermoP2SceneWiring.realInputsOf(
                snapshot = snapshot,
                physio = physio,
                hits = emptyList(),
                reading = DefaultSceneInputs.readingProvider?.invoke()?.takeIf { it.usable },
                priorTurgor = null,
            ),
        )
        return WorldSimRuntime.SceneInput(
            initial = SceneState.fromSnapshot(snapshot),
            beats = listOf(beat),
            maxSteps = SimClock.MAX_STEPS,
        )
    }

    /**
     * 带快照的入口：调用方给真实 [SceneState]（如 [SceneState.fromSnapshot] 构造的状态），
     * 本件只把它作起点、仍用真源那一拍；快照不合法/真源缺 ⇒ null。
     * 留这个口是为了"当前场景状态"能进推演，而不是把首场起点写死在 runtime 里。
     */
    fun sceneFrom(initial: SceneState): WorldSimRuntime.SceneInput? {
        val physio = truePhysio() ?: return null
        val snapshot = initial.snapshot ?: ThermoP2SceneWiring.snapshotOf(physio)
        val beat = DefaultSceneInputs.beatOf(physio).copy(
            pose = SceneSpatialPoseSource.poseForScene(),
            thermoP2 = ThermoP2SceneWiring.realInputsOf(
                snapshot = snapshot,
                physio = physio,
                hits = emptyList(),
                reading = DefaultSceneInputs.readingProvider?.invoke()?.takeIf { it.usable },
                priorTurgor = initial.level(SimDim.PENILE_TURGOR),
            ),
        )
        return WorldSimRuntime.SceneInput(
            initial = initial,
            beats = listOf(beat),
            maxSteps = SimClock.MAX_STEPS,
        )
    }

    /**
     * 1480 · 连续场景入口（生产唯一入口，由 TriggerWiring 每轮收工调用）：
     * 有上一拍终态 [previous] ⇒ 走 [sceneFrom] 接续（拍号/档表/快照原样带过去），
     * 首拍或 Reset 后 previous 为 null ⇒ 回落到 [scene]（空起点）。
     * 多拍接续不发明新状态，只是一轮把上一轮终态作为下一轮起点。
     */
    fun sceneNext(previous: SceneState?): WorldSimRuntime.SceneInput? =
        if (previous == null) scene() else sceneFrom(previous)
}

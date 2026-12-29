// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：世界状态（档位级）。
//
// 状态只装两样东西：
//   ① **档表**（[SceneState.levels]）——按 [SimDim] 声明序排列，只含"被写过的"维；
//      没被写过就是没被写过（渲染印「未给」），不许拿 0 顶上（825 §二 的缺项口径）。
//   ② **各部件最近一次的产出**（env/thermo/fluid/pose）——原样带着走，下一拍喂给下游；
//      **本包不重算它们内部**，也不把它们拆成自己的判断。
//
// 为什么要留 ①：引擎的"推进"就落在档表上——同一维后写者赢、两道来路不同档就报冲突。
// 为什么要留 ②：730 要上一拍的汗档、780 要上一拍的液体体、835 要累计的日志——没有这些，
// 下一拍就只能猜；而"猜"正是本批要消灭的东西。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.carryover.CarryoverLedger
import com.example.zhengdao.baopu.state.cavity.ContactBucket
import com.example.zhengdao.baopu.state.causal.CausalLog
import com.example.zhengdao.baopu.state.fluid.FluidBody
import com.example.zhengdao.baopu.state.geometry.PoseGateState
import com.example.zhengdao.baopu.state.snapshot.Snapshot
import com.example.zhengdao.baopu.state.thermo.EvolverState
import com.example.zhengdao.baopu.state.thermo.ThermoReading
import com.example.zhengdao.baopu.worldmodel.SpatialPoseReading

/** 657 的档位投影：只留四档，一个连续量都不带。 */
internal data class EnvReading(
    val sweat: Int,
    val feel: Int,
    val evap: Int,
    val light: Int,
) {
    fun line(): String = "产汗" + sweat + "/体感" + feel + "/蒸发" + evap + "/日照" + light
}

/** 姿态与受力的档位读数：725 的档（可缺）、686 的接触档、901 的出口三态。 */
internal data class PoseReading(
    val joint: Int?,
    val com: Int?,
    val contact: ContactBucket?,
    val gate: PoseGateState?,
    val violations: Int,
    /** 1428：本拍空间探针的真实判定输出；null＝本拍没给探针（不是已算）。 */
    val spatial: SpatialPoseReading? = null,
) {
    fun line(): String = buildString {
        append("关节").append(joint?.toString() ?: "未给")
        append("/重心").append(com?.toString() ?: "未给")
        append("/接触").append(contact?.name ?: "未给")
        append("/出口").append(gate?.label ?: "未给")
        append("/违规").append(violations)
        if (spatial != null) append("/空间").append(spatial.line())
    }
}

/**
 * 世界状态：一拍结束时的样子。
 *
 * [beat] 是场景刻度（第几拍），只由引擎递增；[levels] 是档表；其余四个是可空的部件产出，
 * 缺就是缺（第一拍没有 780 的上一版体，就是没有）。
 */
internal data class SceneState(
    val beat: Int,
    val levels: List<SimLevel>,
    val env: EnvReading? = null,
    val thermo: ThermoReading? = null,
    val fluid: FluidBody? = null,
    val pose: PoseReading? = null,
    val log: CausalLog = CausalLog(emptyList()),
    val carry: CarryoverLedger? = null,
    /** 834 统一状态快照：作为 sceneState 的只读输入原样带着走（只读，不重算任何档）。 */
    val snapshot: Snapshot? = null,
    /** 1518 P2：730 演化内核跨拍状态（内部定点，只随状态走，不落盘、不渲染）。 */
    val thermoP2State: EvolverState? = null,
) {

    /** 取一维的档；没被写过返回 null（不是 0）。 */
    fun level(dim: SimDim): Int? = levels.firstOrNull { it.dim == dim }?.level

    /** 只有被写过的维，按 [SimDim] 声明序收表——渲染与断言都不依赖插入顺序。 */
    fun ordered(): List<SimLevel> = orderLevels(levels)

    companion object {
        /** 首场起点：零拍、空档表。液体体／余量清单由调用方在起点就给（首场没有"上一场"）。 */
        fun start(fluid: FluidBody? = null, carry: CarryoverLedger? = null): SceneState =
            SceneState(beat = 0, levels = emptyList(), fluid = fluid, carry = carry)

        /**
         * 834 快照作为 sceneState 输入（R4 选定路线：sceneState 输入，不选 738 读数）。
         * 只读：拍号取快照的 tick，快照原样挂在状态上；不派生任何档、不补任何默认值。
         */
        fun fromSnapshot(
            snapshot: Snapshot,
            fluid: FluidBody? = null,
            carry: CarryoverLedger? = null,
        ): SceneState {
            require(snapshot.tick in 0..Int.MAX_VALUE) { "快照 tick 超出引擎拍号范围：" + snapshot.tick }
            return SceneState(
                beat = snapshot.tick.toInt(),
                levels = emptyList(),
                fluid = fluid,
                carry = carry,
                snapshot = snapshot,
            )
        }
    }
}

/** 按维度声明序收表，同维只留一条（后写者赢由 [SimLedger] 决定，这里只负责次序）。 */
internal fun orderLevels(levels: List<SimLevel>): List<SimLevel> {
    val byDim = LinkedHashMap<SimDim, SimLevel>()
    levels.forEach { byDim[it.dim] = it }
    return SimDim.entries.mapNotNull { byDim[it] }
}

/** 把新写的一批档并在旧档表上：同维后写者赢，其余原样带过去。 */
internal fun mergeLevels(old: List<SimLevel>, fresh: List<SimLevel>): List<SimLevel> =
    orderLevels(old + fresh)

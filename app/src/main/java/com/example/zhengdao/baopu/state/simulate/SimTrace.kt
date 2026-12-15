// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：trace（每拍一条，可回放、可对账）。
//
// 一条 trace 回答三个问题，一句不多、一句不少：
//   ① **哪些部件被调了**（[StageTrace.part] ＋ [StageTrace.status]）；
//   ② **读的是什么档**（[StageTrace.read]——部件自己的读数，原样引用，不由本包重述）；
//   ③ **写了什么档**（[BeatTrace.wrote]——这一拍真正落进档表的那几条）。
//
// 回放靠的就是 ③：`SimReplay.fold` 只吃 [BeatTrace.wrote]，从起点一路折到终态。
// 所以 trace 里**不存终态快照**——存了就能"抄答案"，回放就证明不了什么。
// 部件产出（[SimSlots]）另存一格：那是"下一拍要喂给下游的东西"，不是终态。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.carryover.CarryoverLedger
import com.example.zhengdao.baopu.state.causal.CausalLog
import com.example.zhengdao.baopu.state.fluid.FluidBody
import com.example.zhengdao.baopu.state.thermo.ThermoReading

/** 一个部件在这一拍的下场。四态都是**事实**，不是评价。 */
internal enum class StageStatus(val label: String) {
    /** 调过了，部件给了值。 */
    RAN("调过"),

    /** 这一拍压根没给这一路的输入：没调，不是调了没事。 */
    SKIPPED("本拍无输入"),

    /** 给了输入但前置缺（例：780 没有上一拍的液体体）：不拿默认顶。 */
    ABSENT("前置缺"),

    /** 调了，部件自己判红。红不出值，引擎不替它圆场。 */
    BLOCKED("部件判红"),
}

/** 一个部件在这一拍做了什么。[read] 是部件自己的读数文本，原样引用。 */
internal data class StageTrace(
    val part: String,
    val status: StageStatus,
    val read: String,
    val wrote: List<SimLevel> = emptyList(),
    val note: String = "",
) {
    fun line(): String = buildString {
        append(part).append('｜').append(status.label)
        append('｜').append(if (read.isBlank()) "读 无" else "读 " + read)
        append('｜').append(if (wrote.isEmpty()) "写 无" else "写 " + wrote.joinToString(",") { it.line() })
        if (note.isNotBlank()) append('｜').append(note)
    }
}

/** 同一拍、同一维、两道来路给了不同档。**报出来，不取一**。 */
internal data class SimConflict(
    val beat: Int,
    val dim: SimDim,
    val first: String,
    val firstLevel: Int,
    val second: String,
    val secondLevel: Int,
) {
    fun line(): String = "拍" + beat + "｜冲突｜" + dim.label + "：先由 " + first + " 写 " + firstLevel +
        "，又由 " + second + " 写 " + secondLevel
}

/** 部件这一拍给下一拍留下的东西（原样带着走，不重算）。 */
internal data class SimSlots(
    val env: EnvReading? = null,
    val thermo: ThermoReading? = null,
    val fluid: FluidBody? = null,
    val pose: PoseReading? = null,
    val log: CausalLog = CausalLog(emptyList()),
    val carry: CarryoverLedger? = null,
)

/**
 * 一拍的全账：阶段记录 ＋ 这一拍真正落下的档 ＋ 冲突 ＋ 一致笔数 ＋ 缺项 ＋ 留下的槽。
 *
 * [pending] 是这一拍**没算到的那一层**（726/749 未合，裁定见 [SimPending]）：推演照跑，
 * 但账上必须写着少算了谁——不然"跑完了"会被读成"算全了"。
 */
internal data class BeatTrace(
    val beat: Int,
    val stages: List<StageTrace>,
    val wrote: List<SimLevel>,
    val conflicts: List<SimConflict>,
    val agreements: Int,
    val slots: SimSlots,
    val pending: List<SimPending> = SimPending.ALL,
) {
    /** 这一拍调了几个部件（SKIPPED 不算调用；缺项也不算调用）。 */
    fun calledCount(): Int = stages.count { it.status == StageStatus.RAN || it.status == StageStatus.BLOCKED }
}

/**
 * 一次推演的全账。
 *
 * [beats] 是**入参原文**——回放要拿它再跑一遍；[steps] 是逐拍记录；[conflicts] 是全部冲突；
 * [code] 是这次推演的终局码（`SIM-OK` 或某个拒绝码），[detail] 是一句为什么。
 */
internal data class SimTrace(
    val beats: List<SimBeat>,
    val steps: List<BeatTrace>,
    val conflicts: List<SimConflict>,
    val code: String,
    val detail: String,
) {
    val ok: Boolean get() = code == SimCodes.OK

    /** 全部被调过的部件次数：报告里用它证明"七段真的走了"。 */
    fun calledTotal(): Int = steps.sumOf { it.calledCount() }

    /** 终态之前的最后一拍（拒绝时也用得上：已经走完的那几拍是事实）。 */
    fun lastBeat(): Int = steps.lastOrNull()?.beat ?: 0

    /** 这次推演每一拍都缺的那几层（726/749 未合；合入一件就少一条）。 */
    fun pendingTotal(): Int = steps.firstOrNull()?.pending?.size ?: 0
}
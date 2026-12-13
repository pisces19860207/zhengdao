// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百零二批 · 形轨.可达性前置：类型层（本文件零浮点声明）。
// 只回答「这个接触在物理上够不够得着」，不回答「碰了会不会穿模」——后者归 901 的姿态出口闸。
// 结论三态：可能／不可能（必带原因）／未证明（790 incomplete 或点对目标无区可判，不冒充可达）。
package com.example.zhengdao.baopu.state.reachguard

import com.example.zhengdao.baopu.state.bearing.Bearing6
import com.example.zhengdao.baopu.state.bearing.DistanceTier
import com.example.zhengdao.baopu.state.geometry.GeometryNotes

/**
 * 接触两端的可命名点位。不复用 768 的 ContactPart：那一层把口部标成 judged=false，
 * 嘴-手肘这类拓扑禁触在那一层根本进不了判定（1309 复核实测），故本层自带点位名。
 * [side] 只用于同侧／对侧判断，不参与几何计算。
 */
internal enum class ReachPoint(val label: String, val side: String?) {
    MOUTH("口", null),
    ELBOW_L("左肘", "l"),
    ELBOW_R("右肘", "r"),
    HAND_L("左手", "l"),
    HAND_R("右手", "r"),
    SCAPULA_CENTER_L("左肩胛正中", "l"),
    SCAPULA_CENTER_R("右肩胛正中", "r"),
}

/** 目标：点（拓扑表用）或区（走 790 的区级方位可达）。 */
internal sealed interface ReachTarget {
    data class Point(val point: ReachPoint) : ReachTarget
    data class Zone(val zoneId: String) : ReachTarget
}

/**
 * 一次「谁碰谁」的询问。区目标必须给全 [bearing] 与 [distance]，
 * 否则 790 出 incomplete，本层如实记未证明，不补默认轴。
 */
internal data class TouchIntent(
    val from: ReachPoint,
    val to: ReachTarget,
    val bearing: Bearing6? = null,
    val distance: DistanceTier? = null,
) {
    val ref: String
        get() = when (to) {
            is ReachTarget.Point -> "${from.name}→${to.point.name}"
            is ReachTarget.Zone -> "${from.name}→zone:${to.zoneId}@${bearing?.name ?: "未给"}/${distance?.name ?: "未给"}"
        }
}

/** 前置结论三态。IMPOSSIBLE＝够不着，直接判不可能；UNPROVEN＝没证明可达，也不冒充可达。 */
internal enum class ReachVerdict {
    POSSIBLE,
    IMPOSSIBLE,
    UNPROVEN,
}

/** 不可能的四类根由＋一类缺席。名字进结论，不给浮点。 */
internal enum class BlockKind {
    TOPOLOGY,
    CHAIN_SPAN,
    JOINT_LIMIT,
    PATH_BLOCKED,
    INSUFFICIENT,
}

/**
 * 一条不可能的读数：[segment] 回答「哪段链不够长」，[joint] 回答「哪个关节到不了」；
 * 拓扑禁触没有链可走，[segment] 记结构名、[joint] 记缺席的链名。
 */
internal data class Impossibility(
    val kind: BlockKind,
    val segment: String,
    val joint: String?,
    val detail: String,
) {
    init {
        require(segment.isNotBlank()) { "不可能必须指明卡在哪段链" }
        require(detail.isNotBlank()) { "不可能必须给理由" }
    }
}

/** 前置结论。IMPOSSIBLE 与 impossibility 同真同假，构造时钉死。 */
internal data class ReachGuardResult(
    val verdict: ReachVerdict,
    val impossibility: Impossibility?,
    val evidence: String,
    val assumption: String = REACH_GUARD_ASSUMPTION,
    val note: String = GeometryNotes.NOT_MEASUREMENT,
) {
    init {
        require(verdict == ReachVerdict.POSSIBLE || impossibility != null) {
            "不可能与未证明都必须给读数；只有可能才不许带"
        }
        require(verdict != ReachVerdict.POSSIBLE || impossibility == null) {
            "可能不许带不可能读数"
        }
        require(evidence.isNotBlank()) { "前置结论必须给证据" }
    }

    fun line(): String = when (verdict) {
        ReachVerdict.POSSIBLE -> "[可能] ${evidence}（$assumption $note）"
        ReachVerdict.IMPOSSIBLE -> "[不可能] ${impossibility!!.detail}｜${evidence}（$assumption $note）"
        ReachVerdict.UNPROVEN -> "[未证明] ${evidence}（$assumption $note）"
    }
}

/** 闸的出口：Passed 才允许调接触判定，Stopped 连调的机会都不给。 */
internal sealed interface ReachGate<out T> {
    data class Passed<out T>(val value: T) : ReachGate<T>
    data class Stopped(val result: ReachGuardResult) : ReachGate<Nothing>
}

internal const val REACH_GUARD_ASSUMPTION: String =
    "可达性前置＝工程判定：拓扑禁触由结构表定死（无链可走，不进 790）；其余目标先跑 790 区级方位可达，" +
        "UNREACHABLE 直接判不可能并说清卡在哪段链／哪个关节，790 incomplete 记未证明不冒充可达；" +
        "只判够不够得着，不判穿模（901 姿态出口闸）、不判进入（779）、不判容纳（741/795）、不判穿透后果（686）；" +
        "不含时间积分、无连续求解"

// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百零二批 · 形轨.可达性前置：不可能的读数（回答「哪段链不够长／哪个关节到不了」）。
// 只读 790 已出的结论对象，不重跑、不重算、不另造几何；零浮点进结论。
package com.example.zhengdao.baopu.state.reachguard

import com.example.zhengdao.baopu.state.bearing.BearingReach
import com.example.zhengdao.baopu.state.bearing.BearingVerdict
import com.example.zhengdao.baopu.state.bearing.JointTiers
import com.example.zhengdao.baopu.state.geometry.ViolationKind

internal object ReachImpossibility {

    const val ARM_SEGMENT: String = "肩→肘→腕→手"
    const val SOURCE: String =
        "工程假设○：臂链＝肩（两自由度）＋肘＋腕＋手四段工程抽象；链不够长取 790 的 REACH_SPAN 闭式结论，" +
            "关节到不了取 790 关节档位顶限那一路；路径被卡住照抄 790 的 blockedBy，不在这里另判几何；非事实底盘"

    private val JOINT_LABELS = linkedMapOf(
        "shoulder" to "肩",
        "elbow" to "肘",
        "wrist" to "腕",
        "hip" to "髋",
        "knee" to "膝",
    )

    /** 拓扑禁触：结构上没有链，段名记结构、关节记缺席的链。 */
    fun fromTopology(row: ForbiddenTouch): Impossibility = Impossibility(
        kind = BlockKind.TOPOLOGY,
        segment = "${row.from.label}—${row.to.label}（结构禁触）",
        joint = "无臂链可到",
        detail = "拓扑禁触 ${row.code}：${row.reason}",
    )

    /**
     * 790 判 UNREACHABLE 时转成人话。分类只看 blockedBy，优先序与 790 的固定序一致：
     * 链长三角界 → 关节越限 → 路径被自身／环境卡住。bestGapMm 是 790 的整数读数，照抄不重算。
     */
    fun fromBearing(verdict: BearingVerdict): Impossibility {
        val kinds = verdict.path.blockedBy
        return when {
            BearingReach.REACH_SPAN in kinds -> Impossibility(
                kind = BlockKind.CHAIN_SPAN,
                segment = ARM_SEGMENT,
                joint = null,
                detail = "哪段链不够长：$ARM_SEGMENT 链长三角界，末端到目标超出可达带（790 记 ${verdict.bestGapMm}）",
            )
            ViolationKind.LIMIT_EXCEEDED.name in kinds -> {
                val joint = topJoint(verdict.jointTiers)
                Impossibility(
                    kind = BlockKind.JOINT_LIMIT,
                    segment = ARM_SEGMENT,
                    joint = joint.first,
                    detail = "哪个关节到不了：${joint.second}关节已到顶档仍够不着（790 记 ${verdict.bestGapMm}）",
                )
            }
            else -> Impossibility(
                kind = BlockKind.PATH_BLOCKED,
                segment = ARM_SEGMENT,
                joint = null,
                detail = "臂链在 $ARM_SEGMENT 被卡住：${verdict.path.detail}（790 记 ${kinds.joinToString()}）",
            )
        }
    }

    /** 没证明可达：缺什么列什么，不补默认轴、不冒充可达。 */
    fun fromIncomplete(missing: List<String>): Impossibility = Impossibility(
        kind = BlockKind.INSUFFICIENT,
        segment = "轴未齐，未进臂链",
        joint = null,
        detail = "未证明可达：790 缺轴 ${missing.joinToString("、")}，不补默认也不冒充可达",
    )

    /** 顶档关节：按固定序取档位最高的一个，平手先出现的赢（逐字节确定）。 */
    private fun topJoint(tiers: JointTiers): Pair<String, String> {
        val map = tiers.asMap()
        val keys = JOINT_LABELS.keys.toList()
        val best = keys.maxBy { map[it] ?: 0 }
        return best to (JOINT_LABELS[best] ?: best)
    }
}

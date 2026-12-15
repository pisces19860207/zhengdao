// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百批 · 判据：纯函数，只回答"这张骨架自洽吗"。
// 不下生理结论、不进闸、不落库、不装配（源码门禁钉）。
//
// 六条判据：
// ① 三层齐：点（865）＋段＋关节，段≥6／关节≥3／点≥10；
// ② 限位只引用 655：每关节 limitOwner=="655" 且关节名在 655 名册；
// ③ 禁数值：出口过文字闸，只出档名不出量纲；
// ④ 距离档可判：手肘侧面＝分、插进躯干＝贴，两档必须不同（负例进单测）；
// ⑤ 确定性：同输入同输出，line() 跑两遍逐字相同；
// ⑥ 与 865 不重复：点集合就是 FrameCatalog.POINTS 那份，不自造点表。
// ⑦ detekt≤189／lint 0/0／水位≤315／单测 0 失败（工具真读数，不在此函数内）。
package com.example.zhengdao.baopu.state.frame

import com.example.zhengdao.baopu.state.geometry.JointNames
import com.example.zhengdao.baopu.state.view.Octant

/** 一条结论。理由带出处，出门前过文字闸。 */
internal data class SkeletonFinding(
    val verdict: SkeletonVerdict,
    val code: String,
    val why: String,
    val source: String = SKELETON_SOURCE,
    val asOf: String = SKELETON_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码：无来源" }
        require(why.isNotBlank()) { "结论缺理由：无来源" }
        SkeletonGuard.rejectAll(why)
    }

    fun line(): String =
        "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
}

/**
 * 手肘两姿势的邻接读数——判据④的可判定夹具。
 *
 * [side] 是"手肘垂在躯干侧面"的朝向；[inside] 是"手肘插进躯干"的朝向。
 * 两者必须落在不同档，否则说明距离档算不出来（恒真＝没判定力）。
 */
internal data class ElbowProbe(
    val side: ProximityTier,
    val inside: ProximityTier,
) {
    val distinguishable: Boolean get() = side != inside
}

/** 判据集合。全部纯函数：同一张骨架跑两遍，结论逐字一致。 */
internal object SkeletonChecks {

    /** ① 三层齐：点、段、关节各有下界，结构保证，这里出账。 */
    fun threeLayers(s: Skeleton): SkeletonFinding {
        val ok = s.points.size >= FrameCatalog.MIN_POINTS &&
            s.segments.size >= SkeletonLimits.MIN_SEGMENTS &&
            s.joints.size >= SkeletonLimits.MIN_JOINTS
        return if (ok) {
            SkeletonFinding(
                SkeletonVerdict.PASS, "SKEL-LAYERS",
                "三层齐：点 " + s.points.size + "（865）·段 " + s.segments.size +
                    "·关节 " + s.joints.size + "，档齐禁数值",
            )
        } else {
            SkeletonFinding(
                SkeletonVerdict.DENY, "SKEL-LAYERS-MISSING",
                "三层缺一：点须≥" + FrameCatalog.MIN_POINTS + "·段须≥" +
                    SkeletonLimits.MIN_SEGMENTS + "·关节须≥" + SkeletonLimits.MIN_JOINTS,
            )
        }
    }

    /** ② 限位只引用 655：出处与关节名双重核，本包零 min/max。 */
    fun limitOnlyFrom655(s: Skeleton): SkeletonFinding {
        val badOwner = s.joints.filter { it.limitOwner != LIMIT_OWNER }
        val badName = s.joints.filter { it.name !in JointNames.ALL }
        return when {
            badOwner.isNotEmpty() || badName.isNotEmpty() -> SkeletonFinding(
                SkeletonVerdict.DENY, "LIMIT-NOT-655",
                "有限位出处不在 655 或关节名不在 655 名册：本包不许自造限位表",
            )
            else -> SkeletonFinding(
                SkeletonVerdict.PASS, "LIMIT-655",
                s.joints.size.toString() + " 处关节限位全归 655 的 JointChain，本包零 min/max",
            )
        }
    }

    /** ③ 禁数值：出口全闸，命中量纲或评价词即抛，不返回普通结论。 */
    fun noNumbers(s: Skeleton): SkeletonFinding {
        SkeletonGuard.rejectAll(s.line())
        return SkeletonFinding(
            SkeletonVerdict.PASS, "SKEL-NO-NUMBERS",
            "只出档名与关节名，不写长度量纲、方位量纲或评价词",
        )
    }

    /**
     * 用给定骨架算手肘两姿势——供判据④与测试共用，纯函数。
     *
     * 取一条上肢段（jointAt=ELBOW_x）与一条躯干段（jointAt=CHEST）；
     * 侧面朝向取相隔两向的八向，插入朝向取与躯干同向。
     */
    fun elbowProbe(s: Skeleton): ElbowProbe {
        val arm = s.segments.first { it.jointAt.startsWith("elbow") }
        val torso = s.segments.first { it.jointAt == JointNames.CHEST }
        val sideTier = s.proximity(arm, torso, Octant.RIGHT, Octant.FRONT)
        val insideTier = s.proximity(arm, torso, Octant.FRONT, Octant.FRONT)
        return ElbowProbe(sideTier, insideTier)
    }

    /** ④ 距离档可判：侧面与插入必须落在不同档，否则恒真＝没判定力。 */
    fun proximityDecidable(s: Skeleton): SkeletonFinding {
        val probe = elbowProbe(s)
        return if (probe.distinguishable) {
            SkeletonFinding(
                SkeletonVerdict.PASS, "PROXIMITY-DECIDABLE",
                "手肘侧面＝" + probe.side.label + "档、插进躯干＝" + probe.inside.label +
                    "档，两档不同——由朝向格数判，可判定",
            )
        } else {
            SkeletonFinding(
                SkeletonVerdict.DENY, "PROXIMITY-CONSTANT",
                "手肘侧面与插进躯干落在同一档（" + probe.side.label +
                    "）——距离档没有判定力",
            )
        }
    }

    /** ⑤ 确定性：同输入同输出，逐字比对两次出口。 */
    fun deterministic(s: Skeleton): SkeletonFinding = if (s.line() == Skeleton(s.points, s.segments, s.joints).line()) {
        SkeletonFinding(SkeletonVerdict.PASS, "SKEL-DETERMINISTIC", "同一骨架两遍出口逐字相同")
    } else {
        SkeletonFinding(SkeletonVerdict.DENY, "SKEL-NONDETERMINISTIC", "同一骨架两遍出口不同——不可回放")
    }

    /** ⑥ 与 865 不重复：点集合就是 865 那份（内容与序号都一致）。 */
    fun notDuplicate865(s: Skeleton): SkeletonFinding = if (s.points == FrameCatalog.POINTS) {
        SkeletonFinding(
            SkeletonVerdict.PASS, "POINT-SINGLE-SOURCE",
            "点集合直接引用 865 的 " + FrameCatalog.POINTS.size + " 点，本单只增段与关节",
        )
    } else {
        SkeletonFinding(
            SkeletonVerdict.DENY, "POINT-DUPLICATED",
            "点集合不是 865 那份——同一样东西出现两份真相",
        )
    }

    /** 判据①–⑥ 全跑，顺序固定，逐字可回放；工具门是外部第七条。 */
    fun all(s: Skeleton): List<SkeletonFinding> = listOf(
        threeLayers(s),
        limitOnlyFrom655(s),
        noNumbers(s),
        proximityDecidable(s),
        deterministic(s),
        notDuplicate865(s),
    )

    fun worst(findings: List<SkeletonFinding>): SkeletonVerdict =
        findings.fold(SkeletonVerdict.PASS) { acc, f -> SkeletonVerdict.worst(acc, f.verdict) }

    /** 一行汇总：通过／提示／红 各几条。 */
    fun summary(findings: List<SkeletonFinding>): String {
        val pass = findings.count { it.verdict == SkeletonVerdict.PASS }
        val hint = findings.count { it.verdict == SkeletonVerdict.HINT }
        val deny = findings.count { it.verdict == SkeletonVerdict.DENY }
        return "通过 " + pass + "／提示 " + hint + "／红 " + deny
    }

    /** 一张骨架的唯一出口：汇总一行＋逐条结论，出门前再过一次闸。 */
    fun sceneLine(s: Skeleton): String {
        val findings = all(s)
        val text = summary(findings) + "\n" + findings.joinToString("\n") { it.line() }
        SkeletonGuard.rejectAll(text)
        return text
    }
}

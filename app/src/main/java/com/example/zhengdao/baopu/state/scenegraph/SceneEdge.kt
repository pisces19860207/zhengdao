// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百三十六批 · 环境.分层场景图：关系边。
// 三类边同一张表，判定只查这张表，不去翻节点字段：
//   part-of   child → parent（部件→物体/房间；物体→房间；房间→建筑）
//   placement item → space（in/on/behind，带距离档）
//   affordance node → 语境空间（可坐/可钻/可倚/可放/可穿，枚举闭集）
// 距离档是**输入**：由调用方拿 655 的 GJK 读数经 GeometryBridge 换算，本包不测距离。
package com.example.zhengdao.baopu.state.scenegraph

import com.example.zhengdao.baopu.state.containment.Grade

/** 一条关系边。载荷与种类一一对应：位置边带方位与距离档，可做边带枚举，part-of 不带载荷。 */
internal data class SceneEdge(
    val kind: EdgeKind,
    val from: String,
    val to: String,
    val placement: Placement? = null,
    val distance: Grade? = null,
    val affordance: Affordance? = null,
) {
    init {
        require(from.isNotBlank() && to.isNotBlank()) { "边的两端都要有 id" }
        require(from != to) { "边的两端不许是同一个节点：$from" }
        require((kind == EdgeKind.PLACEMENT) == (placement != null)) {
            "in/on/behind 只许出现在位置边上：${kind.label}"
        }
        require((kind == EdgeKind.PLACEMENT) == (distance != null)) {
            "位置边必须带距离档（655 读数换算，本包不测量）：$from→$to"
        }
        require((kind == EdgeKind.AFFORDANCE) == (affordance != null)) {
            "可做项只许出现在 affordance 边上，且必须是枚举：$from→$to"
        }
    }

    /** 机读快照：一类一行，位置边带方位与距离档，可做边带枚举名。 */
    fun line(): String = when (kind) {
        EdgeKind.PART_OF -> "$from 属于 $to"
        EdgeKind.PLACEMENT -> {
            val where = requireNotNull(placement)
            val band = requireNotNull(distance)
            "$from ${where.label} $to（距离${band.label}）"
        }
        EdgeKind.AFFORDANCE -> {
            val what = requireNotNull(affordance)
            "$from ${what.label}（在 $to）"
        }
    }

    companion object {
        /** 确定性次序：种类→起点→终点→方位→距离→可做项。全包只此一份排序口径。 */
        val ORDER: Comparator<SceneEdge> = compareBy<SceneEdge>(
            { it.kind.ordinal },
            { it.from },
            { it.to },
            { it.placement?.ordinal ?: -1 },
            { it.distance?.ordinal ?: -1 },
            { it.affordance?.ordinal ?: -1 },
        )

        fun partOf(child: String, parent: String): SceneEdge = SceneEdge(EdgeKind.PART_OF, child, parent)

        fun placed(item: String, space: String, placement: Placement, distance: Grade): SceneEdge =
            SceneEdge(EdgeKind.PLACEMENT, item, space, placement = placement, distance = distance)

        fun affords(node: String, context: String, affordance: Affordance): SceneEdge =
            SceneEdge(EdgeKind.AFFORDANCE, node, context, affordance = affordance)
    }
}
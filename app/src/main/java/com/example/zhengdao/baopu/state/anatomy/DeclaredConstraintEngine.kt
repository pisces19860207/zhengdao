// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百二十七批 · 918 ConstraintEngine 的唯一落位实现（922 H10 余项）。
// 独立订阅三件输出（ShapePrimitive 列表 + FrameResolution + TopologyRelations），
// 只判三类输入的自洽性，不重算几何、不重写拓扑、不造第二套判定档：
//   · 档位沿用 ValidationLevel（PASS / WARN / INVALID），语义对齐 Validation.kt：
//     未观测只给 WARN，不升 INVALID；
//   · 规则表为最小工程映射（非解剖学权威），每条 finding 的 constraintId 必在 descriptors 表内；
//   · 缺输入（无形体 / 无拓扑关系）⇒ absent(NOT_OBSERVED)，不编默认值。
// 拓扑 ≠ 碰撞：本件只查关系表自洽，不做碰撞探测（代理重叠判定仍是 validateProxyOverlap）。
// 全 internal：公开面零变化（硬规七）。
package com.example.zhengdao.baopu.state.anatomy

import com.example.zhengdao.baopu.state.geometry.vec3IsFinite

internal object DeclaredConstraintEngine : ConstraintEngine {

    private const val SHAPES_SUBJECT: String = "anatomy.constraint.shapes"
    private const val TOPOLOGY_SUBJECT: String = "anatomy.constraint.topology"

    /** 规则清单（固定顺序）：每条 finding 的 constraintId 必在这张表里。 */
    val descriptors: List<ConstraintDescriptor> = listOf(
        ConstraintDescriptor("shape.transform", "形体变换须平移有限且旋转正交"),
        ConstraintDescriptor("frame.resolution", "帧解析两端帧身份非空且采样点有限"),
        ConstraintDescriptor("frame.samples", "帧采样点数：未观测只记 WARN"),
        ConstraintDescriptor("topology.self_loop", "拓扑三类关系不许自环"),
        ConstraintDescriptor("topology.duplicate", "拓扑边不许重复登记"),
        ConstraintDescriptor("topology.endpoints", "拓扑边端点须落在挂接节点集合内"),
    )

    override fun evaluate(input: ConstraintInput): Resolution<List<ConstraintFinding>> {
        if (input.shapes.isEmpty()) {
            return Resolution.Absent(SHAPES_SUBJECT, AbsenceReason.NOT_OBSERVED)
        }
        if (
            input.topology.attachments.isEmpty() &&
            input.topology.adjacency.isEmpty() &&
            input.topology.transitions.isEmpty()
        ) {
            return Resolution.Absent(TOPOLOGY_SUBJECT, AbsenceReason.NOT_OBSERVED)
        }
        return Resolution.Present(
            listOf(
                shapeTransform(input.shapes),
                frameResolution(input.frame),
                frameSamples(input.frame),
                topologySelfLoop(input.topology),
                topologyDuplicate(input.topology),
                topologyEndpoints(input.topology),
            ),
        )
    }

    private fun shapeTransform(shapes: List<ShapePrimitive>): ConstraintFinding {
        val bad = shapes.count { primitive ->
            !vec3IsFinite(primitive.transform.offset) || !primitive.transform.rotation.isOrthonormal()
        }
        val level = if (bad == 0) ValidationLevel.PASS else ValidationLevel.INVALID
        val detail = if (bad == 0) {
            "形体变换：${shapes.size} 件均有限且旋转正交"
        } else {
            "形体变换：$bad 件旋转非正交或平移非有限"
        }
        return ConstraintFinding("shape.transform", level, detail)
    }

    private fun frameResolution(frame: FrameResolution): ConstraintFinding {
        val blankId = frame.regionFrameId.isBlank() || frame.targetFrameId.isBlank()
        val badPoint = frame.points.any { !vec3IsFinite(it) }
        val level = if (!blankId && !badPoint) ValidationLevel.PASS else ValidationLevel.INVALID
        val detail = when {
            blankId -> "帧解析：regionFrameId 或 targetFrameId 为空"
            badPoint -> "帧解析：存在非有限采样点"
            else -> "帧解析：${frame.regionFrameId} -> ${frame.targetFrameId}"
        }
        return ConstraintFinding("frame.resolution", level, detail)
    }

    /** 未观测（没有采样点）只记 WARN，与 918 completeness 的 unobserved 口径一致。 */
    private fun frameSamples(frame: FrameResolution): ConstraintFinding {
        return if (frame.points.isEmpty()) {
            ConstraintFinding("frame.samples", ValidationLevel.WARN, "帧采样：未给查询点（未观测）")
        } else {
            ConstraintFinding("frame.samples", ValidationLevel.PASS, "帧采样：${frame.points.size} 个查询点")
        }
    }

    private fun topologySelfLoop(topology: TopologyRelations): ConstraintFinding {
        val selfLoop = topology.attachments.any { it.owner == it.target } ||
            topology.adjacency.any { it.from == it.to } ||
            topology.transitions.any { it.from == it.to }
        return if (selfLoop) {
            ConstraintFinding("topology.self_loop", ValidationLevel.INVALID, "拓扑：存在自环边")
        } else {
            ConstraintFinding(
                "topology.self_loop",
                ValidationLevel.PASS,
                "拓扑：无自环（挂接${topology.attachments.size}/邻接${topology.adjacency.size}/迁移${topology.transitions.size}）",
            )
        }
    }

    private fun topologyDuplicate(topology: TopologyRelations): ConstraintFinding {
        val attachmentPairs = topology.attachments.map { it.owner to it.target }
        val adjacencyPairs = topology.adjacency.map { it.from to it.to }
        val transitionPairs = topology.transitions.map { it.from to it.to }
        val duplicate = attachmentPairs.distinct().size != attachmentPairs.size ||
            adjacencyPairs.distinct().size != adjacencyPairs.size ||
            transitionPairs.distinct().size != transitionPairs.size
        return if (duplicate) {
            ConstraintFinding("topology.duplicate", ValidationLevel.INVALID, "拓扑：存在重复边")
        } else {
            ConstraintFinding("topology.duplicate", ValidationLevel.PASS, "拓扑：三类边均无重复")
        }
    }

    private fun topologyEndpoints(topology: TopologyRelations): ConstraintFinding {
        val nodes = buildSet {
            topology.attachments.forEach {
                add(it.owner)
                add(it.target)
            }
        }
        val endpoints = topology.adjacency.flatMap { listOf(it.from, it.to) } +
            topology.transitions.flatMap { listOf(it.from, it.to) }
        val unknown = endpoints.filter { it !in nodes }
        return if (unknown.isEmpty()) {
            ConstraintFinding(
                "topology.endpoints",
                ValidationLevel.PASS,
                "拓扑：端点均在登记节点内（节点${nodes.size}）",
            )
        } else {
            ConstraintFinding(
                "topology.endpoints",
                ValidationLevel.INVALID,
                "拓扑：${unknown.size} 个端点不在登记节点内",
            )
        }
    }
}

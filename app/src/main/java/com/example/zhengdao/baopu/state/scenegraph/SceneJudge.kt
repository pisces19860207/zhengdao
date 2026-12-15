// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百三十六批 · 环境.分层场景图：三态判定本体。
// 「这个房间能不能做这个动作」＝图查询（要哪条边／哪一层）＋既有件判定（不重算）：
//   坐下/倚靠/放置 → 655 姿态＋互穿 ＋ 位置边距离档
//   钻入/进房间   → 741 空间容纳（进房间再加 795 容量四要素）＋ 655 姿态/可达
//   穿过          → 742 孔位三参数 ＋ 655 姿态
// 阻塞原因一律指到节点或边；不合适的结论必带至少一条硬原因。
package com.example.zhengdao.baopu.state.scenegraph

import com.example.zhengdao.baopu.state.capacity.CapacityRule
import com.example.zhengdao.baopu.state.capacity.CapacityVerdict
import com.example.zhengdao.baopu.state.containment.AuditItem
import com.example.zhengdao.baopu.state.containment.AuditState
import com.example.zhengdao.baopu.state.containment.Containment
import com.example.zhengdao.baopu.state.containment.ContainmentState
import com.example.zhengdao.baopu.state.containment.Grade
import com.example.zhengdao.baopu.state.containment.LimitReason
import com.example.zhengdao.baopu.state.containment.StanceAudit
import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.PoseGateReading
import com.example.zhengdao.baopu.state.geometry.PoseGateState
import com.example.zhengdao.baopu.state.geometry.PoseVerdict
import com.example.zhengdao.baopu.state.geometry.applied.OpeningJudge
import com.example.zhengdao.baopu.state.geometry.applied.OpeningState

/** 场景判定器。纯函数：只吃图与输入读数，不碰 IO、不碰时钟、不用随机。 */
internal object SceneJudge {

    /** 主判定：先查图（节点存在、可做边存在、可通行性），再按动作分派既有件。 */
    fun judge(graph: SceneGraph, request: ActionRequest): SceneVerdict {
        val target = graph.node(request.target) ?: return absent(request)
        val basis = ArrayList<String>()
        val pose = GeometryBridge.poseCheck(request.posture)
        basis += "655:姿态=" + when (pose.state) {
            PoseGateState.OK -> "合法"
            PoseGateState.COLLISION -> "不合法"
            PoseGateState.UNKNOWN -> "判不了"
        }
        val audit = GeometryBridge.auditOf(
            stance = request.stance,
            pose = pose,
            reach = GeometryBridge.reachOf(request.posture.reachChain, request.reachSpanCm),
        )
        noteReach(audit, basis)

        val blockers = ArrayList<SceneBlocker>()
        blockers += poseBlockers(target, pose)
        blockers += affordanceBlockers(target, request.kind, graph.affordanceEdgeOf(target.id, request.kind.affordance))
        blockers += passabilityBlockers(target, request.kind)
        blockers += geometryBlockers(graph, target, request)
        blockers += kindBlockers(target, request, audit, basis)
        return verdictOf(request, blockers, basis)
    }

    /** 655 的可达读数进依据表（未证明不进：那等于没判）。 */
    private fun noteReach(audit: StanceAudit, basis: MutableList<String>) {
        val reach = audit.stateOf(AuditItem.REACH)
        if (reach != AuditState.UNPROVEN) basis += "655:可达=" + reach.label
    }

    private fun poseBlockers(target: SceneNode, pose: PoseGateReading): List<SceneBlocker> {
        // 901：UNKNOWN 不是通过 —— 出口闸判不了，就按 fail-closed 给硬阻塞（「没排除穿模」）。
        if (pose.state == PoseGateState.UNKNOWN) {
            return listOf(
                hard(target, null, "655:姿态判不了（" + pose.unknownReasons.joinToString("；") + "）"),
            )
        }
        if (pose.verdict.valid) return emptyList()
        val kinds = pose.verdict.violations.map { it.kind.name }.distinct().sorted()
        return listOf(hard(target, null, "655:姿态不合法（" + kinds.joinToString("、") + "）"))
    }

    private fun affordanceBlockers(target: SceneNode, kind: ActionKind, edge: SceneEdge?): List<SceneBlocker> {
        if (edge != null) return emptyList()
        return listOf(hard(target, null, "缺${kind.affordance.name}边：${target.id} 没有登记「${kind.affordance.label}」"))
    }

    private fun passabilityBlockers(target: SceneNode, kind: ActionKind): List<SceneBlocker> {
        if (!kind.traversal) return emptyList()
        return when (target.passability) {
            Passability.OPEN -> emptyList()
            Passability.NARROW -> listOf(soft(target, null, "可通行性：勉强可通行"))
            Passability.BLOCKED -> listOf(hard(target, null, "可通行性：不可通行"))
        }
    }

    /** 655 的两项：位置边两端都登记了凸体才判互穿；非穿越动作再看距离档。 */
    private fun geometryBlockers(graph: SceneGraph, target: SceneNode, request: ActionRequest): List<SceneBlocker> {
        val edge = graph.placementEdgeOf(target.id) ?: return emptyList()
        val other = graph.node(edge.to) ?: return emptyList()
        val out = ArrayList<SceneBlocker>()
        out += contactBlockers(target, other, edge, request.posture.shapes)
        if (!request.kind.traversal) out += distanceBlockers(target, edge)
        return out
    }

    private fun contactBlockers(
        target: SceneNode,
        other: SceneNode,
        edge: SceneEdge,
        shapes: Map<String, ConvexShape>,
    ): List<SceneBlocker> {
        val a = shapes[target.id] ?: return emptyList()
        val b = shapes[other.id] ?: return emptyList()
        val contact = GeometryBridge.contactOf(a, b)
        return when {
            !contact.judged -> listOf(soft(target, edge, "655:" + contact.detail))
            contact.penetrating -> listOf(hard(target, edge, "655:与 ${other.id} 互穿（EPA 深度大于接触容差）"))
            else -> emptyList()
        }
    }

    private fun distanceBlockers(target: SceneNode, edge: SceneEdge): List<SceneBlocker> =
        if (edge.distance == Grade.LARGE) {
            listOf(soft(target, edge, "距离档大：物件在空间另一头，可坐/可倚/可放都要先靠近"))
        } else {
            emptyList()
        }

    private fun kindBlockers(
        target: SceneNode,
        request: ActionRequest,
        audit: StanceAudit,
        basis: MutableList<String>,
    ): List<SceneBlocker> = when (request.kind) {
        ActionKind.CRAWL_INTO -> containmentBlockers(target, request, audit, basis)
        ActionKind.ENTER_ROOM -> containmentBlockers(target, request, audit, basis) + capacityBlockers(target, basis)
        ActionKind.PASS_THROUGH -> openingBlockers(target, request, basis)
        ActionKind.SIT_ON, ActionKind.LEAN_ON, ActionKind.PLACE_ON -> emptyList()
    }

    /** 741：空间档＋站位＋朝向＋四项台账 ⇒ 三态。缺空间档只记「未证明」，不替它判。 */
    private fun containmentBlockers(
        target: SceneNode,
        request: ActionRequest,
        audit: StanceAudit,
        basis: MutableList<String>,
    ): List<SceneBlocker> {
        val space = target.space
            ?: return listOf(soft(target, null, "缺 741 空间档：${target.id} 没登记可用高/宽/深与开口，未证明"))
        val verdict = Containment.judge(space, request.stance, request.facing, audit)
        basis += "741:空间=" + verdict.state.label
        return when (verdict.state) {
            ContainmentState.FIT -> emptyList()
            ContainmentState.MARGINAL -> verdict.reasons.map { soft(target, null, "741:" + it.label) }
            ContainmentState.NOFIT -> nofitBlockers(target, verdict.reasons)
        }
    }

    /** 741 判死时，硬原因原样带出；全是软原因（三轴差两档）就补一条硬原因说明「将就不了」。 */
    private fun nofitBlockers(target: SceneNode, reasons: List<LimitReason>): List<SceneBlocker> {
        val mapped = reasons.map { SceneBlocker(target.id, null, it.hard, "741:" + it.label) }
        if (mapped.any { it.hard }) return mapped
        val detail = reasons.joinToString("、") { it.label }
        return mapped + hard(target, null, "741:三轴差两档以上${if (detail.isBlank()) "" else "（$detail）"}，将就不了")
    }

    /** 742：孔位三参数全进通过条件；缺参只报条件不足，不拿默认档凑结论。 */
    private fun openingBlockers(target: SceneNode, request: ActionRequest, basis: MutableList<String>): List<SceneBlocker> {
        val params = target.opening
            ?: return listOf(soft(target, null, "缺 742 孔位参数（孔心高度/内径/壁厚）：条件不足"))
        val verdict = OpeningJudge.judge(params, request.stance)
        basis += "742:孔位=" + verdict.state.label
        return when (verdict.state) {
            OpeningState.PASS -> emptyList()
            OpeningState.BLOCKED -> verdict.blockers.map { hard(target, null, "742:" + it.label) }
            OpeningState.ABSENT -> listOf(soft(target, null, "742:缺=" + verdict.missing.joinToString("、")))
        }
    }

    /** 795：容量四要素判矛盾就进不去；判不出来最多勉强。 */
    private fun capacityBlockers(target: SceneNode, basis: MutableList<String>): List<SceneBlocker> {
        val claim = target.capacity
            ?: return listOf(soft(target, null, "缺 795 容量断言（数量/分配/范围/时段）：未证明"))
        val result = CapacityRule.judge(claim)
        basis += "795:容量=" + result.verdict.label
        return when (result.verdict) {
            CapacityVerdict.SUPPORT -> emptyList()
            CapacityVerdict.CONTRADICTION -> listOf(hard(target, null, "795:容量口径判矛盾：" + result.reason))
            CapacityVerdict.UNKNOWN -> listOf(soft(target, null, "795:容量未判出：" + result.reason))
        }
    }

    private fun verdictOf(
        request: ActionRequest,
        blockers: List<SceneBlocker>,
        basis: List<String>,
    ): SceneVerdict {
        val sorted = blockers.distinct().sortedWith(SceneBlocker.ORDER)
        val state = when {
            sorted.any { it.hard } -> SceneState.NOFIT
            sorted.isNotEmpty() -> SceneState.MARGINAL
            else -> SceneState.FIT
        }
        return SceneVerdict(state, request.kind, request.target, sorted, basis.distinct())
    }

    private fun absent(request: ActionRequest): SceneVerdict = SceneVerdict(
        state = SceneState.NOFIT,
        action = request.kind,
        target = request.target,
        blockers = listOf(SceneBlocker(request.target, null, true, "场景图里没有这个节点")),
        basis = listOf("场景图:节点不存在"),
    )
}

private fun hard(target: SceneNode, edge: SceneEdge?, reason: String): SceneBlocker =
    SceneBlocker(target.id, edge, true, reason)

private fun soft(target: SceneNode, edge: SceneEdge?, reason: String): SceneBlocker =
    SceneBlocker(target.id, edge, false, reason)
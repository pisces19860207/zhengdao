// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十七批 · G-3 统一 SpatialQuery 契约的可读接线：
// 收进世界模型门面（经 WorldModel.spatial）与推演引擎（SimStep stagePose 留痕）。
// 只读、不落维、不改档、不重写 892 的调度；查询本体仍在 state/geometry/query/。
// 第一千四百二十八批：从诊断留痕到真实计算消费——真实帧位姿（parentFromThis）经
// 919 RegionFrames（委托 916 FrameGraph.validate / Transform3.then/parentFromChild）
// 摆到世界，再交 917 SpatialQuery.distance/overlap 出判定（poseVerdict），由 stagePose 消费。
package com.example.zhengdao.baopu.worldmodel

import com.example.zhengdao.baopu.state.anatomy.RegionFrames
import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.FrameId
import com.example.zhengdao.baopu.state.geometry.Transform3
import com.example.zhengdao.baopu.state.geometry.Vec3
import com.example.zhengdao.baopu.state.geometry.query.QueryQuality
import com.example.zhengdao.baopu.state.geometry.query.QueryStatus
import com.example.zhengdao.baopu.state.geometry.query.SpatialQuery

/**
 * 第一千四百二十八批 · 空间姿态探针输入：真实帧位姿（每帧 parentFromThis）＋
 * 两个挂在区域帧上的局部凸体。
 *
 * 位姿必须由调用方给真实值；缺帧、图外帧、旋转非正交一律拒答（fail-closed），
 * 绝不拿单位位姿或默认变换顶上。
 */
internal data class SpatialPoseProbe(
    val parentFromThis: Map<FrameId, Transform3>,
    val frameA: FrameId,
    val shapeA: ConvexShape,
    val frameB: FrameId,
    val shapeB: ConvexShape,
)

/**
 * 空间姿态查询的判定输出（1428）：事实 contact/distanceCm 只在结论成立时非空；
 * contact=null 表示拒答（fail-closed），不是「不接触」也不是「接触」。
 */
internal data class SpatialPoseReading(
    val graphOk: Boolean,
    val contact: Boolean?,
    val distanceCm: Double?,
    val status: QueryStatus,
    val quality: QueryQuality?,
    val reason: String,
) {
    /** 是否真的算出了结论（拒答为 false）。 */
    val concluded: Boolean get() = contact != null

    /** 可读一行（确定性纯串；拒答/无结论时不给数值事实）。 */
    fun line(): String = "空间姿态[1428]:graphOk=" + graphOk +
        ",contact=" + (contact?.toString() ?: "refused") +
        ",distanceCm=" + (distanceCm?.toString() ?: "none") +
        ",status=" + status.name +
        ",quality=" + (quality?.name ?: "none") +
        if (reason.isBlank()) "" else ",reason=" + reason
}

/**
 * 空间查询契约只读读数。纯函数：同输入必得同输出，不含时钟、随机。
 * 所有判定委托 [SpatialQuery] 四件，不重写算法。
 */
internal object SpatialQueryWiring {

    /** 契约身份行：四件 + status/quality 两维 + cm 唯一单位。 */
    fun identityLine(): String =
        "空间查询契约[917]:queries=distance/overlap/closestPoint/containment,status=6,quality=3,unit=cm"

    /** file:行登记（测试逐行核验指向真实符号行）。 */
    fun defaultLine(): String =
        "空间查询契约[917]:distance=state/geometry/query/DistanceQuery.kt:23," +
            "overlap=state/geometry/query/OverlapQuery.kt:26," +
            "closest=state/geometry/query/ClosestPointQuery.kt:18," +
            "containment=state/geometry/query/ContainmentQuery.kt:23"

    /** 距离只读回显：非 Success 时不回显数值（调用方据 status/quality 拒绝结论）。 */
    fun distanceLine(a: ConvexShape, b: ConvexShape): String {
        val result = SpatialQuery.distance(a, b)
        val facts = result.facts
        return if (result.hasConclusion && facts != null) {
            "空间查询[917]:distanceCm=" + facts.distanceCm +
                ",status=" + result.diagnostics.status +
                ",quality=" + result.diagnostics.quality
        } else {
            "空间查询[917]:refused,status=" + result.diagnostics.status +
                ",quality=" + result.diagnostics.quality
        }
    }

    /** 相交只读回显：overlap 布尔只取 facts.overlap，不从距离 0 猜。 */
    fun overlapLine(a: ConvexShape, b: ConvexShape): String {
        val result = SpatialQuery.overlap(a, b)
        val facts = result.facts
        return if (result.hasConclusion && facts != null) {
            "空间查询[917]:overlap=" + facts.overlap +
                ",penetration=" + (facts.penetration != null) +
                ",status=" + result.diagnostics.status +
                ",quality=" + result.diagnostics.quality
        } else {
            "空间查询[917]:refused,status=" + result.diagnostics.status +
                ",quality=" + result.diagnostics.quality
        }
    }

    /**
     * 1423 · EPA 异常语义契约行：五态分类 + 执行异常→NonConverged 失败态的映射。
     * 纯串、确定性，只描述契约不跑内核；消费者据此区分数值求解失败与几何接触。
     */
    fun epaLine(): String =
        "空间查询EPA[1423]:outcomes=" +
            "validPenetration/noValidPenetration/degenerate/unsupported/executionError," +
            "executionFailureStatus=NonConverged," +
            "executionFailureFacts=none," +
            "attempt=GjkEpaAdapter.kt:56," +
            "classify=GjkEpaAdapter.kt:184," +
            "enum=QueryContract.kt:37"

    /**
     * 1423 · 相交 EPA 态只读回显：执行异常（NonConverged）与几何接触（Success）分列，
     * 故障原因写在 cause 段，绝不把求解失败伪装成 overlap 接触档。
     */
    fun overlapEpaLine(a: ConvexShape, b: ConvexShape): String {
        val result = SpatialQuery.overlap(a, b)
        val diag = result.diagnostics
        val facts = result.facts
        return if (result.hasConclusion && facts != null) {
            "空间查询EPA[1423]:overlap=" + facts.overlap +
                ",penetration=" + (facts.penetration != null) +
                ",status=" + diag.status + ",quality=" + diag.quality
        } else {
            "空间查询EPA[1423]:refused,status=" + diag.status +
                ",quality=" + diag.quality +
                ",cause=" + (diag.assumptions.firstOrNull { it.contains("EPA") } ?: "无")
        }
    }

    /**
     * 1428 真实消费：真实帧位姿 → 919 RegionFrames（916 FrameGraph.validate ＋
     * 916 Transform3.then/parentFromChild）→ 917 SpatialQuery.distance/overlap → 判定。
     *
     * 缺帧位姿 / 图外帧 / 旋转非正交 / 查询无结论 ⇒ contact=null 拒答（fail-closed）。
     * 全函数纯读：不写状态、不落维、不改 901 语义、不重写几何算法。
     */
    fun poseVerdict(probe: SpatialPoseProbe): SpatialPoseReading {
        val graph = RegionFrames.validate()
        if (!graph.ok) {
            return refused(false, QueryStatus.InvalidInput, null, "frame-graph:" + (graph.reason ?: "invalid"))
        }
        val frames = RegionFrames.frames()
        val parentOf = frames.associate { it.frameId to it.parentFrameId }
        val chainA = chainOf(probe.frameA, parentOf)
            ?: return refused(true, QueryStatus.InvalidInput, null, "frame-not-in-region-graph")
        val chainB = chainOf(probe.frameB, parentOf)
            ?: return refused(true, QueryStatus.InvalidInput, null, "frame-not-in-region-graph")
        val needed = (chainA + chainB).distinct()
        if (needed.any { it !in probe.parentFromThis }) {
            return refused(true, QueryStatus.InvalidInput, null, "pose-missing")
        }
        if (needed.any { !probe.parentFromThis.getValue(it).rotation.isOrthonormal() }) {
            return refused(true, QueryStatus.InvalidInput, null, "pose-not-orthonormal")
        }
        val parentFromThisOf: (FrameId) -> Transform3 = { frame -> probe.parentFromThis.getValue(frame) }
        val worldA = RegionFrames.worldTransform(probe.frameA, parentFromThisOf)
        val worldB = RegionFrames.worldTransform(probe.frameB, parentFromThisOf)
        val a: ConvexShape = FrameShape(probe.shapeA, worldA)
        val b: ConvexShape = FrameShape(probe.shapeB, worldB)
        val dist = SpatialQuery.distance(a, b)
        val over = SpatialQuery.overlap(a, b)
        if (!dist.hasConclusion || !over.hasConclusion) {
            val failed = if (!dist.hasConclusion) dist else over
            return refused(true, failed.diagnostics.status, failed.diagnostics.quality, "query-refused")
        }
        val dFacts = dist.facts
        val oFacts = over.facts
        if (dFacts == null || oFacts == null) {
            return refused(true, QueryStatus.Unsupported, null, "query-facts-missing")
        }
        val exact = dist.diagnostics.quality == QueryQuality.Exact &&
            over.diagnostics.quality == QueryQuality.Exact
        val quality = if (exact) QueryQuality.Exact else QueryQuality.Approximate
        return SpatialPoseReading(true, oFacts.overlap, dFacts.distanceCm, QueryStatus.Success, quality, "")
    }

    private fun chainOf(frame: FrameId, parentOf: Map<FrameId, FrameId>): List<FrameId>? {
        if (frame == FrameId.WORLD) return emptyList()
        val out = ArrayList<FrameId>()
        var cur = frame
        while (cur != FrameId.WORLD) {
            val parent = parentOf[cur] ?: return null
            out.add(cur)
            cur = parent
            if (out.size > parentOf.size) return null
        }
        return out
    }

    private fun refused(
        graphOk: Boolean,
        status: QueryStatus,
        quality: QueryQuality?,
        reason: String,
    ): SpatialPoseReading = SpatialPoseReading(graphOk, null, null, status, quality, reason)

    /** 挂在区域帧局部坐标上的凸体：世界支撑点＝世界位姿 parentFromChild(局部支撑(回旋方向))。 */
    private class FrameShape(
        private val base: ConvexShape,
        private val world: Transform3,
    ) : ConvexShape {
        override fun support(dir: Vec3): Vec3 =
            world.parentFromChild(base.support(world.rotation.transposeTimes(dir)))
    }
}

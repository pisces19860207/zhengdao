// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十七批 · G-3 统一 SpatialQuery 契约 ①：DistanceQuery。
// 距离＋双见证点＋法向（法向语义固定 A→B）。相交布尔不在这里猜，归 OverlapQuery。
package com.example.zhengdao.baopu.state.geometry.query

import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.GeometryNotes
import com.example.zhengdao.baopu.state.geometry.Vec3

/** 距离查询（适配 655 Gjk.distance，不改内核语义）。 */
object DistanceQuery {

    const val ALGORITHM = "GJK@655"

    /**
     * 求两凸体最近距离与见证点。
     *
     * 法向固定 **A→B**：从 A 上的见证点指向 B 上的见证点（单位向量）；
     * 相交/接触（GJK 接触带内）distanceCm=0 且 normal=null。
     */
    fun query(a: ConvexShape, b: ConvexShape): SpatialQueryResult<DistanceFacts> {
        val gjk = QueryKernelAdapter.gjkDistance(a, b)
        val failure = QueryKernelAdapter.gjkFailure(gjk, ALGORITHM)
        if (failure != null) return SpatialQueryResult(null, failure)
        val facts = DistanceFacts(
            distanceCm = gjk.distanceCm,
            witnessA = PointRef.world(gjk.witnessA),
            witnessB = PointRef.world(gjk.witnessB),
            normal = if (gjk.intersecting) null else separationNormal(gjk.witnessA, gjk.witnessB),
        )
        val diagnostics = QueryKernelAdapter.success(
            algorithm = ALGORITHM,
            iterations = gjk.iterations,
            toleranceCm = QueryKernelAdapter.GJK_TOLERANCE_CM,
            quality = QueryKernelAdapter.qualityFor(gjk.iterations, QueryKernelAdapter.GJK_MAX_ITERATIONS),
            assumptions = listOf(gjk.assumption, GeometryNotes.NOT_MEASUREMENT),
        )
        return SpatialQueryResult(facts, diagnostics)
    }

    /** 法向 A→B：B 见证点减 A 见证点后归一；重合则无方向。 */
    private fun separationNormal(witnessA: Vec3, witnessB: Vec3): Vec3? {
        val delta = witnessB - witnessA
        return if (delta.normSq() > 0.0) delta.normalized() else null
    }
}
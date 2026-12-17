// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十七批 · G-3 统一 SpatialQuery 契约 ③：ClosestPointQuery。
// 凸体到查询点的最近点：点在外走 655 GJK 见证点；点在内/边界最近点即查询点本身。
package com.example.zhengdao.baopu.state.geometry.query

import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.GeometryNotes
import com.example.zhengdao.baopu.state.geometry.Vec3

/** 最近点查询（点探针 + 655 GJK 见证点）。 */
object ClosestPointQuery {

    const val ALGORITHM = "GJK-point@655"

    /** 求凸体闭集上距 [point] 最近的点与距离（cm）。 */
    fun query(shape: ConvexShape, point: Vec3): SpatialQueryResult<ClosestPointFacts> {
        val inputFailure = pointQueryInputFailure(
            shape, point, ALGORITHM, QueryKernelAdapter.GJK_TOLERANCE_CM,
        )
        if (inputFailure != null) return SpatialQueryResult(null, inputFailure)
        val gjk = QueryKernelAdapter.gjkDistance(shape, PointProbe(point))
        val probeFailure = QueryKernelAdapter.pointProbeFailure(gjk, ALGORITHM)
        if (probeFailure != null) return SpatialQueryResult(null, probeFailure)
        val facts = if (gjk.intersecting) {
            ClosestPointFacts(point = PointRef.world(point), distanceCm = 0.0)
        } else {
            ClosestPointFacts(point = PointRef.world(gjk.witnessA), distanceCm = gjk.distanceCm)
        }
        val diagnostics = QueryKernelAdapter.success(
            algorithm = ALGORITHM,
            iterations = gjk.iterations,
            toleranceCm = QueryKernelAdapter.GJK_TOLERANCE_CM,
            quality = QueryKernelAdapter.qualityFor(gjk.iterations, QueryKernelAdapter.GJK_MAX_ITERATIONS),
            assumptions = listOf(
                gjk.assumption,
                "点探针零体积标记不计入输入退化；点在内/边界返回查询点本身",
                GeometryNotes.NOT_MEASUREMENT,
            ),
        )
        return SpatialQueryResult(facts, diagnostics)
    }
}
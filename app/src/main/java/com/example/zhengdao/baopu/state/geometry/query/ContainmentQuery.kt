// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十七批 · G-3 统一 SpatialQuery 契约 ④：ContainmentQuery。
// 点在凸体上/内/外/边界：分离 ⇒ OUTSIDE；GJK 接触带内由 EPA 判有无正穿透深度，
// 正深度 ⇒ INSIDE，否则 BOUNDARY。不靠 0 距离猜语义。
package com.example.zhengdao.baopu.state.geometry.query

import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.EpaResult
import com.example.zhengdao.baopu.state.geometry.GeometryNotes
import com.example.zhengdao.baopu.state.geometry.GjkResult
import com.example.zhengdao.baopu.state.geometry.KernelStatus
import com.example.zhengdao.baopu.state.geometry.Vec3
import com.example.zhengdao.baopu.state.geometry.vec3IsFinite

/** 点包容查询（点探针 + 655 GJK/EPA）。 */
object ContainmentQuery {

    const val ALGORITHM = "GJK-point@655+EPA@655"

    /** 判定点相对凸体的落点：INSIDE / OUTSIDE / BOUNDARY。 */
    fun query(shape: ConvexShape, point: Vec3): SpatialQueryResult<ContainmentFacts> {
        val inputFailure = pointQueryInputFailure(
            shape, point, ALGORITHM, QueryKernelAdapter.GJK_TOLERANCE_CM,
        )
        if (inputFailure != null) return SpatialQueryResult(null, inputFailure)
        val probe = PointProbe(point)
        val gjk = QueryKernelAdapter.gjkDistance(shape, probe)
        val probeFailure = QueryKernelAdapter.pointProbeFailure(gjk, ALGORITHM)
        if (probeFailure != null) return SpatialQueryResult(null, probeFailure)
        if (!gjk.intersecting) return outside(gjk)
        val attempt = QueryKernelAdapter.attemptEpaPenetration(shape, probe)
        // 1438：同 OverlapQuery 收窄——只捕白名单业务异常走 NonConverged，Error 原样抛出；
        // 业务异常不再吞成 null 落 BOUNDARY 几何结论（复用 1423 五态归类）。
        val verdict = QueryKernelAdapter.classify(attempt.thrown, attempt.epa)
        if (verdict.outcome == EpaOutcome.ExecutionError) {
            return SpatialQueryResult(
                null,
                QueryKernelAdapter.executionFailure(verdict.reason ?: "EPA 执行异常", ALGORITHM, gjk),
            )
        }
        return contactOrInside(gjk, attempt.epa)
    }

    private fun outside(gjk: GjkResult): SpatialQueryResult<ContainmentFacts> {
        val diagnostics = QueryKernelAdapter.success(
            algorithm = ALGORITHM,
            iterations = gjk.iterations,
            toleranceCm = QueryKernelAdapter.GJK_TOLERANCE_CM,
            quality = QueryKernelAdapter.qualityFor(gjk.iterations, QueryKernelAdapter.GJK_MAX_ITERATIONS),
            assumptions = listOf(gjk.assumption, "分离：超出 655 接触带 ⇒ OUTSIDE",
                GeometryNotes.NOT_MEASUREMENT),
        )
        return SpatialQueryResult(ContainmentFacts(ContainmentRegion.OUTSIDE), diagnostics)
    }

    private fun contactOrInside(gjk: GjkResult, epa: EpaResult?): SpatialQueryResult<ContainmentFacts> {
        if (epa != null && epa.status == KernelStatus.Unsupported) {
            val failure = QueryKernelAdapter.epaFailure(epa, ALGORITHM, gjk)
            if (failure != null) return SpatialQueryResult(null, failure)
        }
        val region = if (positiveDepth(epa)) ContainmentRegion.INSIDE else ContainmentRegion.BOUNDARY
        val quality = if (epa != null) {
            QueryKernelAdapter.qualityFor(epa.iterations, QueryKernelAdapter.EPA_MAX_ITERATIONS)
        } else {
            QueryQuality.Exact
        }
        val diagnostics = QueryKernelAdapter.success(
            algorithm = ALGORITHM,
            iterations = epa?.iterations ?: gjk.iterations,
            toleranceCm = QueryKernelAdapter.EPA_TOLERANCE_CM,
            quality = quality,
            assumptions = listOf(
                gjk.assumption,
                epa?.assumption ?: "EPA 未调用",
                "点探针零体积标记不计入输入退化；正穿透深度 ⇒ INSIDE，否则 BOUNDARY",
                GeometryNotes.NOT_MEASUREMENT,
            ),
        )
        return SpatialQueryResult(ContainmentFacts(region), diagnostics)
    }

    /** 点探针 GJK 的边界标记为 Degenerate（探针零体积）；这里只看 EPA 是否给出正深度。 */
    private fun positiveDepth(epa: EpaResult?): Boolean =
        epa != null && epa.status != KernelStatus.Unsupported &&
            epa.depthCm.isFinite() && epa.depthCm > 0.0 && vec3IsFinite(epa.normal)
}
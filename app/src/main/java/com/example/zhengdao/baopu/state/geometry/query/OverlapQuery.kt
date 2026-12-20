// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十七批 · G-3 统一 SpatialQuery 契约 ②：OverlapQuery。
// 是否相交＋布尔＋穿透档引用 EPA（不改 655 入口带/null 公开语义）。
package com.example.zhengdao.baopu.state.geometry.query

import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.EpaResult
import com.example.zhengdao.baopu.state.geometry.GeometryNotes
import com.example.zhengdao.baopu.state.geometry.GjkResult

// 1423 · EPA 异常语义：intersecting() 经 classify 五态分派，执行异常单列失败态、不落接触档。
/** 相交查询（适配 655 Gjk.distance + Epa.penetration）。 */
object OverlapQuery {

    const val ALGORITHM = "GJK@655+EPA@655"

    /**
     * 相交布尔是唯一相交判据。
     *
     * 相交且 EPA 给出有效穿透体 ⇒ overlap=true 且 penetration 非空（depth/normal 为 EPA 原义）；
     * 接触档（GJK 判相交但 EPA 无有效穿透体）⇒ overlap=true、penetration=null、quality=Approximate；
     * 分离 ⇒ overlap=false、penetration=null、quality=Exact。
     */
    fun query(a: ConvexShape, b: ConvexShape): SpatialQueryResult<OverlapFacts> {
        val gjk = QueryKernelAdapter.gjkDistance(a, b)
        val gjkFailure = QueryKernelAdapter.gjkFailure(gjk, ALGORITHM)
        if (gjkFailure != null) return SpatialQueryResult(null, gjkFailure)
        if (!gjk.intersecting) return separated(gjk)
        return intersecting(a, b, gjk)
    }

    private fun separated(gjk: com.example.zhengdao.baopu.state.geometry.GjkResult): SpatialQueryResult<OverlapFacts> {
        val diagnostics = QueryKernelAdapter.success(
            algorithm = ALGORITHM,
            iterations = gjk.iterations,
            toleranceCm = QueryKernelAdapter.GJK_TOLERANCE_CM,
            quality = QueryKernelAdapter.qualityFor(gjk.iterations, QueryKernelAdapter.GJK_MAX_ITERATIONS),
            assumptions = listOf(gjk.assumption, GeometryNotes.NOT_MEASUREMENT),
        )
        return SpatialQueryResult(OverlapFacts(overlap = false, penetration = null), diagnostics)
    }

    private fun intersecting(
        a: ConvexShape,
        b: ConvexShape,
        gjk: com.example.zhengdao.baopu.state.geometry.GjkResult,
    ): SpatialQueryResult<OverlapFacts> {
        val attempt = QueryKernelAdapter.attemptEpaPenetration(a, b)
        val epa = attempt.epa
        // 1423：异常不再吞成 null 退到接触档——执行异常单独走失败态，保留故障原因。
        // 1438：捕获已收窄到白名单业务异常；Error 不经这里，原样抛出。
        val verdict = QueryKernelAdapter.classify(attempt.thrown, epa)
        return when (verdict.outcome) {
            EpaOutcome.ExecutionError ->
                SpatialQueryResult(
                    null,
                    QueryKernelAdapter.executionFailure(verdict.reason ?: "EPA 执行异常", ALGORITHM, gjk),
                )
            EpaOutcome.Unsupported -> {
                val failure = QueryKernelAdapter.epaFailure(epa, ALGORITHM, gjk)
                if (failure != null) SpatialQueryResult(null, failure) else contactBand(gjk, epa)
            }
            // 917 既有行为：退化/正常无穿透体均落到接触档（Success+Approximate），不回归。
            EpaOutcome.Degenerate, EpaOutcome.NoValidPenetration -> contactBand(gjk, epa)
            EpaOutcome.ValidPenetration -> penetrated(gjk, epa!!)
        }
    }

    private fun penetrated(
        gjk: GjkResult,
        epa: EpaResult,
    ): SpatialQueryResult<OverlapFacts> {
        val facts = OverlapFacts(
            overlap = true,
            penetration = PenetrationFacts(depthCm = epa.depthCm, normal = epa.normal),
        )
        val diagnostics = QueryKernelAdapter.success(
            algorithm = ALGORITHM,
            iterations = epa.iterations,
            toleranceCm = QueryKernelAdapter.EPA_TOLERANCE_CM,
            quality = QueryKernelAdapter.qualityFor(epa.iterations, QueryKernelAdapter.EPA_MAX_ITERATIONS),
            assumptions = listOf(gjk.assumption, epa.assumption, GeometryNotes.NOT_MEASUREMENT),
        )
        return SpatialQueryResult(facts, diagnostics)
    }

    /** 接触档：GJK 判相交，但 EPA 未给有效穿透体（depth=0/退化）——布尔可用、穿透档缺省。 */
    private fun contactBand(
        gjk: GjkResult,
        epa: EpaResult?,
    ): SpatialQueryResult<OverlapFacts> {
        val facts = OverlapFacts(overlap = true, penetration = null)
        val diagnostics = QueryDiagnostics(
            status = QueryStatus.Success,
            quality = QueryQuality.Approximate,
            algorithm = ALGORITHM,
            iterations = epa?.iterations ?: gjk.iterations,
            toleranceCm = QueryKernelAdapter.EPA_TOLERANCE_CM,
            assumptions = listOf(
                gjk.assumption,
                epa?.assumption ?: "EPA 未调用",
                epa?.reason ?: "接触档：无有效穿透体，penetration=null",
                GeometryNotes.NOT_MEASUREMENT,
            ),
        )
        return SpatialQueryResult(facts, diagnostics)
    }
}
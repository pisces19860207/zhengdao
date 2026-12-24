// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十七批 · G-3 统一 SpatialQuery 契约：655 GJK/EPA 适配层。
//
// 判据④：Gjk.kt / Epa.kt / Shapes.kt 一字不改（SHA256 锁见测试），
// 所有状态/质量/容差的翻译只在**本文件**完成；只调用 Gjk.distance / Epa.penetration，
// 不复制算法、不改公开语义（接触带 1e-8 cm / 入口带 1e-7 cm）。
package com.example.zhengdao.baopu.state.geometry.query

import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.Epa
import com.example.zhengdao.baopu.state.geometry.EpaResult
import com.example.zhengdao.baopu.state.geometry.GeometryNotes
import com.example.zhengdao.baopu.state.geometry.Gjk
import com.example.zhengdao.baopu.state.geometry.GjkResult
import com.example.zhengdao.baopu.state.geometry.KernelStatus
import com.example.zhengdao.baopu.state.geometry.vec3IsFinite

internal object QueryKernelAdapter {

    // 1423 测试注入点：默认 null ⇒ 生产永远直调 655；仅单测临时置入以复现「EPA 执行异常」。
    // 用 @Volatile 保证跨线程可见；测试在 finally 复位，不改变任何生产行为与公开面。
    @Volatile
    internal var epaForTest: ((ConvexShape, ConvexShape) -> EpaResult?)? = null

    // 唯一的内核调用点：四个查询只经这里调 655，不在别处直接触内核。
    fun gjkDistance(a: ConvexShape, b: ConvexShape): GjkResult = Gjk.distance(a, b)

    fun epaPenetration(a: ConvexShape, b: ConvexShape): EpaResult? =
        epaForTest?.invoke(a, b) ?: Epa.penetration(a, b)

    /** 1438 · 收窄捕获的一次 EPA 尝试：正常结果（[epa] 可空）或只命中白名单的业务异常（[thrown]）。 */
    data class EpaAttempt(val epa: EpaResult?, val thrown: Exception?)

    /**
     * 1438 · EPA 合理业务异常白名单（按 EPA/GJK 数值求解实际会抛的运行时异常定）：
     * ArithmeticException（数值运算）、IllegalArgumentException（输入/支撑契约 require）、
     * IllegalStateException（内部状态契约 check）、IndexOutOfBoundsException（多面体顶点/面索引越界）、
     * NoSuchElementException（空面集取元素）。
     * 白名单之外的异常与 Error 族（OutOfMemoryError / StackOverflowError / AssertionError / LinkageError 等）一律不收。
     */
    fun isRecoverableEpaFailure(e: Throwable): Boolean = when (e) {
        is ArithmeticException,
        is IllegalArgumentException,
        is IllegalStateException,
        is IndexOutOfBoundsException,
        is NoSuchElementException -> true
        else -> false
    }

    /**
     * 1438 · 替代 runCatching（它把 Throwable 全吞）的 EPA 调用口：只捕白名单业务异常；
     * Error 与其他异常原样抛出——绝不能把 OOM 等严重故障伪装成「求解失败 NonConverged」。
     */
    fun attemptEpaPenetration(a: ConvexShape, b: ConvexShape): EpaAttempt = try {
        EpaAttempt(epaPenetration(a, b), null)
    } catch (e: RuntimeException) {
        if (isRecoverableEpaFailure(e)) EpaAttempt(null, e) else throw e
    }

    // 镜像 655/849 性能参数与容差：Gjk.kt:64 MAX_ITER=64、Gjk.kt:67 EPA_MAX_ITER=96（集中表 source=engineering）；
    // Gjk.kt:77 ZERO_NORM_SQ=1e-16 ⇒ 接触带 1e-8、Epa.kt:57 EPA_EPS_ABS=1e-9（双阈地板硬互锁细 10×）、
    // Epa.kt:84 CONTACT_DIST=1e-7（绝对入口带＝接触带×10）；源门禁逐项比对源码，防漂移。
    const val GJK_MAX_ITERATIONS = 64
    const val EPA_MAX_ITERATIONS = 96
    const val GJK_TOLERANCE_CM = 1e-8
    const val EPA_TOLERANCE_CM = 1e-9
    const val EPA_ENTRY_BAND_CM = 1e-7

    fun invalidInput(reason: String): QueryDiagnostics = QueryDiagnostics(
        status = QueryStatus.InvalidInput,
        quality = null,
        algorithm = "input-validation",
        iterations = 0,
        toleranceCm = null,
        assumptions = listOf(reason, GeometryNotes.NOT_MEASUREMENT),
    )

    /**
     * GJK 结果翻译：返回非 null 表示无结论（facts 必须为 null）。
     * 映射顺序：Unsupported（尺度比→OutOfRange）→ Degenerate → 迭代上限 NonConverged → 非有限数 Unsupported。
     */
    fun gjkFailure(gjk: GjkResult, algorithm: String): QueryDiagnostics? {
        if (gjk.status == KernelStatus.Degenerate) {
            return failure(QueryStatus.Degenerate, QueryQuality.Degenerate, algorithm, gjk.iterations,
                GJK_TOLERANCE_CM, listOf(gjk.assumption, gjk.reason ?: "退化构型"), GeometryNotes.NOT_MEASUREMENT)
        }
        if (gjk.status == KernelStatus.Unsupported) {
            val status = if (isScaleRange(gjk.reason)) QueryStatus.OutOfRange else QueryStatus.Unsupported
            return failure(status, null, algorithm, gjk.iterations, GJK_TOLERANCE_CM,
                listOf(gjk.assumption, gjk.reason ?: "输入超出支持域"), GeometryNotes.NOT_MEASUREMENT)
        }
        if (!gjk.distanceCm.isFinite() || !vec3IsFinite(gjk.witnessA) || !vec3IsFinite(gjk.witnessB)) {
            return failure(QueryStatus.Unsupported, null, algorithm, gjk.iterations, GJK_TOLERANCE_CM,
                listOf(gjk.assumption, "GJK 数值结果非有限数"), GeometryNotes.NOT_MEASUREMENT)
        }
        return null
    }

    /**
     * 点探针 GJK 翻译：点探针（零体积）会被 655 边界标记为 Degenerate——
     * 那是探针表示法，不是输入退化；输入形状自身的退化已由调用方先查 shapeBoundary。
     */
    fun pointProbeFailure(gjk: GjkResult, algorithm: String): QueryDiagnostics? = when {
        gjk.status == KernelStatus.Unsupported ->
            gjkFailure(gjk, algorithm)
        !gjk.distanceCm.isFinite() || !vec3IsFinite(gjk.witnessA) || !vec3IsFinite(gjk.witnessB) ->
            failure(QueryStatus.Unsupported, null, algorithm, gjk.iterations, GJK_TOLERANCE_CM,
                listOf(gjk.assumption, "点探针 GJK 数值结果非有限数"), GeometryNotes.NOT_MEASUREMENT)
        else -> null
    }

    /** EPA 结果翻译：返回非 null 表示无有效穿透结论。 */
    fun epaFailure(epa: EpaResult?, algorithm: String, gjk: GjkResult): QueryDiagnostics? {
        if (epa == null) {
            return failure(QueryStatus.Degenerate, QueryQuality.Degenerate, algorithm, gjk.iterations,
                EPA_TOLERANCE_CM, listOf(gjk.assumption, "EPA 未返回穿透读数"), GeometryNotes.NOT_MEASUREMENT)
        }
        if (epa.status == KernelStatus.Unsupported) {
            val status = if (isScaleRange(epa.reason)) QueryStatus.OutOfRange else QueryStatus.Unsupported
            return failure(status, null, algorithm, epa.iterations, EPA_TOLERANCE_CM,
                listOf(gjk.assumption, epa.assumption, epa.reason ?: "EPA 输入超出支持域"), GeometryNotes.NOT_MEASUREMENT)
        }
        if (epa.status == KernelStatus.Degenerate) {
            return failure(QueryStatus.Degenerate, QueryQuality.Degenerate, algorithm, epa.iterations,
                EPA_TOLERANCE_CM, listOf(gjk.assumption, epa.assumption, epa.reason ?: "EPA 退化"), GeometryNotes.NOT_MEASUREMENT)
        }
        if (!epa.depthCm.isFinite() || !vec3IsFinite(epa.normal)) {
            return failure(QueryStatus.Unsupported, null, algorithm, epa.iterations, EPA_TOLERANCE_CM,
                listOf(gjk.assumption, epa.assumption, "EPA 读数非有限数"), GeometryNotes.NOT_MEASUREMENT)
        }
        return null
    }

    /** 655 迭代到上限仍按既有公开语义给最终读数；质量降为 Approximate（不改 Success 语义）。 */
    fun qualityFor(iterations: Int, maxIterations: Int): QueryQuality =
        if (iterations >= maxIterations) QueryQuality.Approximate else QueryQuality.Exact

    /** EPA 是否给出了有效穿透体；退化/空结果均视为「无有效深度体」（接触档）。 */
    fun hasValidPenetration(epa: EpaResult?): Boolean =
        epa != null && epa.status == KernelStatus.Success &&
            epa.depthCm.isFinite() && epa.depthCm > 0.0 && vec3IsFinite(epa.normal)

    fun success(
        algorithm: String,
        iterations: Int,
        toleranceCm: Double,
        quality: QueryQuality,
        assumptions: List<String>,
    ): QueryDiagnostics = QueryDiagnostics(
        status = QueryStatus.Success,
        quality = quality,
        algorithm = algorithm,
        iterations = iterations,
        toleranceCm = toleranceCm,
        assumptions = assumptions,
    )

    private fun failure(
        status: QueryStatus,
        quality: QueryQuality?,
        algorithm: String,
        iterations: Int,
        toleranceCm: Double,
        assumptions: List<String>,
        note: String,
    ): QueryDiagnostics = QueryDiagnostics(
        status = status,
        quality = quality,
        algorithm = algorithm,
        iterations = iterations,
        toleranceCm = toleranceCm,
        assumptions = assumptions + note,
    )

    /**
     * 1423：把一次 EPA 尝试（可能抛异常）分成五态，集中翻译，调用方不得再吞异常。
     *
     * [thrown] 非空 ⇒ [EpaOutcome.ExecutionError]（保留异常类名，绝不落接触档）；
     * 否则按 [epa] 的内核状态分派：无有效穿透体／退化／不支持／有效穿透体。
     * 纯函数：同输入同输出，不触内核、不含时钟随机。
     */
    fun classify(thrown: Throwable?, epa: EpaResult?): EpaClassification = when {
        thrown != null -> EpaClassification(
            EpaOutcome.ExecutionError,
            "EPA 执行异常：${thrown.javaClass.simpleName}",
        )
        epa == null -> EpaClassification(EpaOutcome.NoValidPenetration, "EPA 未返回穿透读数")
        epa.status == KernelStatus.Unsupported -> EpaClassification(
            EpaOutcome.Unsupported,
            epa.reason ?: "EPA 输入超出支持域",
        )
        epa.status == KernelStatus.Degenerate -> EpaClassification(
            EpaOutcome.Degenerate,
            epa.reason ?: "EPA 退化",
        )
        hasValidPenetration(epa) -> EpaClassification(EpaOutcome.ValidPenetration, null)
        else -> EpaClassification(EpaOutcome.NoValidPenetration, "接触档：无有效穿透体")
    }

    /**
     * 1423：执行异常专用的失败诊断——NonConverged 且 quality=null（facts 由 result 守卫强制为 null）。
     * 与几何接触（Success + Approximate）分属不同 status，消费者据此区分数值求解失败与几何接触。
     */
    fun executionFailure(reason: String, algorithm: String, gjk: GjkResult): QueryDiagnostics =
        failure(
            QueryStatus.NonConverged, null, algorithm, gjk.iterations, EPA_TOLERANCE_CM,
            listOf(gjk.assumption, reason, GeometryNotes.NOT_MEASUREMENT),
            "EPA 求解失败，不发布几何事实",
        )

    private fun isScaleRange(reason: String?): Boolean = reason?.contains("尺度比") == true
}
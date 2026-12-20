// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十七批 · G-3 统一 SpatialQuery 契约：结果外壳与诊断模型。
//
// 核心约束（派工单 §二）：
//   ① 事实（Facts）与诊断（Diagnostics）分两个 data class，永不混装；
//   ② status 与 quality 是两个独立枚举维度，不平铺成单维枚举；
//   ③ 非 Success 一律不发布数值事实（SpatialQueryResult 构造期守卫），
//      因此「未收敛」不可能被表达成数值，「退化」不可能冒充 Success。
package com.example.zhengdao.baopu.state.geometry.query

/** 查询结论状态（独立维度一）。 */
enum class QueryStatus {
    Success,
    InvalidInput,
    Unsupported,
    Degenerate,
    NonConverged,
    OutOfRange,
}

/** 查询质量档（独立维度二）；无结论时为 null。 */
enum class QueryQuality {
    Exact,
    Approximate,
    Degenerate,
}

/**
 * EPA 求解结果分类（1423 · 917 异常语义）。
 *
 * [ValidPenetration] 之外四态互不混淆：
 * [NoValidPenetration] 是几何接触（正常无穿透体），[Degenerate] / [Unsupported] 是内核返回的
 * 无结论态，[ExecutionError] 是**执行异常**——绝不可静默退到 [NoValidPenetration] 的普通接触档。
 */
internal enum class EpaOutcome {
    ValidPenetration,
    NoValidPenetration,
    Degenerate,
    Unsupported,
    ExecutionError,
}

/**
 * EPA 判定结果（1423）：携带本态与用于诊断的细节（异常类名/原因）。
 *
 * 顶层 internal，不进公开面。执行异常在 [reason] 保留故障原因，供诊断与消费者区分
 * 「数值求解失败」与「几何接触」。
 */
internal data class EpaClassification(
    val outcome: EpaOutcome,
    val reason: String? = null,
) {
    /** 是否可作为几何接触事实发布（仅 [EpaOutcome.NoValidPenetration] 为真）。 */
    val isGeometricContact: Boolean get() = outcome == EpaOutcome.NoValidPenetration
}

/**
 * 诊断：只描述求解过程与可信度，不带任何几何事实字段。
 *
 * @param status 结论状态
 * @param quality 质量档（Success 必有；Degenerate 状态必为 Degenerate）
 * @param algorithm 算法标识（含内核归属）
 * @param iterations 内核迭代轮数（未调用内核为 0）
 * @param toleranceCm 该次求解的容差口径（cm）；仅输入校验等无容差步骤为 null
 * @param assumptions 算法假设与口径注记
 */
data class QueryDiagnostics(
    val status: QueryStatus,
    val quality: QueryQuality?,
    val algorithm: String,
    val iterations: Int,
    val toleranceCm: Double?,
    val assumptions: List<String>,
) {
    init {
        require(status != QueryStatus.Success || quality != null) { "Success 必须带质量档" }
        require(!(status == QueryStatus.Success && quality == QueryQuality.Degenerate)) {
            "退化质量不得冒充 Success"
        }
        require(status != QueryStatus.Degenerate || quality == QueryQuality.Degenerate) {
            "Degenerate 状态与质量档必须一致"
        }
        require(assumptions.isNotEmpty()) { "诊断必须带假设/口径注记" }
    }
}

/**
 * 一次空间查询的返回：事实与诊断分开存放。
 *
 * 不变式：非 Success 时 [facts] 必为 null（构造期强制），
 * 调用方据此拒绝输出结论，不需要也不允许从数值 0 猜语义。
 */
data class SpatialQueryResult<out F : Any>(
    val facts: F?,
    val diagnostics: QueryDiagnostics,
) {
    init {
        require(diagnostics.status != QueryStatus.Success || facts != null) {
            "Success 必须带事实"
        }
        require(diagnostics.status == QueryStatus.Success || facts == null) {
            "非 Success 不得发布事实/数值"
        }
    }

    /** 是否有可消费的结论（Success 且带事实）。 */
    val hasConclusion: Boolean get() = diagnostics.status == QueryStatus.Success && facts != null
}
// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百七十八批 · 791 §六 #2「模型端失败无退避重试」的 harness 缺口实现。
//
// 现状（基线 e00a0179d 实测）：FailurePolicy 已有退避重试接线（RunEngine.kt 失败分支
// 消费 FailureAction.Retry → sleep(delayMs) → reuseStep 重跑同一步）。缺的不是「从零加
// 重试」，而是三件可核的事：
//   ① 阈值真相源散在 FailurePolicyConfig 的字面量里（500/8_000/2），不在 kernel（H4）；
//   ② 没有「可放弃」的显式结论——旧口径重试花完直接 Abort，没说清「已试几次、为何放弃」；
//   ③ 没有可关闭开关与读数（H1）。
//
// 本文件是 #2 的**纯判据层**：次数/间隔/可放弃三件全在这里，阈值一律委托
// [BaopuKernel.Harness]，引擎与策略表只委托、不自带字面量。零 Android/IO，JVM 直测。
package com.example.zhengdao.baopu.harness

import com.example.zhengdao.baopu.kernel.BaopuKernel

/** 退避重试的预算（次数/间隔/封顶），唯一默认来自 kernel（H4）。 */
internal data class RetrySpec(
    val maxAttempts: Int,
    val baseMs: Long,
    val maxMs: Long,
)

/** 一次失败处置的结论。 */
internal sealed class RetryVerdict {
    /** 再试一次：[attempt] = 这是第几次失败（1-based），[delayMs] = 退避等待。 */
    data class Retry(val delayMs: Long, val attempt: Int) : RetryVerdict()

    /** 可放弃：试满 [attempts] 次仍未成功，附人话理由（不再是沉默 Abort）。 */
    data class GiveUp(val attempts: Int, val reason: String) : RetryVerdict()

    /** 开关关闭 ⇒ 走接线前的旧处置（不做 harness 退避）。 */
    data object Disabled : RetryVerdict()
}

/** #2 退避重试纯判据（次数/间隔/可放弃）。 */
internal object ModelRetry {

    /** 预算真相源：三条阈值全部读 kernel，本文件不写字面量（F3/V3 盯这一条）。 */
    val DEFAULT: RetrySpec = RetrySpec(
        maxAttempts = BaopuKernel.Harness.RETRY_MAX_ATTEMPTS,
        baseMs = BaopuKernel.Harness.RETRY_BASE_MS,
        maxMs = BaopuKernel.Harness.RETRY_MAX_MS,
    )

    /**
     * 第 [attempt] 次失败的退避毫秒：base × 2^(attempt-1)，封顶 [spec.maxMs]，非负。
     * attempt 被压到 [1, maxAttempts]，负数/0 按第 1 次算（与 FailurePolicy.backoffMs 同口径）。
     */
    fun backoffMs(attempt: Int, spec: RetrySpec = DEFAULT): Long {
        val n = attempt.coerceIn(1, spec.maxAttempts.coerceAtLeast(1))
        var ms = spec.baseMs.coerceAtLeast(0L)
        repeat(n - 1) { ms = (ms * 2).coerceAtMost(spec.maxMs.coerceAtLeast(0L)) }
        return ms.coerceIn(0L, spec.maxMs.coerceAtLeast(0L))
    }

    /**
     * 这一该不该再试（唯一判据）。
     *
     * @param attempt 本步连续第几次失败（1-based；≤0 按 1 算）
     * @param enabled 开关（false ⇒ [RetryVerdict.Disabled]，走旧处置）
     */
    fun decide(
        attempt: Int,
        enabled: Boolean = HarnessSwitches.MODEL_RETRY_ENABLED_DEFAULT,
        spec: RetrySpec = DEFAULT,
    ): RetryVerdict {
        if (!enabled) return RetryVerdict.Disabled
        val n = attempt.coerceAtLeast(1)
        return if (n <= spec.maxAttempts) {
            RetryVerdict.Retry(backoffMs(n, spec), n)
        } else {
            RetryVerdict.GiveUp(
                attempts = spec.maxAttempts,
                reason = "模型端连续失败 $n 次，已用满 $spec.maxAttempts 次退避重试，放弃本步：先换通道或人工介入",
            )
        }
    }

    /** GiveUp 的人话（进 notice/日志；不暴露内部词）。 */
    fun notice(v: RetryVerdict): String? = when (v) {
        is RetryVerdict.Retry -> "网络不稳，${v.delayMs}ms 后再试一次（第 ${v.attempt} 次）"
        is RetryVerdict.GiveUp -> v.reason
        RetryVerdict.Disabled -> null
    }

    /** 稳定标签（trace 的 decision 列按它筛）。 */
    fun label(v: RetryVerdict): String = when (v) {
        is RetryVerdict.Retry -> "RETRY#${v.attempt}"
        is RetryVerdict.GiveUp -> "GIVE_UP"
        RetryVerdict.Disabled -> "DISABLED"
    }
}

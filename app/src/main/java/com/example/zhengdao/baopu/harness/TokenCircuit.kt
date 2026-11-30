// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百七十八批 · 791 §六 #3「无 token 口径运行熔断」的 harness 缺口实现。
//
// 现状（基线 e00a0179d 实测）：RunEngine.runTokens 只做段复盘日志累加，
// `usage?.let { (promptTokens ?: 0) + (completionTokens ?: 0) }` —— 拿不到按 0 算，
// 且**从不拦**。按 H5「缺参 ⇒ absent(reason)，不许假装 0」，本文件立两件事：
//   ① TokenReading 两格形状：Present(拿到数) / Absent(reason)（缺参数带理由）；
//   ② 熔断判据「先读数后阈值」：Absent 绝不按 0 放行，给「读数缺失」结论让人决定。
//
// 阈值委托 [BaopuKernel.Harness.TOKEN_CIRCUIT_LIMIT]（H4）。零 Android/IO，JVM 直测。
package com.example.zhengdao.baopu.harness

import com.example.zhengdao.baopu.kernel.BaopuKernel

/**
 * 一次 token 读数的两格形状（仿 WorkMode.ModeVerdict：有数给 Present，没数给 Absent）。
 *
 * 关键纪律：[Absent] 必须带理由，且**永不**被当成 0 token 参与阈值比较——
 * 「拿不到」与「用了 0」是两件事，混同会让熔断在缺数时静默放行（F4 红例）。
 */
internal sealed class TokenReading {
    abstract val tokens: Long

    /** 拿到了读数（prompt+completion 之和；任一字段缺按另一字段，都是真读数）。 */
    data class Present(override val tokens: Long) : TokenReading()

    /** 没拿到任何读数；[reason] 点名缺在哪。 */
    data class Absent(val reason: String) : TokenReading() {
        init {
            require(reason.isNotBlank()) { "absent 必须带理由（缺 token 读数不许静默当 0）" }
        }

        override val tokens: Long get() = 0L // 仅为满足抽象签名；判据侧禁止读它（见 CircuitVerdict）
    }
}

/** 熔断结论。 */
internal sealed interface CircuitVerdict {
    /** 读数在阈值以下（或开关关），继续跑。 */
    data object Continue : CircuitVerdict

    /** 已达/超阈值 ⇒ 停。 */
    data class Tripped(val tokens: Long, val limit: Long) : CircuitVerdict

    /** 读数缺失 ⇒ 不判「没超」，给缺参结论（H5）。 */
    data class Absent(val reason: String) : CircuitVerdict

    /** 开关关闭 ⇒ 旧行为（只记账不拦）。 */
    data object Disabled : CircuitVerdict
}

/** #3 token 口径熔断纯判据（先读数后阈值）。 */
internal object TokenCircuit {

    /** 熔断线真相源在 kernel（H4）。 */
    val LIMIT: Long get() = BaopuKernel.Harness.TOKEN_CIRCUIT_LIMIT

    /**
     * 把两侧读数收成一个 [TokenReading]。
     *
     * 口径：两侧都有 ⇒ Present(和)；只有一侧 ⇒ Present(有的那侧)（这是真读数，不是编的）；
     * 两侧都 null ⇒ [TokenReading.Absent]（H5——绝不返回 Present(0)）。
     */
    fun read(promptTokens: Long?, completionTokens: Long?): TokenReading = when {
        promptTokens != null && completionTokens != null -> TokenReading.Present(promptTokens + completionTokens)
        promptTokens != null -> TokenReading.Present(promptTokens)
        completionTokens != null -> TokenReading.Present(completionTokens)
        else -> TokenReading.Absent("本轮模型没回 usage（prompt/completion token 两侧都缺）")
    }

    /**
     * 先读数后阈值（唯一判据）。
     *
     * @param reading 本轮累计读数（由 [read] 或调用方按同口径构造）
     * @param enabled 开关（false ⇒ [CircuitVerdict.Disabled]）
     * @param limit 熔断线（默认 kernel）
     */
    fun check(
        reading: TokenReading,
        enabled: Boolean = HarnessSwitches.TOKEN_CIRCUIT_ENABLED_DEFAULT,
        limit: Long = LIMIT,
    ): CircuitVerdict = when {
        !enabled -> CircuitVerdict.Disabled
        reading is TokenReading.Absent -> CircuitVerdict.Absent(reading.reason)
        reading.tokens >= limit.coerceAtLeast(0L) -> CircuitVerdict.Tripped(reading.tokens, limit)
        else -> CircuitVerdict.Continue
    }

    /** 结论 → 人话（进 notice/日志）。 */
    fun notice(v: CircuitVerdict): String? = when (v) {
        CircuitVerdict.Continue, CircuitVerdict.Disabled -> null
        is CircuitVerdict.Tripped -> "本轮累计 ${v.tokens} token 达到熔断线 ${v.limit}，先停下换条路（避免无预算烧钱）"
        is CircuitVerdict.Absent -> "token 读数缺失：${v.reason}——未判是否超限，请先确认读数来源"
    }

    /** 稳定标签（trace 用）。 */
    fun label(v: CircuitVerdict): String = when (v) {
        CircuitVerdict.Continue -> "TOKEN_OK"
        CircuitVerdict.Disabled -> "TOKEN_DISABLED"
        is CircuitVerdict.Tripped -> "TOKEN_TRIPPED"
        is CircuitVerdict.Absent -> "TOKEN_ABSENT"
    }
}

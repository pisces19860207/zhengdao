// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百七十八批 · 791 §六 #9「时间等环境基线未进 prompt」的 harness 缺口实现。
//
// 现状（基线 e00a0179d 实测）：ContextAssembler 有 nowMillis 参数但只用于记忆分层，
// 没有任何一行「现在几点/今天日期/工作区/模型」进 prompt ⇒ 模型对「当前环境」没基线。
//
// 本文件立纯函数：把环境基线渲染成**一行 ≤N 字**（N 在 kernel，H4），
// 字段缺一就少一段、不编；开关关 ⇒ 空行（逐字节等于接线前）。零 Android/IO。
package com.example.zhengdao.baopu.harness

import com.example.zhengdao.baopu.kernel.BaopuKernel

/** 渲染环境基线所需的读数（引擎每轮算好喂进来，判据不摸时钟/Context）。 */
internal data class EnvBaselineInput(
    /** 当前时刻（毫秒）；<=0 表示拿不到 ⇒ 不写「时间」段（H5：不编时间）。 */
    val nowMillis: Long,
    val workspacePath: String? = null,
    val model: String? = null,
    val providerId: String? = null,
)

/** #9 环境基线进 prompt（≤N 字，纯渲染）。 */
internal object EnvBaseline {

    /** 单条上限，真相源在 kernel。 */
    val MAX_CHARS: Int get() = BaopuKernel.Harness.ENV_BASELINE_MAX_CHARS

    /**
     * 渲染一行环境基线。
     *
     * 口径：
     *   - nowMillis <= 0 ⇒ 不写时间（不编）；
     *   - 每段用「｜」分隔，整条截断到 [MAX_CHARS]（截断不硬塞省略号，避免超长）；
     *   - 开关关或四项全缺 ⇒ 返回 null（调用侧不拼这一行，逐字节等于接线前）。
     *
     * 时间只到「YYYY-MM-DD HH:mm」（纯 java.time，无 Android）；
     * 这里用 kotlin 侧可 JVM 直测的格式，注入时钟由调用方给 nowMillis。
     */
    fun render(
        input: EnvBaselineInput,
        enabled: Boolean = HarnessSwitches.ENV_BASELINE_ENABLED_DEFAULT,
        maxChars: Int = MAX_CHARS,
    ): String? {
        if (!enabled) return null
        val parts = mutableListOf<String>()
        if (input.nowMillis > 0L) {
            val fmt = java.time.Instant.ofEpochMilli(input.nowMillis)
                .atZone(java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            parts += "时间 $fmt"
        }
        input.workspacePath?.takeIf { it.isNotBlank() }?.let { parts += "工作区 $it" }
        input.model?.takeIf { it.isNotBlank() }?.let { parts += "模型 $it" }
        input.providerId?.takeIf { it.isNotBlank() }?.let { parts += "通道 $it" }
        if (parts.isEmpty()) return null
        val line = "【环境基线】" + parts.joinToString("｜")
        return if (line.length <= maxChars) line else line.take(maxChars.coerceAtLeast(0))
    }
}

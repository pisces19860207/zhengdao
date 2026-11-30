// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百七十八批 · 791 §六 #13「追加面 token 级统一仲裁未实现」的 harness 缺口实现。
//
// 现状（基线 e00a0179d 实测）：RunEngine 的 `extraNotes = extraNotes + 九路 drain()`
// 只是简单拼接，各源自有上限（影响≤40 字、调解器≤60 字）但**合计没有统一预算**，
// 九路全命中时能撑爆追加面。
//
// 本文件立纯函数：token 级统一仲裁——先给每路读数（tokensOf），按「谁多谁让」：
// 预算内全留；超了就让位（按优先级从低到高丢，同级按 token 大的先丢）。
// 纪律（H5）：tokensOf 拿不到 ⇒ absent(reason)，**不按 0 放行**（0 会假装不占预算、
// 反而把别的挤掉）——缺读数时如实报「没仲裁，缺 tokensOf」。
// 预算 [BaopuKernel.Harness.APPEND_TOKEN_BUDGET] 在 kernel（H4）。零 Android/IO。
package com.example.zhengdao.baopu.harness

import com.example.zhengdao.baopu.kernel.BaopuKernel

/** 一路追加注（名字用于人话与稳定排序；优先级数值越大越护）。 */
internal data class AppendNote(val name: String, val text: String, val priority: Int = 0)

/** 仲裁结果。 */
internal data class ArbitrationResult(
    /** 留下的注（保持原顺序）。 */
    val kept: List<String>,
    /** 让位的注（名字，进日志）。 */
    val yielded: List<String>,
    /** 已用 token（估）。 */
    val usedTokens: Int,
    /** 结论标签。 */
    val verdict: String,
)

/** #13 追加面 token 级统一仲裁（谁多谁让）。 */
internal object AppendArbiter {

    /** 预算真相源在 kernel。 */
    val BUDGET: Int get() = BaopuKernel.Harness.APPEND_TOKEN_BUDGET

    /**
     * token 读数封装：缺读数 ⇒ null，调用方据此走 [arbitrateAbsent]，不许当 0。
     * （这里不自己猜 token——系统唯一尺子是 TokenEstimator，由调用方注入 tokensOf。）
     */
    fun tokensOfOrNull(tokensOf: ((String) -> Int)?, text: String): Int? = tokensOf?.invoke(text)

    /**
     * 统一仲裁（唯一判据）。
     *
     * @param notes 九路注（调用方按既有顺序给）
     * @param tokensOf token 尺子；null 或任一返回 null ⇒ 走缺参分支
     * @param budget 预算（默认 kernel）
     * @param enabled 开关（false ⇒ 全留，逐字节等于接线前）
     */
    fun arbitrate(
        notes: List<AppendNote>,
        tokensOf: ((String) -> Int)?,
        enabled: Boolean = HarnessSwitches.APPEND_ARBITRATION_ENABLED_DEFAULT,
        budget: Int = BUDGET,
    ): ArbitrationResult {
        if (!enabled) {
            return ArbitrationResult(notes.map { it.text }, emptyList(), 0, "DISABLED")
        }
        // H5：尺子缺失或读数缺失 ⇒ absent，不按 0 放行。
        if (tokensOf == null || notes.any { tokensOf(it.text) < 0 }) {
            return arbitrateAbsent(notes)
        }
        val cost = notes.map { tokensOf(it.text).coerceAtLeast(0) }
        val total = cost.sum()
        if (total <= budget) {
            return ArbitrationResult(notes.map { it.text }, emptyList(), total, "WITHIN_BUDGET")
        }
        // 谁多谁让：按（优先级低 → token 大 → 原名）排序逐个丢，直到回到预算内。
        val order = notes.indices.sortedWith(
            compareBy<Int> { notes[it].priority }.thenByDescending { cost[it] }.thenBy { notes[it].name },
        )
        var used = total
        val yielded = LinkedHashSet<Int>()
        for (i in order) {
            if (used <= budget) break
            yielded += i
            used -= cost[i]
        }
        val kept = notes.mapIndexed { i, n -> i to n }
            .filter { (i, _) -> i !in yielded }
            .map { (_, n) -> n.text }
        return ArbitrationResult(kept, yielded.map { notes[it].name }, used, "ARBITRATED")
    }

    /** 缺 token 读数 ⇒ 全留 + 明确标签（绝不假装 0、绝不悄悄丢注）。 */
    fun arbitrateAbsent(notes: List<AppendNote>): ArbitrationResult =
        ArbitrationResult(
            kept = notes.map { it.text },
            yielded = emptyList(),
            usedTokens = -1,
            reasonLabel(),
        )

    private fun reasonLabel(): String = "ABSENT_MISSING_TOKENS_OF（缺 token 尺子，未仲裁，不按 0 放行）"
}

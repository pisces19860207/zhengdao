// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百七十八批 · 791 §六 #15「无显式收工协议」的 harness 缺口实现。
//
// 现状（基线 e00a0179d 实测）：RunEngine Text 分支只要模型给了文本就无条件
// settle(DONE, "Done")——没有「done 判定器」，也不要求证据。H3 明令：
// done 判定必须要求证据，无证据 ⇒ 不 done 并说明缺什么。
//
// 本文件立**唯一**的 done 判定器：输入三类证据（验收结论行 / 本轮回答 /
// 收工验收裁决），输出 Done / NotDone(reason 列出缺什么) / Disabled。
// 纪律：纯函数、零 Android/IO、JVM 直测；不重算任何验收，只消费既有读数。
// 阈值 [BaopuKernel.Harness.DONE_MIN_EVIDENCE] 在 kernel。
package com.example.zhengdao.baopu.harness

import com.example.zhengdao.baopu.kernel.BaopuKernel

/** done 判定的证据读数（引擎把既有状态喂进来，判据只消费不改）。 */
internal data class DoneEvidence(
    /** 验收结论行（`_roundVerifyLine`）是否已在上一环产出（非空即算一条）。 */
    val hasVerifyLine: Boolean,
    /** 本轮回答正文是否非空。 */
    val hasAnswer: Boolean,
    /** #14 验收裁决是否放行（tier != RED 且没被拦）。 */
    val acceptancePassed: Boolean,
)

/** done 判定结论。 */
internal sealed interface DoneVerdict {
    /** 满足证据要求 ⇒ 可以 settle(DONE)。 */
    data object Done : DoneVerdict

    /** 证据不足 ⇒ 不 done，[missing] 逐条列缺什么（H3）。 */
    data class NotDone(val missing: List<String>) : DoneVerdict

    /** 开关关闭 ⇒ 走旧行为（无条件 done），供对照实验。 */
    data object Disabled : DoneVerdict
}

/** #15 显式收工判定器（done 需证据）。 */
internal object DoneJudge {

    /** 证据条数线，真相源在 kernel。 */
    val MIN_EVIDENCE: Int get() = BaopuKernel.Harness.DONE_MIN_EVIDENCE

    /**
     * 唯一判据：数证据、列缺口、下结论。
     *
     * 规则（有验收行才算「验过」）：
     *   - 验收被拦（acceptancePassed=false）⇒ 必 NotDone，缺口点名「验收红未解除」；
     *   - 否则按 [hasVerifyLine] / [hasAnswer] / [acceptancePassed] 三条数证据，
     *     达到 [MIN_EVIDENCE] 且至少含一条「实打实」证据（验收行或回答）⇒ Done；
     *   - 一条都没有 ⇒ NotDone 且 [missing] 列全三条缺什么。
     */
    fun judge(
        e: DoneEvidence,
        enabled: Boolean = HarnessSwitches.DONE_EVIDENCE_ENABLED_DEFAULT,
        minEvidence: Int = MIN_EVIDENCE,
    ): DoneVerdict {
        if (!enabled) return DoneVerdict.Disabled
        val missing = mutableListOf<String>()
        if (!e.hasVerifyLine) missing += "缺验收结论行（本轮没有可核对的验收结果）"
        if (!e.hasAnswer) missing += "缺本轮回答正文"
        if (!e.acceptancePassed) missing += "缺验收放行（三层验收有红档未解除）"
        val solid = e.hasVerifyLine || e.hasAnswer
        val count = listOf(e.hasVerifyLine, e.hasAnswer, e.acceptancePassed).count { it }
        return if (solid && count >= minEvidence.coerceAtLeast(1) && e.acceptancePassed) {
            DoneVerdict.Done
        } else {
            DoneVerdict.NotDone(missing.ifEmpty { listOf("缺达到 $minEvidence 条的有效证据") })
        }
    }

    /** NotDone 的人话（进 notice/日志）。 */
    fun notice(v: DoneVerdict): String? = when (v) {
        DoneVerdict.Done, DoneVerdict.Disabled -> null
        is DoneVerdict.NotDone -> "本轮还不能算完成：${v.missing.joinToString("；")}"
    }
}

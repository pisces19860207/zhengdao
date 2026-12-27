// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百九十八批 · 御批成功回执闸（P1，1472 后续缺口）：
// 权威账返回成功回执才放行后续学习/UI 进度；失败保留原卡与输入并给用户可见原因，允许重试。
// 纯逻辑、零 Compose/零 IO，依赖以函数参数注入，供普通御案与冲突御案两条入口共用并由 JVM 失败注入单测直驱。
package com.example.zhengdao.ui.baopu

import com.example.zhengdao.baopu.DecisionRecord
import com.example.zhengdao.baopu.agent.RoyalDecision
import com.example.zhengdao.baopu.agent.RoyalVerdict
import com.example.zhengdao.baopu.inspect.OpinionConflict

/**
 * 御批成功回执：权威账返回成功行/208 行才发 [CONFIRMED]，否则带用户可见原因。
 *
 * 失败时原卡与输入原样保留，用户可直接再点一次重试；不推进 UI 进度、不触发学习。
 */
internal data class RoyalVerdictReceipt(val confirmed: Boolean, val reason: String = "") {
    companion object {
        val CONFIRMED = RoyalVerdictReceipt(true)

        fun failed(reason: String?): RoyalVerdictReceipt = RoyalVerdictReceipt(
            confirmed = false,
            reason = "御批没记上，原卡与选择已保留，请再点一次" +
                (reason?.takeIf { it.isNotBlank() }?.let { "（$it）" } ?: ""),
        )
    }
}

/**
 * 两条御批入口的成功回执闸（1498）：返回值决定后续，失败不触发学习/UI 进度。
 *
 * · 普通御案由 `RoyalDecisionLedger.record` 给回执，成功后才 `onLearned`＋`onAdvance`；
 * · 冲突御案由 `ConflictRoyalWiring.record` 给回执，成功后才 `onAdvance`（`onPicked`）。
 *
 * 学习层没有独立消费未落权威账裁定的入口，恢复后重试只成功消费一次。
 */
internal object RoyalVerdictGate {
    fun ordinary(
        opinionId: String,
        verdict: RoyalVerdict,
        record: (String, RoyalVerdict) -> RoyalDecision?,
        onLearned: (RoyalVerdict) -> Unit,
        onAdvance: () -> Unit,
        failureReason: () -> String? = { null },
    ): RoyalVerdictReceipt {
        if (record(opinionId, verdict) == null) return RoyalVerdictReceipt.failed(failureReason())
        onLearned(verdict)
        onAdvance()
        return RoyalVerdictReceipt.CONFIRMED
    }

    fun conflict(
        conflict: OpinionConflict,
        verdict: RoyalVerdict,
        record: (OpinionConflict, RoyalVerdict) -> DecisionRecord?,
        onAdvance: () -> Unit,
        failureReason: () -> String? = { null },
    ): RoyalVerdictReceipt {
        if (record(conflict, verdict) == null) return RoyalVerdictReceipt.failed(failureReason())
        onAdvance()
        return RoyalVerdictReceipt.CONFIRMED
    }
}

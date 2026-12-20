// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 上浮门槛与决策中心通道。
//
// 入口纪律（用户 2026-11-21）：默认零新增入口、后台跑；只在「治理中心（只读详情）· 决策中心
// （需人拍板）· 错误卡」上浮。五条门槛（段A 评前两条，段C 评后三条）：
//   · CONFLICT 未消解 ≥ 1 条          —— 段A
//   · UNKNOWN 占比 > 阈值（默认 20%）  —— 段A
//   · 左右相任一否决 / 预算超限 / 连续 5 次全批 —— 段C（由双审/人批账现算后传入 tally）
//
// 决策中心不另造卡面：未消解冲突拟成 537 冲突组既有形态，经既有通道落 .conflicts.jsonl；
// 裁定落 御批.jsonl（RoyalDecisionLedger）后自动算出「已消解」，只批/只驳算消解，搁置不算。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.baopu.agent.OpinionConflicts
import com.example.zhengdao.baopu.agent.OpinionWiring
import com.example.zhengdao.baopu.agent.RoyalDecision
import com.example.zhengdao.baopu.agent.RoyalDecisionLedger
import com.example.zhengdao.baopu.agent.RoyalVerdict
import com.example.zhengdao.baopu.inspect.OpinionConflict
import com.example.zhengdao.baopu.inspect.OpinionConflictSide
import com.example.zhengdao.baopu.inspect.Severity
import com.example.zhengdao.baopu.inspect.Source
import java.io.File

/** 上浮门槛登记表（五条全在这；segment 标明哪一段开判）。 */
internal enum class EscalationThreshold(val cn: String, val segment: String) {
    CONFLICT_UNRESOLVED("CONFLICT 未消解 ≥1 条", "段A"),
    UNKNOWN_OVER_RATIO("UNKNOWN 占比 > 20%", "段A"),
    DUAL_VETO("左右相任一否决", "段C"),
    BUDGET_EXCEEDED("预算超限（token/时延）", "段C"),
    FIVE_APPROVALS("连续 5 次全批", "段C"),
}

/** 门槛计数快照（由账本现算，不存第二份）。 */
internal data class LoopTally(
    val unresolvedConflicts: Int,
    val candidatesTotal: Int,
    val candidatesUnknown: Int,
    val dualVeto: Boolean = false,
    val budgetExceeded: Boolean = false,
    val consecutiveFullApprovals: Int = 0,
)

/** 上浮判定与决策中心通道（只读账本，只往既有 .conflicts.jsonl 追加）。 */
internal object LoopEscalation {

    /** UNKNOWN 占比门槛：严格大于 20%（等于 20% 不上浮）。 */
    const val UNKNOWN_RATIO_LIMIT: Double = 0.20

    fun unknownRatio(tally: LoopTally): Double =
        if (tally.candidatesTotal <= 0) 0.0 else tally.candidatesUnknown.toDouble() / tally.candidatesTotal

    /** 五条门槛一起评（阈值可被段C 人批后的生效参数替换；无问题返回空表＝不弹卡）。 */
    fun evaluate(tally: LoopTally, unknownLimit: Double = UNKNOWN_RATIO_LIMIT): List<EscalationThreshold> {
        val out = ArrayList<EscalationThreshold>(5)
        if (tally.unresolvedConflicts >= 1) out += EscalationThreshold.CONFLICT_UNRESOLVED
        if (tally.candidatesTotal > 0 && unknownRatio(tally) > unknownLimit) {
            out += EscalationThreshold.UNKNOWN_OVER_RATIO
        }
        if (tally.dualVeto) out += EscalationThreshold.DUAL_VETO
        if (tally.budgetExceeded) out += EscalationThreshold.BUDGET_EXCEEDED
        if (tally.consecutiveFullApprovals >= 5) out += EscalationThreshold.FIVE_APPROVALS
        return out
    }

    /** 本账冲突拟成 537 冲突组既有形态（id 稳定，御批账按它压制/消解）。 */
    fun opinionConflictOf(conflict: ConflictRecord): OpinionConflict = OpinionConflict(
        eventKey = "loop:" + conflict.id,
        a = OpinionConflictSide("旧状态", Severity.MAJOR, Source.AUDIT),
        b = OpinionConflictSide("新状态", Severity.MAJOR, Source.PATROL),
        at = conflict.time.transactionTimeMs,
        evidence = (conflict.beforeEvidence + conflict.nowEvidence).map { it.locator() } + "loop:" + conflict.id,
    )

    /** 御批账里永久裁定（批/驳）过的卡键；搁置只压到次日，不算消解。 */
    fun adjudicatedKeys(decisions: List<RoyalDecision>): Set<String> =
        decisions.filter { it.verdict == RoyalVerdict.APPROVE || it.verdict == RoyalVerdict.REJECT }
            .map { it.cardKey }.toSet()

    /** 未消解 = CONFLICT 且未标记 resolved 且御批账里没有批/驳记录。 */
    fun unresolved(conflicts: List<ConflictRecord>, decisions: List<RoyalDecision>): List<ConflictRecord> {
        val decided = adjudicatedKeys(decisions)
        return conflicts.filter {
            it.verdict == ConflictVerdict.CONFLICT && !it.resolved && opinionConflictOf(it).id !in decided
        }
    }

    /**
     * 未消解冲突 ≥1 ⇒ 经 537 既有通道进决策中心「御案·冲突组」；只补冲突账里还没有的。
     * 返回本次真正写入条数（无未消解 / 已都在文件里 / 冲突组未装配 ⇒ 0）。
     */
    fun surfaceUnresolved(
        unresolved: List<ConflictRecord>,
        productsDir: File,
        nowMs: Long,
        write: (List<OpinionConflict>, Long) -> Int = { list, at -> OpinionWiring.recordConflicts(list, at) },
    ): Int {
        if (unresolved.isEmpty()) return 0
        val existing = OpinionConflicts.readAll(productsDir).map { it.id }.toSet()
        val todo = unresolved.map { opinionConflictOf(it).copy(at = nowMs) }.filter { it.id !in existing }
        if (todo.isEmpty()) return 0
        return write(todo, nowMs)
    }

    /** 现读账本算门槛计数（治理中心只读块与收工结算共用）。 */
    fun tallyOf(ledger: LoopLedger, decisions: List<RoyalDecision> = RoyalDecisionLedger.replay()): LoopTally {
        val unresolvedCount = unresolved(ledger.conflicts(), decisions).size
        val records = ledger.records()
        return LoopTally(
            unresolvedConflicts = unresolvedCount,
            candidatesTotal = records.size,
            candidatesUnknown = records.count { it.status == LoopStatus.UNKNOWN },
        )
    }
}
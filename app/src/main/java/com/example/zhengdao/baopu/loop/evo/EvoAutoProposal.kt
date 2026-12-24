// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批 · 776 自动提案生成（生产链）：
// 真实触发（LoopService.settle 现算的 UNKNOWN 占比越生效阈值）＋真实 786 改前/改后判分报告
// ＋真实 UNKNOWN 记录作反例 ⇒ 一档一件的 EvoProposal → 左右相双审 → EvoService.submit。
// 边界：只产 PENDING_HUMAN，绝不代人批准；人批只能由界面上的真人点击完成。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.loop.EscalationThreshold
import com.example.zhengdao.baopu.loop.LoopEscalation
import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.loop.LoopStatus
import com.example.zhengdao.baopu.loop.LoopTally
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

internal data class EvoAutoResult(
    val proposalId: String?,
    val status: EvoProposalStatus?,
    val reason: String,
)

internal object EvoAutoProposal {

    /** 786 grade.py 判分报告落点（与四本账同目录，改前/改后各一份，缺一不生成）。 */
    const val BASELINE_REPORT = "786改前.json"
    const val CANDIDATE_REPORT = "786改后.json"

    /**
     * 真实触发 → EvoProposal 的唯一生产入口。
     * 无任何 786 报告、无真实 UNKNOWN 记录、无上浮触发时一律返回 null（零写盘、不造数据）。
     */
    fun consider(
        wsRoot: File,
        tally: LoopTally,
        reasons: List<EscalationThreshold>,
        nowMs: Long,
    ): EvoAutoResult? {
        if (EscalationThreshold.UNKNOWN_OVER_RATIO !in reasons) return null
        val dir = EvoLedger(wsRoot).dir
        val baseline = Narrative786Score.parseReportFile(File(dir, BASELINE_REPORT)) ?: return null
        val candidate = Narrative786Score.parseReportFile(File(dir, CANDIDATE_REPORT)) ?: return null
        val proof = EvoEvalProof(baseline, candidate)
        val ledger = EvoLedger(wsRoot)
        val current = ledger.effectiveValue(EvoParamKey.UNKNOWN_RATIO_LIMIT)
        val spec = EvoParamRegistry.spec(EvoParamKey.UNKNOWN_RATIO_LIMIT)
        val fromGrade = spec.ladder.indexOfFirst { abs(it - current) < 1e-9 }
        if (fromGrade < 0) return null
        val toGrade = fromGrade + 1
        if (toGrade !in spec.ladder.indices) return null

        val realUnknown = LoopLedger(wsRoot).records().filter { it.status == LoopStatus.UNKNOWN }
        if (realUnknown.isEmpty()) return null
        val ratio = LoopEscalation.unknownRatio(tally)
        val observed = "真账 UNKNOWN 占比 $ratio > 生效阈值 ${EvoParamRegistry.format(current)}"
        val ce = realUnknown.take(3).map { r ->
            EvoCounterexample("loop-rec:${r.id}", "${r.subject}.${r.predicate} = ${r.value}", observed)
        }
        val id = "auto:unknown:$fromGrade->$toGrade:" +
            Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()
        val proposal = EvoProposal(
            id = id,
            changes = listOf(ParamChange(EvoParamKey.UNKNOWN_RATIO_LIMIT, fromGrade, toGrade)),
            counterexamples = ce,
            evaluation = proof,
        )
        val checked = proposal.counterexamples.map { it.id }
        // 左相查硬闸与 786 判分；右相逐条查反例确为真实 UNKNOWN 记录。任一不通过即 VETO。
        val left = if (EvoGuard.violations(proposal).isEmpty() && EvoEvalGate.passed(proof)) {
            ChancellorVote.APPROVE
        } else {
            ChancellorVote.VETO
        }
        val knownIds = realUnknown.map { "loop-rec:${it.id}" }.toSet()
        val right = if (checked.containsAll(proposal.counterexamples.map { it.id }) &&
            proposal.counterexamples.all { it.id in knownIds }
        ) {
            ChancellorVote.APPROVE
        } else {
            ChancellorVote.VETO
        }
        val submitted = EvoService.submit(wsRoot, proposal, left, right, checked, nowMs)
        return EvoAutoResult(id, submitted.status, submitted.review?.cn ?: "未进双审")
    }
}

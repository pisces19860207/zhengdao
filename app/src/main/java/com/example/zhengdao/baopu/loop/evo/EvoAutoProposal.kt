// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批 · 776 自动提案生成（生产链）＋同批返修：
// 真实触发（LoopService.settle 现算的 UNKNOWN 占比越生效阈值）＋ 786 真 grader 的改前/改后报告
// （经 tools/evo-eval-report.py 落盘并带收据：真值 SHA／当前档位／新鲜度）＋真账 UNKNOWN 反例
// ⇒ 一档一件的 EvoProposal → 独立左右相双审 → EvoService.submit。
// 边界：只产 PENDING_HUMAN，绝不代人批准；人批只能由界面上的真人点击完成。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.loop.EscalationThreshold
import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.loop.LoopStatus
import com.example.zhengdao.baopu.loop.LoopTally
import java.io.File
import kotlin.math.abs

internal data class EvoAutoResult(
    val proposalId: String?,
    val status: EvoProposalStatus?,
    val reason: String,
)

internal object EvoAutoProposal {

    /** 786 三件套的落点/名字唯一真源在 [EvoEvalContract]；这里转出常量兼容既有引用。 */
    const val BASELINE_REPORT = EvoEvalContract.BASELINE_REPORT
    const val CANDIDATE_REPORT = EvoEvalContract.CANDIDATE_REPORT

    /**
     * 真实触发 → EvoProposal 的唯一生产入口。
     * 无收据、无报告、无真实 UNKNOWN 记录、无上浮触发时一律返回 null（零写盘、不造数据）。
     */
    fun consider(
        wsRoot: File,
        tally: LoopTally,
        reasons: List<EscalationThreshold>,
        nowMs: Long,
    ): EvoAutoResult? {
        return synchronized(EvoApprovalMutex.lock) {
            if (EscalationThreshold.UNKNOWN_OVER_RATIO !in reasons) return null
            val ledger = EvoLedger(wsRoot)
            val current = ledger.effectiveValue(EvoParamKey.UNKNOWN_RATIO_LIMIT)
            val spec = EvoParamRegistry.spec(EvoParamKey.UNKNOWN_RATIO_LIMIT)
            val fromGrade = spec.ladder.indexOfFirst { abs(it - current) < 1e-9 }
            val toGrade = fromGrade + 1
            if (fromGrade < 0 || toGrade !in spec.ladder.indices) return null
            // 1509 三态：SHA 链/门槛不合法 ⇒ 无结论不产提案；无改善 ⇒ 零提案；
            // 有实际改善进双审；有退步仍交左相 VETO 留审计（不进人批、不生效）。
            // 严格口 verify 是 1469/1508 的既有调用契约：只有 ACTUAL_IMPROVEMENT 才非空；
            // 仅在被拒时才再读一次详细结论，区分「无改善零提案」与「退步 VETO 留痕」。
            val strict = EvoEvalContract.verify(ledger, EvoParamKey.UNKNOWN_RATIO_LIMIT, current, nowMs)
            val assessment = strict?.let {
                EvoVerifyResult(verified = it, verdict = EvoEvalVerdict.ACTUAL_IMPROVEMENT, proof = it.proof, receipt = it.receipt)
            } ?: EvoEvalContract.verifyDetailed(ledger, EvoParamKey.UNKNOWN_RATIO_LIMIT, current, nowMs)
            val verdict = assessment.verdict ?: return null
            if (verdict == EvoEvalVerdict.NO_IMPROVEMENT) return null
            val proof = assessment.proof ?: return null
            val receipt = assessment.receipt ?: return null
            val verified = EvoVerifiedEval(proof, receipt)
            val proposal = buildProposal(wsRoot, tally, fromGrade, toGrade, verified, current) ?: return null
            // 两次投票各自由独立核验器给出：左相=硬闸＋已验真判分；右相=重读真账逐条核反例。
            val left = EvoLeftChancellor.vote(proposal, verified.proof)
            val right = EvoRightChancellor.review(proposal, wsRoot, tally, current)
            val submitted = EvoService.submit(wsRoot, proposal, left, right.vote, right.checked, nowMs)
            EvoAutoResult(proposal.id, submitted.status, submitted.review?.cn ?: "未进双审")
        }
    }

    /** 提案 id 带收据时刻：同一份旧收据永远得到同一 id，1463 的查重会拒收，不能跨日反复用。 */
    private fun buildProposal(
        wsRoot: File,
        tally: LoopTally,
        fromGrade: Int,
        toGrade: Int,
        verified: EvoVerifiedEval,
        current: Double,
    ): EvoProposal? {
        val realUnknown = runCatching { LoopLedger(wsRoot).records().filter { it.status == LoopStatus.UNKNOWN } }
            .getOrDefault(emptyList())
        if (realUnknown.isEmpty()) return null
        val observed = EvoRightChancellor.observed(tally, current)
        val ce = realUnknown.take(3).map { r ->
            EvoCounterexample("loop-rec:${r.id}", "${r.subject}.${r.predicate} = ${r.value}", observed)
        }
        return EvoProposal(
            id = "auto:unknown:$fromGrade->$toGrade:${verified.receipt.generatedAtMs}",
            changes = listOf(ParamChange(EvoParamKey.UNKNOWN_RATIO_LIMIT, fromGrade, toGrade)),
            counterexamples = ce,
            evaluation = verified.proof,
        )
    }
}

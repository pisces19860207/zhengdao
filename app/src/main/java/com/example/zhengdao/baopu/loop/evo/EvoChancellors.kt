// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十九批返修 · 776 自动提案的独立双审：
// 左相只看提案硬闸＋已验真的 786 判分证明；右相不认提案自报的「已查」，
// 自己重读真账 world_fact.jsonl，逐条对反例的 id/输入/观察值。
// 两票与 checked 交既有 EvoDualReview.decide（经 EvoService.submit）合并——任一 VETO 或漏查即停。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.loop.LoopEscalation
import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.loop.LoopStatus
import com.example.zhengdao.baopu.loop.LoopTally
import java.io.File

/** 右相逐条核过的反例：投票＋真正核过的 id。 */
internal data class EvoRightReview(val vote: ChancellorVote, val checked: List<String>)

/** 左相：硬闸（含 evalPassed）＋786 判分证明（1406 批：叙事/排序证据同纪律）；任一不满足即 VETO。 */
internal object EvoLeftChancellor {
    fun vote(proposal: EvoProposal, proof: EvoEvalEvidence?): ChancellorVote {
        val proofOk = proof != null && proposal.evaluation == proof && EvoEvalGate.passed(proof)
        return if (proofOk && EvoGuard.violations(proposal).isEmpty()) ChancellorVote.APPROVE else ChancellorVote.VETO
    }
}

/** 右相：重读真账，逐条核对反例的 id、输入文本与观察值（不信任提案里自带的 checked）。 */
internal object EvoRightChancellor {
    fun observed(tally: LoopTally, limit: Double): String =
        "真账 UNKNOWN 占比 ${LoopEscalation.unknownRatio(tally)} > 生效阈值 ${EvoParamRegistry.format(limit)}"

    fun review(proposal: EvoProposal, wsRoot: File, tally: LoopTally, limit: Double): EvoRightReview {
        val real = runCatching { LoopLedger(wsRoot).records().filter { it.status == LoopStatus.UNKNOWN } }
            .getOrDefault(emptyList())
        val expected = observed(tally, limit)
        val checked = proposal.counterexamples.mapNotNull { ce ->
            val rec = real.firstOrNull { "loop-rec:${it.id}" == ce.id } ?: return@mapNotNull null
            val input = "${rec.subject}.${rec.predicate} = ${rec.value}"
            if (ce.input == input && ce.observed == expected) ce.id else null
        }
        val ok = proposal.counterexamples.isNotEmpty() && checked.size == proposal.counterexamples.size
        return EvoRightReview(if (ok) ChancellorVote.APPROVE else ChancellorVote.VETO, checked)
    }
}

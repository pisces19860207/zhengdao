// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段C · 左右相双审：任一否决即停，不进人批；
// 都批时右相必须逐条查过提案所带的反例，少查一条也不放行。
package com.example.zhengdao.baopu.loop.evo

internal enum class ChancellorVote(val wire: String, val cn: String) {
    APPROVE("approve", "批"),
    VETO("veto", "否"),
}

internal enum class ReviewOutcome(val wire: String, val cn: String) {
    PASS_TO_HUMAN("pass_to_human", "双审通过，进人批"),
    STOPPED_VETO("stopped_veto", "左右相任一否决，停"),
    INVALID_COUNTEREXAMPLE("invalid_counterexample", "反例未查，停"),
}

internal object EvoDualReview {

    fun decide(
        proposal: EvoProposal,
        left: ChancellorVote,
        right: ChancellorVote,
        checkedCounterexampleIds: List<String>,
    ): ReviewOutcome {
        if (left == ChancellorVote.VETO || right == ChancellorVote.VETO) return ReviewOutcome.STOPPED_VETO
        val declared = proposal.counterexamples.map { it.id }.toSet()
        if (declared.isEmpty() || !checkedCounterexampleIds.toSet().containsAll(declared)) {
            return ReviewOutcome.INVALID_COUNTEREXAMPLE
        }
        return ReviewOutcome.PASS_TO_HUMAN
    }
}
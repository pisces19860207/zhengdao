// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段C · 自进化硬闸：
// 仅参数与阈值、一次只改一件、幅度≤一档、必带反例、786 唯一 grader、判据结构/拓扑不可表达。
package com.example.zhengdao.baopu.loop.evo

internal enum class EvoViolation(val code: String, val why: String) {
    TOO_MANY_CHANGES("EVO-1", "一次只改一件"),
    NO_CHANGE("EVO-2", "没有实际改动"),
    STEP_TOO_LARGE("EVO-3", "幅度超过一档"),
    NO_COUNTEREXAMPLE("EVO-4", "必带反例"),
    STRUCTURE_OR_TOPOLOGY_CHANGE("EVO-5", "只许改参数与阈值；判据结构与拓扑永不自改"),
    GRADER_NOT_786("EVO-6", "唯一 grader 是 786 评测集，禁模型自评"),
    NO_EVAL_PROOF("EVO-7", "缺 786 判分读数"),
    EVAL_REGRESSION("EVO-8", "786 判分有退步（幻觉升或准确率降）"),
    INVALID_VALUE("EVO-9", "参数值不在档位梯上"),
    EVAL_NO_IMPROVEMENT("EVO-10", "786 判分无实际改善（未达最小改善幅度）"),
    EVAL_THRESHOLD_INVALID("EVO-11", "最小改善幅度门槛配置缺失或非法"),
}

internal object EvoGuard {

    fun violations(
        proposal: EvoProposal,
        graderWire: String = GraderAuthority.NARRATIVE_786.wire,
        threshold: EvoImprovementThreshold = EvoImprovementPolicy.DEFAULT,
    ): List<EvoViolation> {
        val out = ArrayList<EvoViolation>()
        when {
            proposal.changes.size > 1 -> out += EvoViolation.TOO_MANY_CHANGES
            proposal.changes.isEmpty() -> out += EvoViolation.NO_CHANGE
        }
        proposal.changes.forEach { c ->
            if (c.steps() > 1) out += EvoViolation.STEP_TOO_LARGE
            if (c.steps() == 0) out += EvoViolation.NO_CHANGE
        }
        if (proposal.counterexamples.isEmpty()) out += EvoViolation.NO_COUNTEREXAMPLE
        // 判分闸（1406 批按证据形态分派，叙事路径行为逐字不变）：
        // 叙事证明只认 786 叙事判分；排序证明只认 786 排序判分；其余（模型自评/手填）一律红。
        evalViolations(proposal, graderWire, threshold, out)
        return out.distinct()
    }

    private fun evalViolations(
        proposal: EvoProposal,
        graderWire: String,
        threshold: EvoImprovementThreshold,
        out: ArrayList<EvoViolation>,
    ) {
        when (val evidence = proposal.evaluation) {
            null -> out += EvoViolation.NO_EVAL_PROOF
            is EvoEvalProof -> narrativeViolations(graderWire, threshold, evidence, out)
            is SnnRankEvalProof -> rankViolations(evidence, out)
        }
    }

    private fun narrativeViolations(
        graderWire: String,
        threshold: EvoImprovementThreshold,
        evidence: EvoEvalProof,
        out: ArrayList<EvoViolation>,
    ) {
        if (graderWire != GraderAuthority.NARRATIVE_786.wire) out += EvoViolation.GRADER_NOT_786
        when {
            EvoImprovementThreshold.validate(threshold) != null -> out += EvoViolation.EVAL_THRESHOLD_INVALID
            else -> when (EvoEvalGate.verdict(evidence, threshold)) {
                EvoEvalVerdict.ACTUAL_IMPROVEMENT -> Unit
                EvoEvalVerdict.NO_IMPROVEMENT -> out += EvoViolation.EVAL_NO_IMPROVEMENT
                EvoEvalVerdict.REGRESSION -> out += EvoViolation.EVAL_REGRESSION
            }
        }
    }

    private fun rankViolations(
        evidence: SnnRankEvalProof,
        out: ArrayList<EvoViolation>,
    ) {
        if (evidence.grader != GraderAuthority.SNN_RANK_786) out += EvoViolation.GRADER_NOT_786
        when (EvoRankEvalGate.verdict(evidence)) {
            EvoEvalVerdict.ACTUAL_IMPROVEMENT -> Unit
            EvoEvalVerdict.NO_IMPROVEMENT -> out += EvoViolation.EVAL_NO_IMPROVEMENT
            EvoEvalVerdict.REGRESSION -> out += EvoViolation.EVAL_REGRESSION
        }
    }

    /** 配置补丁入口：只认参数键；出现判据/拓扑/结构类键直接红。 */
    fun patchViolations(patch: Map<String, String>): List<EvoViolation> {
        val out = ArrayList<EvoViolation>()
        if (patch.isEmpty()) out += EvoViolation.NO_CHANGE
        if (patch.size > 1) out += EvoViolation.TOO_MANY_CHANGES
        patch.forEach { (key, raw) ->
            val p = EvoParamRegistry.byWire(key)
            if (p == null) {
                out += EvoViolation.STRUCTURE_OR_TOPOLOGY_CHANGE
            } else {
                val spec = EvoParamRegistry.spec(p)
                val v = raw.toDoubleOrNull()
                if (v == null || spec.ladder.none { kotlin.math.abs(it - v) < 1e-9 }) out += EvoViolation.INVALID_VALUE
            }
        }
        return out.distinct()
    }
}
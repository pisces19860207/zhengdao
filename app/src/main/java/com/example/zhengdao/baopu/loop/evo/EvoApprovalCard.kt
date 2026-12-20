// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段C · 人批一屏三行：只许「改什么 / 影响谁 / 反例几条」；
// 多一行、缺前缀、出现「建议批准」式整段结论一律红。
package com.example.zhengdao.baopu.loop.evo

internal enum class CardViolation(val why: String) {
    WRONG_LINE_COUNT("人批界面只许三行"),
    MISSING_PREFIX("三行必须依次是 改什么/影响谁/反例几条"),
    FORBIDDEN_CONCLUSION("不许出现「建议批准」式整段结论"),
}

internal object EvoApprovalCard {

    const val LINE_COUNT = 3

    private val PREFIXES = listOf("改什么：", "影响谁：", "反例几条：")
    private val FORBIDDEN = listOf("建议批准", "建议采纳", "推荐批准", "综上", "结论：", "批准吧", "整体感觉")

    fun lines(proposal: EvoProposal): List<String> =
        lines(proposal.changes, proposal.counterexamples)

    fun lines(changes: List<ParamChange>, counterexamples: List<EvoCounterexample>): List<String> {
        require(changes.size == 1) { "三行卡只对应单一改动" }
        val c = changes.single()
        val spec = EvoParamRegistry.spec(c.param)
        return listOf(
            "改什么：${c.param.cn} ${EvoParamRegistry.format(spec.valueAt(c.fromGrade))} → " +
                "${EvoParamRegistry.format(spec.valueAt(c.toGrade))}（一档）",
            "影响谁：${c.param.affected}",
            "反例几条：${counterexamples.size} 条",
        )
    }

    fun render(proposal: EvoProposal): String = lines(proposal).joinToString("\n")

    fun violations(lines: List<String>): List<CardViolation> {
        val out = ArrayList<CardViolation>()
        if (lines.size != LINE_COUNT) out += CardViolation.WRONG_LINE_COUNT
        lines.forEachIndexed { idx, line ->
            if (idx >= PREFIXES.size || !line.startsWith(PREFIXES[idx])) out += CardViolation.MISSING_PREFIX
            if (FORBIDDEN.any { line.contains(it) }) out += CardViolation.FORBIDDEN_CONCLUSION
        }
        return out.distinct()
    }

    fun compliant(lines: List<String>): Boolean = violations(lines).isEmpty()
}
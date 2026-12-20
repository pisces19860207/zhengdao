// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段B · 反思对账（纯函数、确定性回放）：同一裁决回放两次结果一致。
package com.example.zhengdao.baopu.loop.reflect

internal object ReflectReconciler {

    /** 回放一次裁决，按 取值 → 规则 → 时机 固定顺序出三行差量。 */
    fun reconcile(trace: DecisionTrace): ReflectionReport {
        val lines = ReflectCategory.entries.map { category ->
            val bad = trace.steps.firstOrNull { step -> hasDiff(category, step) }
            val target = bad ?: trace.steps.first()
            ReflectionLine(
                category = category,
                stepId = target.stepId,
                rule = target.ruleUsed,
                hasDiff = bad != null,
                detail = if (bad != null) diffDetail(category, target) else noDiffDetail(target),
            )
        }
        return ReflectionReport(trace.decisionId, lines)
    }

    private fun hasDiff(category: ReflectCategory, s: DecisionStep): Boolean = when (category) {
        ReflectCategory.VALUE -> s.valueUsed != s.valueAtSource
        ReflectCategory.RULE -> s.ruleUsed != s.ruleInForce
        ReflectCategory.TIMING -> s.recordedAtTxMs > s.decisionTxMs || !s.validAtDecision()
    }

    private fun noDiffDetail(s: DecisionStep): String =
        "step=${s.stepId}｜rule=${s.ruleUsed.label()}｜与真源/规则/时点一致，无差量"

    private fun diffDetail(category: ReflectCategory, s: DecisionStep): String = when (category) {
        ReflectCategory.VALUE ->
            "step=${s.stepId}｜rule=${s.ruleUsed.label()}｜裁决取值=${s.valueUsed} → 真源=${s.valueAtSource}"
        ReflectCategory.RULE ->
            "step=${s.stepId}｜rule=${s.ruleUsed.label()} → 现行规则=${s.ruleInForce.label()}"
        ReflectCategory.TIMING -> timingDetail(s)
    }

    private fun timingDetail(s: DecisionStep): String {
        val late = if (s.recordedAtTxMs > s.decisionTxMs) "登记时点 tx=${s.recordedAtTxMs} 晚于裁决 tx=${s.decisionTxMs}" else "裁决时点不在有效区间"
        return "step=${s.stepId}｜rule=${s.ruleUsed.label()}｜$late（有效 [${s.validFromMs}, ${s.validToMs ?: "∞"})，裁决 valid=${s.decisionValidMs}）"
    }
}
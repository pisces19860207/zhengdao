// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段B · 反思对账数据形态（纯数据层，零 Android）。
// 回放一次裁决：按 取值 / 规则 / 时机 三类出三行差量；每行必须指到具体步骤与规则版本。
package com.example.zhengdao.baopu.loop.reflect

/** 三类差量（闭集，固定三行顺序）。 */
internal enum class ReflectCategory(val cn: String) {
    VALUE("错在取值"),
    RULE("错在规则"),
    TIMING("错在时机"),
}

/** 规则版本：差量必须指到哪条规则的哪个版本，不许只写「规则不对」。 */
internal data class RuleVersion(val ruleId: String, val version: String) {
    init {
        require(ruleId.isNotBlank() && version.isNotBlank()) { "规则 id/版本不得为空" }
    }

    fun label(): String = "$ruleId@$version"
}

/**
 * 一次裁决里的一步（回放输入快照）：裁决当时用的值/规则，对照真源值与规则表现行版本；
 * 双时间字段用来判「用了未来才知道的」或「用了不在有效区间的」。
 */
internal data class DecisionStep(
    val stepId: String,
    val ruleUsed: RuleVersion,
    val ruleInForce: RuleVersion,
    val valueUsed: String,
    val valueAtSource: String,
    val validFromMs: Long,
    val validToMs: Long?,
    val recordedAtTxMs: Long,
    val decisionValidMs: Long,
    val decisionTxMs: Long,
) {
    init {
        require(stepId.isNotBlank()) { "步骤 id 不得为空" }
        require(validFromMs >= 0L && recordedAtTxMs >= 0L && decisionValidMs >= 0L && decisionTxMs >= 0L) {
            "时间不得为负"
        }
        require(validToMs == null || validToMs >= validFromMs) { "validTo 不得早于 validFrom" }
    }

    /** 裁决针对的世界时间是否落在该值有效区间内（半开 [validFrom, validTo)）。 */
    fun validAtDecision(): Boolean = decisionValidMs >= validFromMs && (validToMs == null || decisionValidMs < validToMs)
}

/** 一次裁决的可回放快照（确定性输入，不含随机/时钟）。 */
internal data class DecisionTrace(
    val decisionId: String,
    val verdict: String,
    val steps: List<DecisionStep>,
) {
    init {
        require(decisionId.isNotBlank()) { "裁决 id 不得为空" }
        require(steps.isNotEmpty()) { "回放至少要有一步" }
    }
}

/** 一行差量：类别＋步骤＋规则版本＋有无差量＋带定位的说明。 */
internal data class ReflectionLine(
    val category: ReflectCategory,
    val stepId: String,
    val rule: RuleVersion,
    val hasDiff: Boolean,
    val detail: String,
) {
    init {
        require(stepId.isNotBlank() && rule.ruleId.isNotBlank() && rule.version.isNotBlank() && detail.isNotBlank()) {
            "差量行必须有步骤、规则版本与说明"
        }
    }
}

/** 三行差量报告。 */
internal data class ReflectionReport(
    val decisionId: String,
    val lines: List<ReflectionLine>,
) {
    init {
        require(lines.size == 3) { "必须恰好三行：错在取值 / 错在规则 / 错在时机" }
    }

    fun diffCount(): Int = lines.count { it.hasDiff }

    fun text(): String = lines.joinToString("\n") { line ->
        "${line.category.cn}｜${if (line.hasDiff) "有差量" else "无差量"}｜${line.detail}"
    }
}
// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段B · 反思对账门禁：
// 三行必须齐、每行必须指到 step=… 与 rule=id@v…；出现「整体感觉不对」这类无对象结论即红。
package com.example.zhengdao.baopu.loop.reflect

internal enum class ReflectViolation(val code: String, val why: String) {
    WRONG_LINE_COUNT("REF-1", "必须恰好三行（错在取值/错在规则/错在时机）"),
    MISSING_STEP("REF-2", "差量必须指到具体步骤 step=…"),
    MISSING_RULE_VERSION("REF-3", "差量必须指到具体规则版本 rule=id@v…"),
    VAGUE_CONCLUSION("REF-4", "不许无对象结论（如「整体感觉不对」）"),
}

internal object ReflectionGate {

    private val VAGUE = listOf("整体感觉不对", "感觉不对", "大概", "说不清", "总体不对", "可能有问题")
    private val STEP = Regex("step=[A-Za-z0-9_.:@-]+")
    private val RULE = Regex("rule=[A-Za-z0-9_.-]+@v[A-Za-z0-9_.-]+")

    fun violations(lines: List<String>): List<ReflectViolation> {
        val out = ArrayList<ReflectViolation>()
        if (lines.size != 3) out += ReflectViolation.WRONG_LINE_COUNT
        lines.forEach { line ->
            if (VAGUE.any { line.contains(it) }) out += ReflectViolation.VAGUE_CONCLUSION
            if (!STEP.containsMatchIn(line)) out += ReflectViolation.MISSING_STEP
            if (!RULE.containsMatchIn(line)) out += ReflectViolation.MISSING_RULE_VERSION
        }
        return out.distinct()
    }

    fun violationsOfText(text: String): List<ReflectViolation> = violations(text.lines())

    fun acceptableLine(line: String): Boolean {
        if (VAGUE.any { line.contains(it) }) return false
        return STEP.containsMatchIn(line) && RULE.containsMatchIn(line)
    }

    fun violations(report: ReflectionReport): List<ReflectViolation> {
        val out = ArrayList<ReflectViolation>()
        if (report.lines.size != 3) out += ReflectViolation.WRONG_LINE_COUNT
        report.lines.forEach { line ->
            if (line.stepId.isBlank()) out += ReflectViolation.MISSING_STEP
            if (line.rule.ruleId.isBlank() || line.rule.version.isBlank()) out += ReflectViolation.MISSING_RULE_VERSION
            if (!acceptableLine(line.detail) || !line.detail.contains("step=${line.stepId}")) {
                if (VAGUE.any { line.detail.contains(it) }) out += ReflectViolation.VAGUE_CONCLUSION
                if (!line.detail.contains("step=")) out += ReflectViolation.MISSING_STEP
                if (!RULE.containsMatchIn(line.detail)) out += ReflectViolation.MISSING_RULE_VERSION
            }
        }
        return out.distinct()
    }
}
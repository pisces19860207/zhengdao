// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百三十五批 · 压缩三件的复核判据（R2–R6；夹具 F1–F4 咬的就是这里）。
//
// 为什么判据要单独一个文件：三条路径各自「看起来在压缩」很容易——摘要块写了、
// 图片行写了、省略号也写了，但丢的是**已定事实**、留的是**base64**、指针指向
// 一个不存在的 id。判据不看「做了什么」，只看渲染结果的**可验证性质**：
//   · 摘要里三类硬事实一条不少（逐条按前 8 字复核）；
//   · 正文里没有 base64 / data URL / 控制字符，且每张图都有指针；
//   · 剪枝结果的指针能解析回原文，且头尾两行在原文里确实存在；
//   · 压完更短、且在注入预算内。
//
// 全部是纯函数：判据机与单测共用同一份实现（不存在第二套断言口径）。
package com.example.zhengdao.baopu.compact

import com.example.zhengdao.baopu.HistoryMessage

internal object CompactionAudit {

    /** 一条红（code 是夹具要咬的锚）。 */
    data class Finding(val code: String, val detail: String)

    /** 一次复核结果（[ok] 为真 = 一条红都没有）。 */
    data class Report(val findings: List<Finding> = emptyList()) {
        val ok: Boolean get() = findings.isEmpty()
        val codes: List<String> get() = findings.map { it.code }
        fun plus(other: Report): Report = Report(findings + other.findings)
        fun line(): String = if (ok) "PASS" else "RED=" + codes.distinct().joinToString(",")
    }

    // ── 红码（夹具按码断言，改名即红） ──
    const val SUMMARY_DROPPED_STATE = "SUMMARY_DROPPED_STATE"
    const val SUMMARY_DROPPED_FACT = "SUMMARY_DROPPED_FACT"
    const val SUMMARY_DROPPED_PENDING = "SUMMARY_DROPPED_PENDING"
    const val IMAGE_BINARY_IN_CONTEXT = "IMAGE_BINARY_IN_CONTEXT"
    const val IMAGE_POINTER_MISSING = "IMAGE_POINTER_MISSING"
    const val PRUNE_NOT_TRACEABLE = "PRUNE_NOT_TRACEABLE"
    const val COMPACTION_GREW = "COMPACTION_GREW"
    const val OVER_BUDGET = "OVER_BUDGET"

    /** 三类硬事实的标签（与 [SummaryBlock.render] 同字面量；改一处必须改两处）。 */
    const val LABEL_STATE = "状态变更"
    const val LABEL_FACT = "已定事实"
    const val LABEL_PENDING = "未完成动作"

    /**
     * R3：摘要块必须保留源里的三类硬事实。
     *
     * @param block 实际要注入的摘要文本
     * @param source 被折叠的原始轮次（复核的真相源，不是摘要自己）
     */
    fun auditSummary(block: String, source: List<HistoryMessage>): Report {
        val facts = TurnFacts.extract(source)
        val out = mutableListOf<Finding>()
        checkSection(block, LABEL_STATE, facts.stateChanges, SUMMARY_DROPPED_STATE, out)
        checkSection(block, LABEL_FACT, facts.settled, SUMMARY_DROPPED_FACT, out)
        checkSection(block, LABEL_PENDING, facts.pending, SUMMARY_DROPPED_PENDING, out)
        return Report(out)
    }

    private fun checkSection(
        block: String,
        label: String,
        items: List<TurnFact>,
        code: String,
        out: MutableList<Finding>,
    ) {
        if (items.isEmpty()) return
        if (!block.contains(label)) {
            out += Finding(code, "摘要缺「$label」段（源里有 ${items.size} 条）")
            return
        }
        for (item in items) {
            if (!block.contains(item.key)) out += Finding(code, "摘要丢了「$label」：${item.text}")
        }
    }

    /**
     * R4：卸载后的正文不许有二进制痕迹；每张图必须留下指针。
     *
     * @param contextText 最终送进模型的正文（已渲染）
     * @param notes 图片卸载说明行
     */
    fun auditImageContext(contextText: String, notes: List<String>): Report {
        val out = mutableListOf<Finding>()
        if (ImageOffload.looksBinary(contextText)) {
            out += Finding(IMAGE_BINARY_IN_CONTEXT, "正文里出现 base64 / data URL / 控制字符")
        }
        for (note in notes) {
            if (!ImageOffload.isOffloaded(note)) {
                out += Finding(IMAGE_POINTER_MISSING, "卸载说明没有指针：$note")
            }
        }
        return Report(out)
    }

    /** R5：一条剪枝结果必须能按指针回溯到原文，且头尾两行在原文里确实存在。 */
    fun auditTraceability(pruned: String, history: List<HistoryMessage>): Report {
        val out = mutableListOf<Finding>()
        val id = POINTER_RE.find(pruned)?.groupValues?.getOrNull(1)
        if (id.isNullOrBlank()) {
            return Report(listOf(Finding(PRUNE_NOT_TRACEABLE, "剪枝结果没有 zd://msg/ 指针")))
        }
        val original = history.firstOrNull { it.id == id }
        if (original == null) {
            return Report(listOf(Finding(PRUNE_NOT_TRACEABLE, "指针 $id 在会话记录里找不到（原文不可回溯）")))
        }
        if (original.text.length <= pruned.length) {
            out += Finding(PRUNE_NOT_TRACEABLE, "原文不比剪枝结果长：原文 ${original.text.length} / 剪枝 ${pruned.length}")
        }
        val boundary = pruned.split("\n").filterNot { it.startsWith("…〔") }
        val first = boundary.firstOrNull().orEmpty()
        val last = boundary.lastOrNull().orEmpty()
        if (first.isEmpty() || !original.text.contains(first.take(BOUNDARY_CHARS))) {
            out += Finding(PRUNE_NOT_TRACEABLE, "剪枝头行在原文里找不到")
        }
        if (last.isEmpty() || !original.text.contains(last.take(BOUNDARY_CHARS))) {
            out += Finding(PRUNE_NOT_TRACEABLE, "剪枝尾行在原文里找不到")
        }
        return Report(out)
    }

    /** 批量版：只复核真的被剪过的消息。 */
    fun auditTraceabilityAll(pruned: List<HistoryMessage>, originals: List<HistoryMessage>): Report {
        var report = Report()
        for (m in pruned) {
            if (!ToolResultPruner.isPruned(m.text)) continue
            report = report.plus(auditTraceability(m.text, originals))
        }
        return report
    }

    /** R2/F4：压完必须更短（相等也算红——等于白做一层壳）。 */
    fun auditShrink(beforeTokens: Int, afterTokens: Int): Report =
        if (afterTokens >= beforeTokens) {
            Report(listOf(Finding(COMPACTION_GREW, "压缩后 $afterTokens ≥ 压缩前 $beforeTokens")))
        } else {
            Report()
        }

    /** R6：剪枝＋摘要必须落在本轮注入预算内。 */
    fun auditBudget(afterTokens: Int, budgetTokens: Int): Report =
        if (budgetTokens > 0 && afterTokens > budgetTokens) {
            Report(listOf(Finding(OVER_BUDGET, "压缩后 $afterTokens > 预算 $budgetTokens")))
        } else {
            Report()
        }

    /** `zd://msg/<id>` 的解析（id 允许字母数字与 `-_.:`）。 */
    private val POINTER_RE = Regex("zd://msg/([A-Za-z0-9_.:-]+)")

    /** 头尾行比对只取前 N 字（避免整行超长时逐字比较）。 */
    private const val BOUNDARY_CHARS = 24
}
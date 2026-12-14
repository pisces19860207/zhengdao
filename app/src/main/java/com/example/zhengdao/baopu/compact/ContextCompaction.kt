// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百三十五批 · 三条「变瘦」路径的总装（R1/R2/R6）。
//
// 位置：在 `ContextAssembler.assemble` 已经拼好段之后、渲染之前跑一次。
// 为什么不塞进组装器内部：组装器是「唯一拼 prompt 的地方」，它已经有十七个参数；
// 压缩是**对成品的后处理**（只替换 HISTORY / CURRENT / COMPRESSION 三段），
// 单独一层才看得清「它到底改了哪几段」。
//
// 执行顺序（有讲究）：
//   ① 摘要折叠 —— 必须在剪枝之前：摘要抽的是「原句」，先剪枝会把长回执里的
//      状态变更句剪进中段，摘要就再也抽不到它了；
//   ② 工具剪枝 —— 只动留下的最近几条；剪的是渲染文本，原文一个字节不动；
//   ③ 图片卸载 —— 最后做：它只改 CURRENT 段与 images 列表，和上面两步无交集。
package com.example.zhengdao.baopu.compact

import com.example.zhengdao.baopu.AssembledPrompt
import com.example.zhengdao.baopu.ContextAssembler
import com.example.zhengdao.baopu.HistoryMessage
import com.example.zhengdao.baopu.PromptSegment
import com.example.zhengdao.baopu.SegmentKind
import com.example.zhengdao.baopu.TokenEstimator

/** 三条路径的真装配（纯函数：只吃段、历史、布尔与尺子）。 */
internal object ContextCompaction {

    /** 一次压缩的读数（报告与 run_log 共用；单位都是 token 估算值）。 */
    data class Metrics(
        val beforeTokens: Int,
        val afterTokens: Int,
        /** 压前/压后渲染字符数（R2 要的「字节读数」；UTF-8 下中文 3 字节/字，字符数更能说明压缩比）。 */
        val beforeChars: Int,
        val afterChars: Int,
        val foldedTurns: Int,
        val keptTurns: Int,
        val prunedMessages: Int,
        val offloadedImages: Int,
        val budgetTokens: Int,
    ) {
        val shrank: Boolean get() = afterTokens < beforeTokens
        val withinBudget: Boolean get() = budgetTokens <= 0 || afterTokens <= budgetTokens

        /** 一行读数（判据机从测试输出里抓 `ZD1335|` 前缀的同一串）。 */
        fun line(): String =
            "before=$beforeTokens|after=$afterTokens|delta=${afterTokens - beforeTokens}" +
                "|chars=$beforeChars->$afterChars" +
                "|folded=$foldedTurns|kept=$keptTurns|pruned=$prunedMessages" +
                "|images=$offloadedImages|budget=$budgetTokens|within=${if (withinBudget) 1 else 0}"
    }

    data class Outcome(
        val segments: List<PromptSegment>,
        val images: List<String>,
        val metrics: Metrics,
        val audit: CompactionAudit.Report,
        val summaryBlock: String? = null,
        val imageNotes: List<String> = emptyList(),
    ) {
        fun render(): String = renderSegments(segments)
    }

    /**
     * 跑三条路径（各自的开关在 [switches] 里，互不影响）。
     *
     * @param segments 组装器已经拼好的段（顺序不动，只替换 HISTORY / CURRENT 的内容）
     * @param history 会话历史（时间正序；**原文**，不是渲染后的字符串）
     * @param images 本轮要发的图片（data URL；卸载开后不会原样留下）
     * @param thresholdTokens 摘要触发线（超过才折叠；与组装器同一条线）
     * @param budgetTokens 本轮注入预算（0/负 ⇒ 不判 R6）
     */
    fun apply(
        segments: List<PromptSegment>,
        history: List<HistoryMessage>,
        images: List<String> = emptyList(),
        imageCaptions: List<String> = emptyList(),
        switches: CompactionSwitches,
        thresholdTokens: Double,
        budgetTokens: Int,
        tokensOf: (String) -> Int = { TokenEstimator.estimate(it) },
    ): Outcome {
        val before = tokensOf(renderSegments(segments)) + images.sumOf { tokensOf(it) }

        // ① 摘要折叠（只在超阈值时；压不短就不压）
        var remaining = history
        var foldedSource: List<HistoryMessage> = emptyList()
        var block: String? = null
        if (switches.summary && before > thresholdTokens) {
            when (val r = SummaryCompactor.compact(history, SummaryCompactor.KEEP_RECENT, tokensOf)) {
                is SummaryCompactor.Result.Folded -> {
                    block = r.block.render()
                    foldedSource = history.filter { it.id in r.foldedIds }
                    remaining = r.kept
                }
                is SummaryCompactor.Result.Unchanged -> Unit
            }
        }

        // ② 工具结果剪枝（只动渲染文本；原文留在 history / SQLite 里）
        var prunedMessages = 0
        if (switches.toolPrune) {
            remaining = remaining.map { m ->
                if (ToolResultPruner.isPruned(m.text)) return@map m
                val p = ToolResultPruner.prune(m.text, m.id)
                if (!p.changed) return@map m
                prunedMessages++
                m.copy(text = p.text)
            }
        }

        // ③ 图片卸载（正文只留说明＋指针；原图仍在用户消息里）
        var outImages = images
        var notes: List<String> = emptyList()
        if (switches.imageOffload && images.isNotEmpty()) {
            notes = ImageOffload.render(images, imageCaptions)
            outImages = emptyList()
        }

        val out = rebuild(segments, remaining, block, notes)
        val text = renderSegments(out)
        val after = tokensOf(text)

        var audit = CompactionAudit.Report()
        if (block != null) audit = audit.plus(CompactionAudit.auditSummary(block, foldedSource))
        if (notes.isNotEmpty()) audit = audit.plus(CompactionAudit.auditImageContext(text, notes))
        if (switches.toolPrune) audit = audit.plus(CompactionAudit.auditTraceabilityAll(remaining, history))
        audit = audit.plus(CompactionAudit.auditShrink(before, after))
        audit = audit.plus(CompactionAudit.auditBudget(after, budgetTokens))

        val metrics = Metrics(
            beforeTokens = before,
            afterTokens = after,
            beforeChars = renderSegments(segments).length + images.sumOf { it.length },
            afterChars = text.length,
            foldedTurns = foldedSource.size,
            keptTurns = remaining.size,
            prunedMessages = prunedMessages,
            offloadedImages = if (notes.isEmpty()) 0 else images.size,
            budgetTokens = budgetTokens,
        )
        return Outcome(out, outImages, metrics, audit, block, notes)
    }

    /** 重建段表：COMPRESSION 插在 HISTORY 之前；图片说明接在 CURRENT 末尾。 */
    private fun rebuild(
        segments: List<PromptSegment>,
        history: List<HistoryMessage>,
        block: String?,
        notes: List<String>,
    ): List<PromptSegment> {
        val historyText = if (history.isEmpty()) "" else ContextAssembler.renderHistory(history)
        val out = mutableListOf<PromptSegment>()
        var placed = false
        for (s in segments) {
            when (s.kind) {
                SegmentKind.HISTORY -> {
                    if (placed) continue
                    placed = true
                    if (block != null) out += PromptSegment(SegmentKind.COMPRESSION, block)
                    if (historyText.isNotEmpty()) out += PromptSegment(SegmentKind.HISTORY, historyText)
                }
                SegmentKind.CURRENT -> out += PromptSegment(SegmentKind.CURRENT, withNotes(s.text, notes))
                else -> out += s
            }
        }
        if (!placed) {
            if (block != null) out += PromptSegment(SegmentKind.COMPRESSION, block)
            if (historyText.isNotEmpty()) out += PromptSegment(SegmentKind.HISTORY, historyText)
        }
        return out
    }

    private fun withNotes(current: String, notes: List<String>): String {
        if (notes.isEmpty()) return current
        val joined = notes.joinToString("\n")
        return if (current.isBlank()) joined else current + "\n" + joined
    }

    /** 段表渲染（与 [AssembledPrompt.render] 同一条规则：分隔符排在每段之前）。 */
    fun renderSegments(segments: List<PromptSegment>): String = buildString {
        for (s in segments) {
            if (s.text.isEmpty()) continue
            if (isNotEmpty()) append(AssembledPrompt.SEP)
            append(s.text)
        }
    }
}
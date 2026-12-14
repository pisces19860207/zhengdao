// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百三十五批 · 上下文压缩三件的取证轮（R1–R6 ＋ 夹具 F1–F4）。
//
// 只打印不改判据：本文件里的 `ZD1335|` 行是判据机（check-1335-compaction.py）
// 的读数源，一条行头都不许改（R2/R6 的「贴读数」抓的就是它）。
package com.example.zhengdao.baopu.compact

import com.example.zhengdao.baopu.ContextAssembler
import com.example.zhengdao.baopu.HardFacts
import com.example.zhengdao.baopu.HistoryMessage
import com.example.zhengdao.baopu.PersonaRules
import com.example.zhengdao.baopu.PromptSegment
import com.example.zhengdao.baopu.SegmentKind
import com.example.zhengdao.baopu.TokenEstimator
import com.example.zhengdao.baopu.VisionRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Compaction1335Test {

    // ── 夹具 ──────────────────────────────────────────────────────────────

    private fun msg(id: String, text: String, role: String = HistoryMessage.ROLE_USER) =
        HistoryMessage(id = id, role = role, text = text)

    /** 40 行的工具回执（剪枝前 ~1700 字）。 */
    private val toolOutput: String = buildString {
        for (i in 1..40) {
            append("第 ").append(i).append(" 行：第二章扫描结果 —— ")
            append("沈砚在码头停了很久，风把外套吹起来，她没有回头。")
            if (i < 40) append('\n')
        }
    }

    /** 中性铺陈句（不含任何标记词：它只负责把旧轮次撑长，好让「压完更短」有意义）。 */
    private fun pad(): String =
        "码头的风一直没停，她站在栏杆边看了一会儿水面，远处有船进港，汽笛压过雨声。" +
            "这一段只是铺陈，没有新的事实，也没有新的约定。"

    private val history: List<HistoryMessage> = listOf(
        msg("m1", "第一章写完了，主角叫沈砚，故事从码头开始。" + pad(), HistoryMessage.ROLE_ASSISTANT),
        msg("m2", "主角设定为沈砚，口径：第三人称，不写内心独白。" + pad(), HistoryMessage.ROLE_ASSISTANT),
        msg("m3", "出门前把外套换成了灰色风衣，头发也剪短了。" + pad()),
        msg("m4", "记住了：沈砚怕水，但会游泳。" + pad(), HistoryMessage.ROLE_ASSISTANT),
        msg("m5", "下一步把第二章的冲突改成误会，别写成背叛。" + pad()),
        msg("m6", "第二章初稿写完了，但还没润色，结尾也还没收尾。" + pad(), HistoryMessage.ROLE_ASSISTANT),
        msg("m7", "先把稿子读一遍，看看节奏。" + pad()),
        msg("m8", "读完了，第二章中段拖沓，码头那段可以删两句。" + pad(), HistoryMessage.ROLE_ASSISTANT),
        msg("m9", "那就按这个改，第三章从雨夜开始。"),
        msg("m10", "第三章开头写了两百字，先放着。", HistoryMessage.ROLE_ASSISTANT),
        msg("m11", "把第二章全文扫一遍，给我逐行结果。"),
        msg("m12", toolOutput, HistoryMessage.ROLE_ASSISTANT),
    )

    /** 被折叠的那一段（与 SummaryCompactor 同一条线：最近 4 条之外）。 */
    private val foldedSource: List<HistoryMessage> = history.dropLast(SummaryCompactor.KEEP_RECENT)

    private val imageA = "data:image/png;base64," + "A".repeat(1600)
    private val imageB = "data:image/jpeg;base64," + "B".repeat(1200)
    private val images = listOf(imageA, imageB)
    private val captions = listOf("灰色风衣试穿图", "码头场景参考")

    private val budget = 2400

    private fun segments(h: List<HistoryMessage> = history): List<PromptSegment> = listOf(
        PromptSegment(SegmentKind.HARD_FACTS, "【硬事实】\n工作区：/w\n模型：test"),
        PromptSegment(SegmentKind.HISTORY, ContextAssembler.renderHistory(h)),
        PromptSegment(SegmentKind.CURRENT, "继续写第三章，接着雨夜。"),
    )

    private fun run(
        switches: CompactionSwitches,
        threshold: Double = 0.0,
        h: List<HistoryMessage> = history,
    ) = ContextCompaction.apply(
        segments = segments(h),
        history = h,
        images = images,
        imageCaptions = captions,
        switches = switches,
        thresholdTokens = threshold,
        budgetTokens = budget,
    )

    // ── R1：三件各自独立开关（八种组合） ────────────────────────────────

    @Test
    fun `R1_三件各自独立开关_八种组合逐组真跑`() {
        var checked = 0
        for (mask in 0..7) {
            val sw = CompactionSwitches(
                summary = mask and 1 != 0,
                imageOffload = mask and 2 != 0,
                toolPrune = mask and 4 != 0,
            )
            val out = run(sw)
            val text = out.render()
            val hasSummary = text.contains("【压缩摘要")
            val hasImageLine = text.contains("图 1：")
            val imagesDropped = out.images.isEmpty()
            val hasPrune = text.contains("中段省略")

            assertEquals("mask=$mask 摘要开关", sw.summary, hasSummary)
            assertEquals("mask=$mask 图片说明", sw.imageOffload, hasImageLine && imagesDropped)
            assertEquals("mask=$mask 剪枝省略行", sw.toolPrune, hasPrune)
            if (!sw.imageOffload) assertEquals("mask=$mask 关图时图仍原样", 2, out.images.size)
            if (!sw.summary) assertFalse("mask=$mask 关摘要时不许出现摘要段", hasSummary)
            checked++
            println(
                "ZD1335|R1|mask=$mask|summary=${b(sw.summary)}|image=${b(sw.imageOffload)}|" +
                    "prune=${b(sw.toolPrune)}|effects=${b(hasSummary)}/${b(hasImageLine)}/${b(hasPrune)}",
            )
        }
        assertEquals(8, checked)
    }

    // ── R2 / R6：超阈值后确实变短，且在预算内 ──────────────────────────

    @Test
    fun `R2_超阈值后上下文确实变短_并落在注入预算内`() {
        val before = TokenEstimator.estimate(ContextCompaction.renderSegments(segments())) +
            images.sumOf { TokenEstimator.estimate(it) }
        val threshold = before / 2.0
        val out = run(CompactionSwitches(summary = true, imageOffload = true, toolPrune = true), threshold)
        val m = out.metrics
        assertEquals(before, m.beforeTokens)
        assertTrue("压完必须更短：before=${m.beforeTokens} after=${m.afterTokens}", m.shrank)
        assertTrue("压完必须落在预算内：after=${m.afterTokens} budget=$budget", m.withinBudget)
        assertTrue("摘要必须真的折了轮次", m.foldedTurns >= 4)
        assertTrue("工具回执必须真的被剪", m.prunedMessages >= 1)
        assertEquals("两张图都要卸载", 2, m.offloadedImages)
        println("ZD1335|R2|" + m.line())
        println("ZD1335|R6|" + m.line())
    }

    // ── R3：摘要块必须保留三类硬事实 ───────────────────────────────────

    @Test
    fun `R3_摘要块保留状态变更_已定事实_未完成动作`() {
        val out = run(CompactionSwitches(summary = true))
        val block = out.summaryBlock
        assertTrue("超阈值却没有摘要块", block != null)
        val b = block!!
        assertTrue("缺状态变更段", b.contains(CompactionAudit.LABEL_STATE))
        assertTrue("缺已定事实段", b.contains(CompactionAudit.LABEL_FACT))
        assertTrue("缺未完成动作段", b.contains(CompactionAudit.LABEL_PENDING))
        assertTrue("状态变更样例丢了：灰色风衣", b.contains("灰色风衣"))
        assertTrue("已定事实样例丢了：第三人称", b.contains("第三人称"))
        assertTrue("未完成动作样例丢了：还没润色", b.contains("还没润色"))
        assertTrue("摘要复核必须全绿，实际 " + out.audit.line(), out.audit.ok)
        println("ZD1335|R3|folded=${out.metrics.foldedTurns}|audit=" + out.audit.line())
        println("ZD1335|R3-BLOCK|\n" + b)
    }

    // ── R4：图片卸载后正文无 base64/二进制 ─────────────────────────────

    @Test
    fun `R4_图片卸载后正文只剩说明与指针`() {
        val out = run(CompactionSwitches(imageOffload = true))
        val text = out.render()
        assertTrue("图片列表没清空", out.images.isEmpty())
        assertFalse("正文里还有 base64", text.contains("base64", ignoreCase = true))
        assertFalse("正文里还有 data URL", text.contains("data:image", ignoreCase = true))
        assertFalse("正文里还有二进制控制字符", ImageOffload.looksBinary(text))
        assertEquals("两条卸载说明", 2, out.imageNotes.size)
        out.imageNotes.forEach { assertTrue("说明缺指针：$it", it.contains("zd://image/")) }
        assertTrue("说明没进正文", text.contains("图 1："))
        println(
            "ZD1335|R4|images=0|base64=0|ctrl=0|notes=${out.imageNotes.size}|" +
                "bytes=" + images.sumOf { ImageOffload.bytesOf(it) },
        )
    }

    // ── R5：剪枝后原文仍可回溯 ─────────────────────────────────────────

    @Test
    fun `R5_剪枝后点开仍能看原文`() {
        val pruned = ToolResultPruner.prune(toolOutput, "m12")
        assertTrue("40 行回执没被剪", pruned.changed)
        assertTrue("剪完不比原文短", pruned.text.length < toolOutput.length)
        val report = CompactionAudit.auditTraceability(pruned.text, history)
        assertTrue("回溯复核必须全绿，实际 " + report.line(), report.ok)
        val original = history.first { it.id == "m12" }
        assertEquals("指针必须解析回原文", toolOutput, original.text)
        println(
            "ZD1335|R5|pointer=${pruned.pointer}|omittedLines=${pruned.omittedLines}|" +
                "prunedChars=${pruned.text.length}|originalChars=${toolOutput.length}|" + report.line(),
        )
    }

    // ── 组装器接线（默认关＝一字不改；开＝变短） ────────────────────────

    @Test
    fun `R1b_组装器默认关一字不改_开则变短`() {
        fun assemble(sw: CompactionSwitches) = ContextAssembler.assemble(
            persona = PersonaRules.assemble("A", "B", "C"),
            facts = HardFacts("/w", "test-model"),
            stickyMemories = emptyList(),
            newMemories = emptyList(),
            history = history,
            current = "继续写第三章，接着雨夜。",
            windowTokens = 3000,
            images = listOf(VisionRules.ImagePayload(imageA, 1200), VisionRules.ImagePayload(imageB, 900)),
            visionSupported = true,
            compaction = sw,
            imageCaptions = captions,
            compactionBudgetTokens = budget,
        )

        val off = assemble(CompactionSwitches.OFF)
        val on = assemble(CompactionSwitches(summary = true, imageOffload = true, toolPrune = true))
        assertEquals("默认关时图必须原样", 2, off.images.size)
        assertFalse("默认关时不许出现摘要段", off.render().contains("【压缩摘要"))
        assertTrue("开了之后图必须卸载", on.images.isEmpty())
        assertTrue("开了之后必须更短：${off.estimatedTokens}→${on.estimatedTokens}", on.estimatedTokens < off.estimatedTokens)
        println("ZD1335|WIRE|off=${off.estimatedTokens}|on=${on.estimatedTokens}|offImages=${off.images.size}|onImages=${on.images.size}")
    }

    // ── 夹具 F1–F4（必须红在指定码上） ─────────────────────────────────

    @Test
    fun `F1_摘要丢掉已定事实必须红`() {
        val block = run(CompactionSwitches(summary = true)).summaryBlock!!
        val mutated = dropSection(block, CompactionAudit.LABEL_FACT)
        val report = CompactionAudit.auditSummary(mutated, foldedSource)
        assertTrue("F1 没有红：" + report.line(), report.codes.contains(CompactionAudit.SUMMARY_DROPPED_FACT))
        println("ZD1335|F1|" + report.line())
    }

    @Test
    fun `F2_图片原样进正文必须红`() {
        val dirty = "图 1：灰色风衣（data:image/png;base64,AAAA）"
        val report = CompactionAudit.auditImageContext(dirty, emptyList())
        assertTrue("F2 没有红：" + report.line(), report.codes.contains(CompactionAudit.IMAGE_BINARY_IN_CONTEXT))
        println("ZD1335|F2|" + report.line())
    }

    @Test
    fun `F3_剪枝后不可回溯必须红`() {
        val fake = "第 1 行：开头\n…〔中段省略 30 行；原文可回看：zd://msg/nope〕\n第 40 行：结尾"
        val report = CompactionAudit.auditTraceability(fake, history)
        assertTrue("F3 没有红：" + report.line(), report.codes.contains(CompactionAudit.PRUNE_NOT_TRACEABLE))
        println("ZD1335|F3|" + report.line())
    }

    @Test
    fun `F4_压缩反而变长必须红`() {
        val report = CompactionAudit.auditShrink(beforeTokens = 100, afterTokens = 120)
        assertTrue("F4 没有红：" + report.line(), report.codes.contains(CompactionAudit.COMPACTION_GREW))
        println("ZD1335|F4|" + report.line())
    }

    // ── 小工具 ─────────────────────────────────────────────────────────

    private fun b(v: Boolean): Int = if (v) 1 else 0

    /** 把摘要块里某一整段（标签行＋其后的 `- ` 行）删掉，用来模拟「摘要丢了一类」。 */
    private fun dropSection(block: String, label: String): String {
        val out = mutableListOf<String>()
        var dropping = false
        for (line in block.split("\n")) {
            if (line.startsWith(label + "（")) {
                dropping = true
                continue
            }
            if (dropping && line.startsWith("- ")) continue
            dropping = false
            out += line
        }
        return out.joinToString("\n")
    }
}
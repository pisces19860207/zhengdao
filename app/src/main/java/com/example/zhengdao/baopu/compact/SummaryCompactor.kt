// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百三十五批 · ① basic 摘要压缩（R2/R3）。
//
// 做什么：把「最近 K 条之外」的旧轮次折叠成**一个结构化摘要块**——
// 先钉住三类硬事实（状态变更 / 已定事实 / 未完成动作），其余轮次压成一行首句，
// 原文一条不删，块头挂可回溯指针。
//
// 三条不许破的口径：
//   1. **只压旧段**：最近 [KEEP_RECENT] 条原文不动（与既有压缩器同一条线）；
//   2. **压完必须更短**：块不比被折叠的原文短 ⇒ 放弃折叠（R2 的反面 F4 就红在这）；
//   3. **不丢三类**：块由 [TurnFacts] 的抽取结果渲染，抽取与复核共用同一份规则，
//      不存在「生产用一套、判据用另一套」。
package com.example.zhengdao.baopu.compact

import com.example.zhengdao.baopu.Compressor
import com.example.zhengdao.baopu.HistoryMessage
import com.example.zhengdao.baopu.TokenEstimator

/**
 * 一个待注入的摘要块。
 *
 * @param foldedTurns 折了几轮（给人看的读数，也是判据「确实压了东西」的锚）
 * @param firstId / lastId 折叠区间的首尾消息 id（指针 `zd://turns/first..last`）
 * @param facts 三类硬事实（由 [TurnFacts] 抽出，原样渲染，不再二次摘要）
 * @param digest 没有贡献硬事实的轮次：每轮一行首句（最多 [SummaryCompactor.MAX_DIGEST] 行）
 * @param moreTurns 摘要里没展开的轮数（>0 时明说「另有 N 轮」——静默丢轮是大忌）
 */
internal data class SummaryBlock(
    val foldedTurns: Int,
    val firstId: String,
    val lastId: String,
    val facts: MandatoryFacts,
    val digest: List<String>,
    val moreTurns: Int,
) {
    /** 渲染成注入文本（格式固定：标签是判据的锚，改标签等于改 R3 的口径）。 */
    fun render(): String = buildString {
        append("【压缩摘要·已折叠 ").append(foldedTurns).append(" 轮；原文仍可回看：")
        append(SummaryCompactor.POINTER_PREFIX).append(firstId).append("..").append(lastId)
        append("】\n")
        appendSection("状态变更", facts.stateChanges)
        appendSection("已定事实", facts.settled)
        appendSection("未完成动作", facts.pending)
        if (digest.isNotEmpty()) {
            append("其余轮次首句：\n")
            digest.forEach { append("- ").append(it).append('\n') }
        }
        if (moreTurns > 0) {
            append("（另有 ").append(moreTurns).append(" 轮未展开，原文可回看）\n")
        }
    }.trimEnd()

    private fun StringBuilder.appendSection(label: String, items: List<TurnFact>) {
        append(label).append('（').append(items.size).append("）：")
        if (items.isEmpty()) {
            append("无\n")
            return
        }
        append('\n')
        items.forEach { append("- 【").append(it.role).append("】").append(it.text).append('\n') }
    }
}

/** ① 摘要压缩的内核（纯函数：不读盘、不读钟、不发请求）。 */
internal object SummaryCompactor {

    /** 最近 N 条原文不压——**直接复用**既有压缩器的口径，不另立第二份。 */
    val KEEP_RECENT: Int = Compressor.KEEP_RECENT

    /** 摘要里最多展开几行「其余轮次首句」。 */
    const val MAX_DIGEST = 4

    /** 首句最多留多少字。 */
    const val MAX_DIGEST_CHARS = 36

    /** 折叠区间的指针前缀（`zd://turns/<首 id>..<尾 id>`，点开回看原文）。 */
    const val POINTER_PREFIX = "zd://turns/"

    sealed interface Result {
        data class Folded(
            val block: SummaryBlock,
            val foldedIds: List<String>,
            val kept: List<HistoryMessage>,
            val beforeTokens: Int,
            val afterTokens: Int,
        ) : Result

        /** 不该折/折了不划算：调用方按原样继续（**绝不**为了「有摘要」而制造更长的文本）。 */
        data class Unchanged(val reason: String) : Result
    }

    /**
     * 折叠 [turns] 的旧段。
     *
     * @param turns 会话历史（时间正序：旧在前）
     * @param keepRecent 最近几条原文不压
     */
    fun compact(
        turns: List<HistoryMessage>,
        keepRecent: Int = KEEP_RECENT,
        tokensOf: (String) -> Int = { TokenEstimator.estimate(it) },
    ): Result {
        if (turns.size <= keepRecent) {
            return Result.Unchanged("最近 $keepRecent 条之内没有可折叠的旧轮次")
        }
        val source = turns.dropLast(keepRecent)
        if (source.isEmpty()) return Result.Unchanged("可折叠区为空")
        val facts = TurnFacts.extract(source)
        val block = SummaryBlock(
            foldedTurns = source.size,
            firstId = source.first().id,
            lastId = source.last().id,
            facts = facts,
            digest = digestOf(source),
            moreTurns = moreTurnsOf(source),
        )
        val before = source.sumOf { tokensOf(it.text) }
        val after = tokensOf(block.render())
        // 判据 F4 的正面：压完不比原文短 ⇒ 不压。宁可没有摘要，不许让上下文变胖。
        if (after >= before) {
            return Result.Unchanged("摘要块 $after tokens 不小于原文 $before tokens ⇒ 不折叠")
        }
        return Result.Folded(
            block = block,
            foldedIds = source.map { it.id },
            kept = turns.takeLast(keepRecent),
            beforeTokens = before,
            afterTokens = after,
        )
    }

    /** 没有贡献硬事实的轮次 → 一行首句（最多 [MAX_DIGEST] 行）。 */
    private fun digestOf(source: List<HistoryMessage>): List<String> {
        val out = ArrayList<String>(MAX_DIGEST)
        for (turn in source) {
            if (out.size >= MAX_DIGEST) break
            if (TurnFacts.hasFact(turn.text)) continue
            val first = firstSentence(turn.text)
            if (first.isEmpty()) continue
            val role = if (turn.role == HistoryMessage.ROLE_USER) TurnFacts.ROLE_USER else TurnFacts.ROLE_ASSISTANT
            out += "【$role】$first"
        }
        return out
    }

    /** 摘要里没展开的轮数（既没有硬事实、也没进 digest 的那部分）。 */
    private fun moreTurnsOf(source: List<HistoryMessage>): Int {
        val noFact = source.count { !TurnFacts.hasFact(it.text) }
        return (noFact - digestOf(source).size).coerceAtLeast(0)
    }

    private fun firstSentence(text: String): String {
        val first = text.split(Regex("[\\n。；;]")).firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (first.isEmpty()) return ""
        return if (first.length <= MAX_DIGEST_CHARS) first else first.take(MAX_DIGEST_CHARS) + "…"
    }
}